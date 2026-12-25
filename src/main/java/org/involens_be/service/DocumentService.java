package org.involens_be.service;

import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.CommonStatus;
import org.involens_be.common.DocumentState;
import org.involens_be.common.UploadStatus;
import org.involens_be.common.UserRole;
import org.involens_be.dto.response.DocumentSummaryResponse;
import java.time.LocalDate;
import java.util.EnumMap;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.repository.DocumentRepository;
import org.involens_be.repository.ExtractionResultRepository;
import org.involens_be.repository.InvoiceRepository;
import org.involens_be.repository.ReviewTaskRepository;
import org.involens_be.common.AiStatus;
import org.involens_be.common.ReviewStatus;
import org.involens_be.dto.request.UpdateInvoiceExtractionRequest;
import org.involens_be.dto.response.UpdateExtractionResultResponse;
import org.involens_be.entity.ExtractionResultEntity;
import org.involens_be.entity.InvoiceEntity;
import org.involens_be.entity.InvoiceItemEntity;
import org.involens_be.repository.InvoiceItemRepository;
import org.involens_be.dto.response.InvoiceItemResponse;
import org.involens_be.exception.InvalidInvoiceUpdateException;
import org.involens_be.exception.InvoiceConflictException;
import org.springframework.dao.OptimisticLockingFailureException;
import jakarta.persistence.OptimisticLockException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import jakarta.persistence.criteria.Predicate;
import org.involens_be.dto.request.DocumentListRequest;
import org.involens_be.dto.response.DocumentListResponse;
import org.involens_be.dto.response.DocumentDetailResponse;
import org.involens_be.entity.UserEntity;
import org.involens_be.mapper.DocumentMapper;
import org.involens_be.exception.DocumentNotFoundException;
import org.involens_be.exception.ExtractionResultNotFoundException;
import org.involens_be.exception.InvalidDocumentFilterException;
import org.involens_be.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.math.BigDecimal;

@Slf4j(topic = "DOCUMENT-SERVICE")
@Service
@RequiredArgsConstructor
public class DocumentService {
    private final DocumentThumbnailService thumbnails;

    private final DocumentRepository documentRepository;
    private final DocumentStatusNotificationService statusNotifications;
    private final NotificationService notifications;
    private final UserRepository userRepository;
    private final DocumentMapper documentMapper;
    private final ExtractionResultRepository extractionResultRepository;
    private final InvoiceRepository invoiceRepository;
    private final ReviewTaskRepository reviewTaskRepository;
    private final InvoiceItemRepository invoiceItemRepository;
    private final VendorService vendors;
    private final InvoiceFingerprintService fingerprints;
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Value("${app.minio.bucket}")
    private String bucket;

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.beans.factory.annotation.Qualifier("publicMinioClient")
    private MinioClient publicMinioClient;

    /** Soft-deletes visible documents and cancels pending reviews while retaining the extraction history. */
    @Transactional
    public void deactivateDocuments(List<UUID> documentIds, Long userId, UserRole role) {
        log.info("Start deactivating documents.");
        try {
            var documents = new ArrayList<DocumentEntity>();
            for (UUID documentId : new java.util.LinkedHashSet<>(documentIds)) {
                documents.add(findVisibleDocument(documentId, userId, role));
            }
            for (DocumentEntity document : documents) {
                if (document.getCurrentState() == DocumentState.REVIEW_REQUIRED) {
                    int cancelled = reviewTaskRepository.cancelPendingForDocument(document.getId());
                    log.info("Cancelled pending reviews. documentId={} count={}", document.getId(), cancelled);
                }
                document.setStatus(CommonStatus.INACTIVE);
                documentRepository.save(document);
            }
            log.info("Deactivated documents. count={}", documents.size());
        } catch (DocumentNotFoundException exception) {
            log.warn("Cannot deactivate a missing or inaccessible document.");
            throw exception;
        } catch (RuntimeException exception) {
            log.error("Document deactivation failed.", exception);
            throw exception;
        }
    }

