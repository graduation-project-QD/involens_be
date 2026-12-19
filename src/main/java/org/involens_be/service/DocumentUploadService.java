package org.involens_be.service;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.CommonStatus;
import org.involens_be.common.DocumentState;
import org.involens_be.common.UploadStatus;
import org.involens_be.common.UserRole;
import org.involens_be.dto.response.DocumentStatusResponse;
import org.involens_be.dto.response.DocumentUploadItemResponse;
import org.involens_be.dto.response.DocumentUploadResponse;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.exception.DocumentNotFoundException;
import org.involens_be.exception.DocumentRetryException;
import org.involens_be.exception.DocumentUploadBatchException;
import org.involens_be.mapper.DocumentMapper;
import org.involens_be.repository.DocumentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Stores document uploads and dispatches AI extraction requests after their metadata is committed. */
@Slf4j(topic = "DOCUMENT-UPLOAD-SERVICE")
@Service
@RequiredArgsConstructor
public class DocumentUploadService {
    private final DocumentThumbnailService thumbnails;

    private static final String UNSUPPORTED_FORMAT_CODE = "UNSUPPORTED_FORMAT";
    private static final String FILE_TOO_LARGE_CODE = "FILE_TOO_LARGE";
    private static final String EMPTY_FILE_CODE = "EMPTY_FILE";
    private static final String DUPLICATE_FILE_CODE = "DUPLICATE_FILE";
    private static final String DUPLICATE_FILE_MESSAGE = "Tệp có nội dung trùng với tài liệu đã được tải lên";
    private static final String SUPPORTED_FILES_MESSAGE = "Chỉ hỗ trợ JPG, JPEG, PNG, PDF (tối đa %s)";
    private static final Map<String, Set<String>> SUPPORTED_TYPES = Map.of(
            "jpg", Set.of("image/jpeg"),
            "jpeg", Set.of("image/jpeg"),
            "png", Set.of("image/png"),
            "pdf", Set.of("application/pdf"));

    private final DocumentRepository documentRepository;
    private final DocumentStatusNotificationService statusNotifications;
    private final NotificationService notifications;
    private final MinioClient minioClient;
    private final DocumentMapper documentMapper;
    private final ExtractionMessageService extractionMessageService;
    private final PlatformTransactionManager transactionManager;

    @Value("${app.minio.bucket}")
    private String bucket;

    @Value("${app.upload.max-file-size:10MB}")
    private String maxFileSize = "10MB";