    /** Returns all-time state totals and seven Vietnam calendar days of uploads within the user's scope. */
    @Transactional(readOnly = true)
    public DocumentSummaryResponse getSummary(Long ownerId, UserRole role) {
        log.info("Start summarizing documents.");
        var counts = new EnumMap<DocumentState, Long>(DocumentState.class);
        for (Object[] row : documentRepository.countByState(CommonStatus.ACTIVE, role == UserRole.MANAGER, ownerId)) {
            counts.put((DocumentState) row[0], ((Number) row[1]).longValue());
        }
        var today = LocalDate.now(VIETNAM_ZONE);
        var dailyUploads = new ArrayList<DocumentSummaryResponse.DailyUploads>();
        for (int daysAgo = 6; daysAgo >= 0; daysAgo--) {
            var date = today.minusDays(daysAgo);
            var request = new DocumentListRequest();
            request.setDate_from(date);
            request.setDate_to(date);
            long count = documentRepository.count(filters(request, ownerId, role));
            dailyUploads.add(DocumentSummaryResponse.DailyUploads.builder()
                    .date(date).count(count).build());
        }
        var response = DocumentSummaryResponse.builder()
                .total(counts.values().stream().mapToLong(Long::longValue).sum())
                .processing(counts.getOrDefault(DocumentState.PROCESSING, 0L))
                .reviewRequired(counts.getOrDefault(DocumentState.REVIEW_REQUIRED, 0L))
                .success(counts.getOrDefault(DocumentState.EXTRACT_SUCCESS, 0L))
                .rejected(counts.getOrDefault(DocumentState.UPLOADED_FAILED, 0L))
                .failed(counts.getOrDefault(DocumentState.EXTRACT_FAILED, 0L))
                .dailyUploads(dailyUploads).build();
        return response;
    }

    /** Returns a filtered page of active documents belonging only to the authenticated uploader. */
    @Transactional(readOnly = true)
    public DocumentListResponse listDocuments(DocumentListRequest request, Long ownerId, UserRole role) {
        log.info("Start listing documents.");
        validateFilters(request);
        var page = documentRepository.findAll(filters(request, ownerId, role),
                PageRequest.of(request.getPage() - 1, request.getPage_size(),
                        Sort.by(Sort.Direction.DESC, "uploadedAt", "id")));
        var items = page.getContent().stream()
                .map(document -> documentMapper.toListItemResponse(document,
                        userRepository.findById(document.getUploadedById())
                                .map(UserEntity::getFullName).orElse(null), thumbnails.createUrl(document.getThumbnailObjectKey())))
                .toList();
        return DocumentListResponse.builder().items(items).total(page.getTotalElements())
                .page(request.getPage()).pageSize(request.getPage_size()).build();
    }

    /** Loads detail only when the requested document is active and belongs to the authenticated uploader. */
    @Transactional(readOnly = true)
    public DocumentDetailResponse getDocument(UUID documentId, Long ownerId, UserRole role) {
        log.info("Start retrieving a document.");
        DocumentEntity document = findVisibleDocument(documentId, ownerId, role);
        String uploaderName = userRepository.findById(document.getUploadedById())
                .map(UserEntity::getFullName).orElse(null);
        var response = documentMapper.toDetailResponse(document, uploaderName, createFileUrl(document));
        return response;
    }

    /** Signs an hour-long browser GET URL for a stored image or PDF, preserving absent files as null. */
    private String createFileUrl(DocumentEntity document) {
        log.info("Start creating a file URL.");
        if (document.getUploadStatus() != UploadStatus.UPLOADED
                || document.getObjectKey() == null || document.getObjectKey().isBlank()) {
            return null;
        }
        try {
            String url = publicMinioClient.getPresignedObjectUrl(io.minio.GetPresignedObjectUrlArgs.builder()
                    .method(io.minio.http.Method.GET).bucket(bucket).object(document.getObjectKey())
                    .expiry(1, java.util.concurrent.TimeUnit.HOURS).build());
            return url;
        } catch (Exception exception) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "Không thể tạo đường dẫn tài liệu. Vui lòng thử lại.", exception);
        }
    }

    /** Returns the visible result with a live, owner-scoped comparison for pending reviews. */
    @Transactional(readOnly = true)
    public org.involens_be.dto.response.ExtractionResultResponse getExtractionResult(
            UUID documentId, Long ownerId, UserRole role) {
        log.info("Start retrieving extraction results.");
        DocumentEntity document = findVisibleDocument(documentId, ownerId, role);
        var extractionResult = extractionResultRepository.findByDocumentId(documentId)
                .orElseThrow(() -> {
                    log.warn("Missing extraction result. documentId={}", documentId);
                    return new ExtractionResultNotFoundException();
                });
        var invoice = invoiceRepository.findByExtractionResultId(extractionResult.getId()).orElse(null);
        var items = invoice == null ? null : loadInvoiceItems(invoice.getId());
        var response = documentMapper.toExtractionResultResponse(extractionResult, invoice, items);
        if (document.getCurrentState() == DocumentState.REVIEW_REQUIRED
                && invoice != null && invoice.getInvoiceFingerprint() != null) {
            var match = invoiceRepository.findSuccessfulMatch(document.getUploadedById(), documentId,
                    invoice.getInvoiceFingerprint());
            if (match.isPresent()) {
                response = response.toBuilder().duplicateInvoice(documentMapper.toInvoiceResponse(
                        match.get(), loadInvoiceItems(match.get().getId()))).build();
            }
        }
        log.info("Loaded extraction result. documentId={} matched={}", documentId, response.getDuplicateInvoice() != null);
        return response;
    }

    /**
     * Applies human corrections to extracted invoice data and completes the related review workflow atomically.
     * Checks the client version and requires explicit confirmation before approving a possible duplicate.
     */
    @Transactional
    public UpdateExtractionResultResponse updateExtractionResult(
            UUID documentId, UpdateInvoiceExtractionRequest request, Long reviewerId, UserRole role) {
        log.info("Start updating extraction results.");
        if (request == null) {
            log.warn("Missing invoice update. documentId={}", documentId);
            throw new InvalidInvoiceUpdateException("Request body must be a JSON object");
        }

        DocumentEntity document = findVisibleDocument(documentId, reviewerId, role);
        ExtractionResultEntity extractionResult = extractionResultRepository.findByDocumentId(documentId)
                .orElseThrow(() -> {
                    return new ExtractionResultNotFoundException();
                });
        InvoiceEntity invoice = invoiceRepository.findByExtractionResultId(extractionResult.getId())
                .orElseGet(() -> createInvoice(documentId, extractionResult.getId(), request));
        validateInvoiceVersion(invoice, request.getVersion());
        applyInvoiceUpdates(invoice, request);
        var replacementItems = request.hasField("items") ? validateInvoiceItems(request) : null;
        String oldFingerprint = invoice.getInvoiceFingerprint();
        if (oldFingerprint == null || request.hasField("sellerName") || request.hasField("invoiceDate")
                || request.hasField("totalAmount")) {
            invoice.setInvoiceFingerprint(fingerprints.calculate(invoice, extractionResult.getRawJson()));
        }
        boolean checkDuplicate = document.getCurrentState() != DocumentState.EXTRACT_SUCCESS
                || !java.util.Objects.equals(oldFingerprint, invoice.getInvoiceFingerprint());
        var duplicate = checkDuplicate ? fingerprints.lockAndFindMatch(document, invoice.getInvoiceFingerprint()) : null;
        if (duplicate != null && !Boolean.TRUE.equals(request.getConfirmNotDuplicate())) {
            log.warn("Review requires duplicate confirmation. documentId={}", documentId);
            throw new InvoiceConflictException(InvoiceFingerprintService.DUPLICATE_MESSAGE,
                    documentMapper.toInvoiceResponse(duplicate, loadInvoiceItems(duplicate.getId())));
        }
        invoice.setDuplicateOfInvoiceId(null);

        LocalDateTime completedAt = LocalDateTime.now(Clock.systemUTC());
        invoice.setApprovedById(reviewerId);
        invoice.setApprovedAt(completedAt);
        invoice.setVendorId(vendors.resolveVendorId(invoice.getSellerName(), invoice.getTaxCode()));
        InvoiceEntity savedInvoice = saveReviewedInvoice(invoice);
        extractionResult.setAiStatus(AiStatus.SUCCESS);
        extractionResult.setHumanReviewRequired(false);
        if (InvoiceFingerprintService.DUPLICATE_CODE.equals(extractionResult.getErrorCode())) {
            extractionResult.setErrorCode(null);
            extractionResult.setErrorMessage(null);
        }
        if (InvoiceFingerprintService.DUPLICATE_CODE.equals(document.getErrorCode())) {
            document.setErrorCode(null);
            document.setErrorMessage(null);
        }
        DocumentState previousState = document.getCurrentState();
        document.setCurrentState(DocumentState.EXTRACT_SUCCESS);
        var reviewTasks = reviewTaskRepository.findAllByExtractionResultId(extractionResult.getId());
        reviewTasks.forEach(task -> {
            if (task.getStatus() != ReviewStatus.PENDING) {
                return;
            }
            if (duplicate != null) {
                task.setReviewNote("Người duyệt xác nhận hóa đơn không trùng với " + duplicate.getId());
            }
            task.setStatus(ReviewStatus.COMPLETED);
            task.setCompletedAt(completedAt);
        });

        if (replacementItems != null) {
            invoiceItemRepository.deleteAllByInvoiceId(savedInvoice.getId());
            replacementItems.forEach(item -> item.setInvoiceId(savedInvoice.getId()));
            invoiceItemRepository.saveAll(replacementItems);
        }
        extractionResultRepository.save(extractionResult);
        documentRepository.save(document);
        reviewTaskRepository.saveAll(reviewTasks);
        notifications.recordApproval(document, previousState, reviewerId);
        statusNotifications.afterCommit(document, previousState);
        var items = loadInvoiceItems(savedInvoice.getId());
        var response = UpdateExtractionResultResponse.builder()
                .extractionResult(documentMapper.toExtractionResultResponse(extractionResult, savedInvoice, items))
                .invoice(documentMapper.toInvoiceResponse(savedInvoice, items))
                .build();
        log.info("Approved invoice. documentId={} duplicateConfirmedDistinct={}", documentId, duplicate != null);
        return response;
    }

    /** Requires the version displayed to the reviewer before changing an existing invoice. */
    private void validateInvoiceVersion(InvoiceEntity invoice, Long requestedVersion) {
        log.info("Start validating the invoice version.");
        if ((requestedVersion != null && requestedVersion < 0)
                || (invoice.getId() != null && requestedVersion == null)) {
            throw new InvalidInvoiceUpdateException("version must be a non-negative integer and is required for an existing invoice");
        }
        if (invoice.getId() != null && !requestedVersion.equals(invoice.getVersion())) {
            throw new InvoiceConflictException("Hóa đơn đã được người khác chỉnh sửa");
        }
    }

    /** Flushes invoice corrections to detect concurrent writes and return the new persisted version. */
    private InvoiceEntity saveReviewedInvoice(InvoiceEntity invoice) {
        log.info("Start saving a reviewed invoice.");
        try {
            InvoiceEntity savedInvoice = invoiceRepository.saveAndFlush(invoice);
            return savedInvoice;
        } catch (OptimisticLockingFailureException | OptimisticLockException exception) {
            throw new InvoiceConflictException("Hóa đơn đã được người khác chỉnh sửa");
        }
    }

    /** Loads persisted invoice lines for GET and PATCH responses without imposing an order. */
    private List<InvoiceItemResponse> loadInvoiceItems(UUID invoiceId) {
        log.info("Start loading invoice items.");
        var items = invoiceItemRepository.findAllByInvoiceId(invoiceId).stream()
                .map(documentMapper::toInvoiceItemResponse).toList();
        return items;
    }

    /** Validates replacement lines, including returns with negative quantities or totals and unavailable optional values. */
    private List<InvoiceItemEntity> validateInvoiceItems(UpdateInvoiceExtractionRequest request) {
        log.info("Start validating invoice items.");
        if (request.getItems() == null) {
            throw new InvalidInvoiceUpdateException("items must be an array");
        }
        var items = new ArrayList<InvoiceItemEntity>();
        for (var item : request.getItems()) {
            if (item == null || item.getItemName() == null || item.getItemName().isBlank()
                    || (item.getQuantity() != null && (!Float.isFinite(item.getQuantity()) || item.getQuantity() == 0))
                    || item.getLineTotal() == null) {
                throw new InvalidInvoiceUpdateException("Each item requires non-blank item_name and non-null line_total; when provided, quantity must be finite and non-zero");
            }
            items.add(InvoiceItemEntity.builder().itemName(item.getItemName()).quantity(item.getQuantity())
                    .unitPrice(item.getUnitPrice()).lineTotal(item.getLineTotal()).build());
        }
        return items;
    }

    /** Creates an invoice shell after validating every database-required field in the PATCH request. */
    private InvoiceEntity createInvoice(
            UUID documentId, UUID extractionResultId, UpdateInvoiceExtractionRequest request) {
        log.info("Start creating an invoice.");
        InvoiceEntity invoice = InvoiceEntity.builder()
                .documentId(documentId)
                .extractionResultId(extractionResultId)
                .sellerName(readRequiredText(request.getSellerName(), "sellerName"))
                .invoiceNumber(readOptionalText(request.getInvoiceNumber(), "invoiceNumber"))
                .invoiceDate(readRequiredDate(request.getInvoiceDate(), "invoiceDate"))
                .totalAmount(readRequiredAmount(request.getTotalAmount(), "totalAmount"))
                .currency(readOptionalText(request.getCurrency(), "currency"))
                .sellerAddress(readOptionalText(request.getSellerAddress(), "sellerAddress"))
                .taxCode(readOptionalText(request.getTaxCode(), "taxCode"))
                .build();
        return invoice;
    }

    /** Applies only fields present in the PATCH document and permits null only for nullable invoice fields. */
    private void applyInvoiceUpdates(InvoiceEntity invoice, UpdateInvoiceExtractionRequest request) {
        log.info("Start applying invoice changes.");
        if (request.hasField("sellerName")) {
            invoice.setSellerName(readRequiredText(request.getSellerName(), "sellerName"));
        }
        if (request.hasField("sellerAddress")) {
            invoice.setSellerAddress(readOptionalText(request.getSellerAddress(), "sellerAddress"));
        }
        if (request.hasField("invoiceNumber")) {
            invoice.setInvoiceNumber(readOptionalText(request.getInvoiceNumber(), "invoiceNumber"));
        }
        if (request.hasField("taxCode")) {
            invoice.setTaxCode(readOptionalText(request.getTaxCode(), "taxCode"));
        }
        if (request.hasField("invoiceDate")) {
            invoice.setInvoiceDate(readRequiredDate(request.getInvoiceDate(), "invoiceDate"));
        }
        if (request.hasField("totalAmount")) {
            invoice.setTotalAmount(readRequiredAmount(request.getTotalAmount(), "totalAmount"));
        }
        if (request.hasField("currency")) {
            invoice.setCurrency(readOptionalText(request.getCurrency(), "currency"));
        }
    }

    /** Reads a required non-blank textual invoice field. */
    private String readRequiredText(String value, String fieldName) {
        log.info("Start reading required text.");
        if (value == null || value.isBlank()) {
            throw new InvalidInvoiceUpdateException(fieldName + " must be a non-blank string");
        }
        return value;
    }

    /** Reads a nullable textual invoice field, preserving explicit JSON null as a cleared value. */
    private String readOptionalText(String value, String fieldName) {
        log.info("Start reading optional text.");
        return value;
    }

    /** Reads an ISO invoice date and rejects calendar dates later than today in Vietnam. */
    private LocalDate readRequiredDate(LocalDate value, String fieldName) {
        log.info("Start reading a required date.");
        if (value == null) {
            throw new InvalidInvoiceUpdateException(fieldName + " must use YYYY-MM-DD format");
        }
        if (value.isAfter(LocalDate.now(VIETNAM_ZONE))) {
            throw new InvalidInvoiceUpdateException(fieldName + " must not be in the future");
        }
        return value;
    }

    /** Reads a numeric invoice amount and enforces the approved strictly-positive business rule. */
    private BigDecimal readRequiredAmount(BigDecimal value, String fieldName) {
        log.info("Start reading a required amount.");
        if (value == null) {
            throw new InvalidInvoiceUpdateException(fieldName + " must be a number greater than 0");
        }
        BigDecimal amount = value;
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidInvoiceUpdateException(fieldName + " must be greater than 0");
        }
        return amount;
    }

    /** Loads an active document globally for managers and owner-scoped for employees. */
    private DocumentEntity findVisibleDocument(UUID documentId, Long ownerId, UserRole role) {
        log.info("Start finding a visible document.");
        var document = role == UserRole.MANAGER
                ? documentRepository.findByIdAndStatus(documentId, CommonStatus.ACTIVE)
                : documentRepository.findByIdAndUploadedByIdAndStatus(documentId, ownerId, CommonStatus.ACTIVE);
        return document.orElseThrow(DocumentNotFoundException::new);
    }

    /** Rejects invalid page bounds and reversed date ranges before querying document metadata. */
    private void validateFilters(DocumentListRequest request) {
        log.info("Start validating document filters.");
        if (request.getPage() < 1 || request.getPage_size() < 1 || request.getPage_size() > 100) {
            throw new InvalidDocumentFilterException("page must be >= 1 and page_size must be between 1 and 100");
        }
        if (request.getDate_from() != null && request.getDate_to() != null
                && request.getDate_from().isAfter(request.getDate_to())) {
            throw new InvalidDocumentFilterException("date_from must not be after date_to");
        }
    }

    /** Combines visibility and date filters with filename filtering and filename-or-uploader keyword matching. */
    private Specification<DocumentEntity> filters(DocumentListRequest request, Long ownerId, UserRole role) {
        log.info("Start building document filters.");
        OffsetDateTime from = request.getDate_from() == null ? null
                : request.getDate_from().atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
        OffsetDateTime until;
        try {
            until = request.getDate_to() == null ? null
                    : request.getDate_to().plusDays(1).atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
        } catch (DateTimeException exception) {
            throw new InvalidDocumentFilterException("date_to is outside the supported date range");
        }
        return (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(cb.equal(root.get("status"), CommonStatus.ACTIVE));
            if (role != UserRole.MANAGER) {
                predicates.add(cb.equal(root.get("uploadedById"), ownerId));
            } else if (request.getUploaded_by() != null) {
                predicates.add(cb.equal(root.get("uploadedById"), request.getUploaded_by()));
            }
            if (request.getCurrent_state() != null) {
                predicates.add(cb.equal(root.get("currentState"), request.getCurrent_state()));
            }
            if (request.getFilename() != null && !request.getFilename().isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("originalFilename")), containsPattern(request.getFilename()), '!'));
            }
            if (request.getQ() != null && !request.getQ().isBlank()) {
                String pattern = containsPattern(request.getQ());
                var uploaderMatch = query.subquery(Long.class);
                var uploader = uploaderMatch.from(UserEntity.class);
                uploaderMatch.select(uploader.get("id")).where(
                        cb.equal(uploader.get("id"), root.get("uploadedById")),
                        cb.like(cb.lower(uploader.get("fullName")), pattern, '!'));
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("originalFilename")), pattern, '!'),
                        cb.exists(uploaderMatch)));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("uploadedAt"), from));
            }
            if (until != null) {
                predicates.add(cb.lessThan(root.get("uploadedAt"), until));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** Escapes SQL wildcard characters so filename and uploader searches match the submitted text literally. */
    private String containsPattern(String term) {
        log.info("Start building a search pattern.");
        return "%" + term.trim().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

}