    /**
     * Resends a visible active document's existing file to AI and records PROCESSING or PENDING_FAILURE.
     * A successful resend restarts the processing start time used by the extraction timeout job.
     * Locks the document and commits dispatch failure state before reporting the retry error; preserves stored data.
     */
    @Transactional(noRollbackFor = DocumentRetryException.class)
    public DocumentUploadItemResponse retryExtraction(UUID documentId, Long userId, UserRole role) {
        log.info("Start retrying document extraction.");
        DocumentEntity document = documentRepository.findVisibleDocumentForUpdate(
                        documentId, userId, role == UserRole.MANAGER)
                .orElseThrow(() -> {
                    return new DocumentNotFoundException();
                });
        validateRetryDocument(document);
        DocumentState previousState = document.getCurrentState();
        boolean published = extractionMessageService.publishExtract(document);
        DocumentState dispatchState = published ? DocumentState.PROCESSING : DocumentState.PENDING_FAILURE;
        try {
            document.setCurrentState(dispatchState);
            document.setErrorCode(published ? null : ExtractionMessageService.DISPATCH_FAILED_CODE);
            document.setErrorMessage(published ? null : ExtractionMessageService.DISPATCH_FAILED_MESSAGE);
            document.setProcessingStartedAt(published ? OffsetDateTime.now(java.time.ZoneOffset.UTC) : null);
            documentRepository.saveAndFlush(document);
        } catch (RuntimeException exception) {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            }
            throw new DocumentRetryException(DocumentRetryException.Reason.PERSISTENCE_FAILED,
                    "Không thể lưu trạng thái tài liệu sau khi gửi yêu cầu sang AI.", exception);
        }
        notifications.recordOutcome(document);
        statusNotifications.afterCommit(document, previousState);
        if (!published) {
            throw new DocumentRetryException(DocumentRetryException.Reason.DISPATCH_FAILED,
                    "Không thể gửi lại tài liệu sang AI. Vui lòng kiểm tra RabbitMQ và thử lại.");
        }
        DocumentUploadItemResponse response = documentMapper.toUploadItemResponse(document);
        return response;
    }

    /** Rejects extraction retries unless the document is waiting or failed and has a successfully stored file. */
    private void validateRetryDocument(DocumentEntity document) {
        log.info("Start validating a retry request.");
        if (document.getCurrentState() != DocumentState.UPLOADED
                && document.getCurrentState() != DocumentState.EXTRACT_FAILED
                && document.getCurrentState() != DocumentState.PENDING_FAILURE) {
            throw new DocumentRetryException(DocumentRetryException.Reason.NOT_ALLOWED,
                    "Chỉ được gửi lại tài liệu ở trạng thái UPLOADED, EXTRACT_FAILED hoặc PENDING_FAILURE.");
        }
        if (document.getUploadStatus() != UploadStatus.UPLOADED || !StringUtils.hasText(document.getObjectKey())) {
            throw new DocumentRetryException(DocumentRetryException.Reason.NOT_ALLOWED,
                    "Tài liệu chưa được tải lên thành công hoặc không có objectKey.");
        }
    }

    /**
     * Rejects known duplicates before writing to MinIO and preserves outcomes in request order.
     * Removes redundant objects after commit or all staged objects on confirmed rollback.
     *
     * @param files files submitted in the multipart request
     * @param uploadedById authenticated user's database identifier
     * @return persisted upload result for every submitted file
     */
    @Transactional(propagation = Propagation.NEVER)
    public DocumentUploadResponse uploadDocuments(List<MultipartFile> files, Long uploadedById) {
        log.info("Start uploading documents. owner={} files={}", uploadedById, files.size());
        List<DocumentEntity> documents = new ArrayList<>();
        List<String> uploadedKeys = new ArrayList<>();
        List<String> duplicateKeys = new ArrayList<>();
        AtomicInteger outcome = new AtomicInteger(TransactionSynchronization.STATUS_ROLLED_BACK);
        DocumentUploadResponse response;
        try {
            Set<String> checksums = new HashSet<>();
            for (MultipartFile file : files) {
                DocumentEntity document = createDocument(file, uploadedById);
                documents.add(document);
                if (document.getUploadStatus() != UploadStatus.UPLOADING) {
                    continue;
                }
                String checksum = calculateChecksum(file);
                document.setChecksumSha256(checksum);
                if (!checksums.add(checksum)) {
                    markFailedDocument(document, DUPLICATE_FILE_CODE, DUPLICATE_FILE_MESSAGE);
                }
            }

            log.info("Checking for duplicates before storage. owner={} candidates={}", uploadedById, checksums.size());
            Set<String> existingChecksums = checksums.isEmpty() ? Set.of()
                    : documentRepository.findExistingChecksums(
                            uploadedById, checksums, CommonStatus.ACTIVE, UploadStatus.UPLOADED);
            List<DocumentEntity> staged = new ArrayList<>();
            for (int i = 0; i < documents.size(); i++) {
                DocumentEntity document = documents.get(i);
                if (document.getUploadStatus() != UploadStatus.UPLOADING) {
                    continue;
                }
                if (existingChecksums.contains(document.getChecksumSha256())) {
                    markFailedDocument(document, DUPLICATE_FILE_CODE, DUPLICATE_FILE_MESSAGE);
                    continue;
                }
                MultipartFile file = files.get(i);
                storeFile(file, document);
                uploadedKeys.add(document.getObjectKey());
                staged.add(document);
                String thumbnail = thumbnails.createAndStore(file, document.getMimeType(), document.getObjectKey());
                document.setThumbnailObjectKey(thumbnail);
                if (thumbnail != null) {
                    uploadedKeys.add(thumbnail);
                }
            }

            log.info("Prepared upload batch. owner={} staged={} rejected={} existing={}", uploadedById,
                    staged.size(), documents.size() - staged.size(), existingChecksums.size());
            response = new TransactionTemplate(transactionManager).execute(status -> {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    /** Prevents cleanup of potentially committed objects if commit or a callback fails. */
                    @Override
                    public void afterCompletion(int completion) {
                        log.info("Start handling upload transaction completion.");
                        outcome.set(completion);
                    }
                });
                outcome.set(TransactionSynchronization.STATUS_UNKNOWN);
                return persistBatch(documents, uploadedById, staged, duplicateKeys);
            });
        } catch (Exception exception) {
            log.error("Upload batch failed. owner={} transactionStatus={} cause={}",
                    uploadedById, outcome.get(), exception.getClass().getSimpleName());
            if (outcome.get() != TransactionSynchronization.STATUS_ROLLED_BACK) {
                throw new IllegalStateException("Upload transaction did not report rollback", exception);
            }
            removeUploadedObjects(uploadedKeys);
            recordUploadRollback(files, uploadedById);
            throw new DocumentUploadBatchException("Không thể tải lên tài liệu. Toàn bộ batch đã được rollback", exception);
        }

        removeUploadedObjects(duplicateKeys);
        for (DocumentEntity document : documents) {
            if (document.getStatus() == CommonStatus.ACTIVE) {
                statusNotifications.notifyCommitted(new DocumentStatusChangedEvent(uploadedById,
                        new DocumentStatusResponse(document.getId(), document.getCurrentState(),
                                document.getErrorCode(), document.getErrorMessage())));
            }
        }
        documents.stream().filter(document -> document.getUploadStatus() == UploadStatus.UPLOADED)
                .forEach(extractionMessageService::sendExtract);
        log.info("Completed upload batch. owner={} files={}", uploadedById, documents.size());
        return response;
    }

    /**
     * Inserts staged uploads in checksum order to reduce deadlocks between overlapping batches.
     * Persists failures through JPA, queues redundant objects for cleanup and reports outcomes in request order.
     */
    private DocumentUploadResponse persistBatch(List<DocumentEntity> documents, Long owner,
                                                List<DocumentEntity> staged, List<String> duplicateKeys) {
        log.info("Start saving upload batch. owner={} staged={}", owner, staged.size());
        staged.sort(Comparator.comparing(DocumentEntity::getChecksumSha256));
        int duplicateCount = 0;
        for (DocumentEntity document : staged) {
            UUID id = UUID.randomUUID();
            OffsetDateTime uploadedAt = OffsetDateTime.now(ZoneOffset.UTC);
            if (documentRepository.insertUploadedIfAbsent(document, id, uploadedAt) == 1) {
                document.setId(id);
                document.setUploadedAt(uploadedAt);
                continue;
            }

            duplicateCount++;
            duplicateKeys.add(document.getObjectKey());
            if (document.getThumbnailObjectKey() != null) {
                duplicateKeys.add(document.getThumbnailObjectKey());
            }
            document.setObjectKey(null);
            document.setThumbnailObjectKey(null);
            markFailedDocument(document, DUPLICATE_FILE_CODE, DUPLICATE_FILE_MESSAGE);
        }
        log.info("Detected duplicates during insert. owner={} count={}", owner, duplicateCount);
        List<DocumentEntity> failed = documents.stream()
                .filter(document -> document.getUploadStatus() == UploadStatus.FAILED)
                .toList();
        if (!failed.isEmpty()) {
            documentRepository.saveAllAndFlush(failed);
        }
        documents.forEach(notifications::recordOutcome);
        log.info("Saved upload outcomes pending commit. owner={} files={} failed={}", owner, documents.size(), failed.size());
        return DocumentUploadResponse.builder()
                .items(documents.stream().map(documentMapper::toUploadItemResponse).toList())
                .build();
    }

    /** Reports a failed batch outside the upload transaction without masking the original failure. */
    private void recordUploadRollback(List<MultipartFile> files, Long owner) {
        log.info("Start recording an upload rollback.");
        try {
            Map<UUID, String> failedFiles = new java.util.LinkedHashMap<>();
            files.forEach(file -> failedFiles.put(UUID.randomUUID(), normalizeFilename(file.getOriginalFilename())));
            notifications.recordUploadRollback(owner, failedFiles);
        } catch (RuntimeException exception) {
            // Keep the original upload failure if rollback notification fails.
        }
    }

    /**
     * Creates the initial persistence model and records a business validation failure when the file
     * is empty, too large, or does not have a supported extension and MIME type combination.
     *
     * @param file submitted multipart file
     * @param uploadedById authenticated user's database identifier
     * @return document ready either for object storage or direct failed-record persistence
     */
    private DocumentEntity createDocument(MultipartFile file, Long uploadedById) {
        log.info("Start creating a document.");
        String originalFilename = normalizeFilename(file.getOriginalFilename());
        DocumentEntity.DocumentEntityBuilder builder = DocumentEntity.builder()
                .originalFilename(originalFilename)
                .mimeType(normalizeMimeType(file.getContentType()))
                .fileSize(file.getSize())
                .status(CommonStatus.ACTIVE)
                .uploadedById(uploadedById);

        if (file.isEmpty()) {
            return failedDocument(builder, EMPTY_FILE_CODE, "Tệp tải lên không được để trống");
        }
        if (file.getSize() > DataSize.parse(maxFileSize).toBytes()) {
            return failedDocument(builder, FILE_TOO_LARGE_CODE, SUPPORTED_FILES_MESSAGE.formatted(maxFileSize));
        }
        if (!isSupported(originalFilename, file.getContentType())) {
            return failedDocument(builder, UNSUPPORTED_FORMAT_CODE, SUPPORTED_FILES_MESSAGE.formatted(maxFileSize));
        }

        return builder
                .uploadStatus(UploadStatus.UPLOADING)
                .currentState(DocumentState.UPLOADED)
                .build();
    }

    /**
     * Uploads one validated and non-duplicate file to MinIO and marks its metadata as uploaded.
     *
     * @param file validated multipart file
     * @param document document metadata to complete after storage
     * @throws Exception when reading or storing the file fails
     */
    private void storeFile(MultipartFile file, DocumentEntity document) throws Exception {
        log.info("Start storing an uploaded file.");
        String objectKey = buildObjectKey(document.getOriginalFilename());
        try (InputStream input = file.getInputStream()) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectKey)
                    .stream(input, file.getSize(), -1)
                    .contentType(document.getMimeType())
                    .build());
        }
        document.setObjectKey(objectKey);
        document.setUploadStatus(UploadStatus.UPLOADED);
    }

    /**
     * Calculates the SHA-256 fingerprint used to identify identical file content before object storage is changed.
     *
     * @param file validated multipart file
     * @return lowercase hexadecimal SHA-256 checksum
     * @throws Exception when the file cannot be read or SHA-256 is unavailable
     */
    private String calculateChecksum(MultipartFile file) throws Exception {
        log.info("Start calculating a file checksum.");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new DigestInputStream(file.getInputStream(), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        }
        String checksum = HexFormat.of().formatHex(digest.digest());
        return checksum;
    }

    /**
     * Removes objects written by the current batch so an infrastructure failure does not leave orphaned files.
     *
     * @param objectKeys object keys successfully written before the batch failed
     */
    private void removeUploadedObjects(List<String> objectKeys) {
        log.info("Start removing uploaded objects.");
        for (String objectKey : objectKeys) {
            try {
                minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
            } catch (Exception cleanupException) {
                // Continue removing the remaining uploaded objects.
            }
        }
    }

    /**
     * Builds a failed document model for a file rejected by business validation.
     *
     * @param builder document metadata builder
     * @param errorCode stable validation error code
     * @param errorMessage client-facing validation explanation
     * @return failed document metadata without an object storage key
     */
    private DocumentEntity failedDocument(
            DocumentEntity.DocumentEntityBuilder builder,
            String errorCode,
            String errorMessage) {
        log.info("Start building a failed document record.");
        return builder
                .uploadStatus(UploadStatus.FAILED)
                .currentState(DocumentState.UPLOADED_FAILED)
                .errorCode(errorCode)
                .errorMessage(errorMessage)
                .build();
    }

    /**
     * Marks a validation failure or an insert conflict for persistence as a failed upload.
     *
     * @param document prepared document metadata
     * @param errorCode stable validation error code
     * @param errorMessage client-facing validation explanation
     */
    private void markFailedDocument(DocumentEntity document, String errorCode, String errorMessage) {
        log.info("Start marking upload as failed. owner={} code={}", document.getUploadedById(), errorCode);
        document.setUploadStatus(UploadStatus.FAILED);
        document.setCurrentState(DocumentState.UPLOADED_FAILED);
        document.setErrorCode(errorCode);
        document.setErrorMessage(errorMessage);
        log.debug("Marked upload as failed. owner={} code={}", document.getUploadedById(), errorCode);
    }

    /**
     * Verifies that both the file extension and supplied MIME type identify the same supported format.
     *
     * @param filename normalized original filename
     * @param contentType MIME type supplied for the multipart part
     * @return true when the extension and MIME type are supported together
     */
    private boolean isSupported(String filename, String contentType) {
        log.info("Start checking file support.");
        int extensionSeparator = filename.lastIndexOf('.');
        if (extensionSeparator < 0 || extensionSeparator == filename.length() - 1 || contentType == null) {
            return false;
        }
        String extension = filename.substring(extensionSeparator + 1).toLowerCase(Locale.ROOT);
        Set<String> mimeTypes = SUPPORTED_TYPES.get(extension);
        boolean supported = mimeTypes != null && mimeTypes.contains(normalizeMimeType(contentType));
        return supported;
    }

    /**
     * Converts a client filename into a safe display value without any submitted path components.
     *
     * @param originalFilename filename supplied by the multipart client
     * @return normalized filename used in persistence and responses
     */
    private String normalizeFilename(String originalFilename) {
        log.info("Start normalizing a filename.");
        if (originalFilename == null || originalFilename.isBlank()) {
            return "unnamed";
        }
        return originalFilename.replace('\\', '/').substring(originalFilename.replace('\\', '/').lastIndexOf('/') + 1);
    }

    /**
     * Normalizes MIME values before validation and persistence.
     *
     * @param contentType multipart MIME type, possibly null or mixed case
     * @return normalized MIME type or application/octet-stream when absent
     */
    private String normalizeMimeType(String contentType) {
        log.info("Start normalizing a media type.");
        return contentType == null || contentType.isBlank()
                ? "application/octet-stream"
                : contentType.toLowerCase(Locale.ROOT);
    }

    /**
     * Creates a collision-resistant MinIO key while retaining the supported file extension.
     *
     * @param filename validated original filename
     * @return object key namespaced by UTC year and month
     */
    private String buildObjectKey(String filename) {
        log.info("Start building an object key.");
        int extensionSeparator = filename.lastIndexOf('.');
        String extension = filename.substring(extensionSeparator).toLowerCase(Locale.ROOT);
        OffsetDateTime now = OffsetDateTime.now(Clock.systemUTC());
        return "%d/%02d/%s%s".formatted(now.getYear(), now.getMonthValue(), UUID.randomUUID(), extension);
    }

}
