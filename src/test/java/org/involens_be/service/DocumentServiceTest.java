package org.involens_be.service;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.CommonStatus;
import org.involens_be.common.DocumentState;
import org.involens_be.common.UploadStatus;
import org.involens_be.common.UserRole;
import org.involens_be.dto.response.DocumentUploadItemResponse;
import org.involens_be.dto.response.DocumentUploadResponse;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.exception.DocumentNotFoundException;
import org.involens_be.exception.DocumentRetryException;
import org.involens_be.exception.DocumentUploadBatchException;
import org.involens_be.repository.DocumentRepository;
import org.involens_be.mapper.DocumentMapper;
import org.mapstruct.factory.Mappers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Slf4j
@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private MinioClient minioClient;

    @Mock
    private ExtractionMessageService extractionMessageService;

    private DocumentUploadService documentUploadService;
    @Mock private DocumentThumbnailService thumbnails;
    @Mock private DocumentStatusNotificationService statusNotifications;
    @Mock private NotificationService notifications;
    @Mock private javax.sql.DataSource dataSource;
    @Mock private java.sql.Connection connection;
    /** Initializes upload collaborators and transaction callbacks without external connections. */
    @BeforeEach
    void setUp() throws Exception {
        log.info("Setting up document upload service test");
        org.mockito.Mockito.lenient().when(dataSource.getConnection()).thenReturn(connection);
        documentUploadService = new DocumentUploadService(thumbnails, documentRepository,
                statusNotifications, notifications, minioClient,
                Mappers.getMapper(DocumentMapper.class), extractionMessageService,
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(dataSource));
        ReflectionTestUtils.setField(documentUploadService, "bucket", "test-documents");
        log.info("Document upload service test setup completed");
    }

    /** Removes both staged objects if flushing a failed sibling rolls back the native insert. */
    @Test
    void storesThumbnailAndCleansBothObjectsOnRollback() throws Exception {
        log.info("Testing thumbnail metadata and rollback compensation");
        var file = new MockMultipartFile("files", "receipt.png", "image/png", new byte[]{1, 2, 3});
        var empty = new MockMultipartFile("files", "empty.png", "image/png", new byte[0]);
        when(thumbnails.createAndStore(eq(file), eq("image/png"), anyString()))
                .thenReturn("documents/preview.jpg");
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenReturn(1);
        when(documentRepository.saveAllAndFlush(any())).thenThrow(new IllegalStateException("flush failed"));
        assertThrows(DocumentUploadBatchException.class,
                () -> documentUploadService.uploadDocuments(List.of(file, empty), 12L));

        var inserted = ArgumentCaptor.forClass(DocumentEntity.class);
        verify(documentRepository).insertUploadedIfAbsent(inserted.capture(), any(), any());
        assertEquals("documents/preview.jpg", inserted.getValue().getThumbnailObjectKey());
        verify(documentRepository).saveAllAndFlush(any());
        verify(connection).rollback();

        var removed = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(minioClient, times(2)).removeObject(removed.capture());
        assertEquals(List.of(inserted.getValue().getObjectKey(), "documents/preview.jpg"),
                removed.getAllValues().stream().map(RemoveObjectArgs::object).toList());
        verifyNoInteractions(extractionMessageService);
        log.info("Verified original and thumbnail cleanup after failed batch flush");
    }

    /** Verifies that a previewless upload uses the inserted ID and timestamp for response and dispatch. */
    @Test
    void missingThumbnailDoesNotFailUpload() {
        log.info("Testing successful original upload without a preview");
        var file = new MockMultipartFile("files", "receipt.png", "image/png", new byte[]{1, 2, 3});
        when(thumbnails.createAndStore(eq(file), eq("image/png"), anyString())).thenReturn(null);
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenReturn(1);
        var item = documentUploadService.uploadDocuments(List.of(file), 12L).getItems().getFirst();
        assertEquals(UploadStatus.UPLOADED, item.getUploadStatus());

        var inserted = ArgumentCaptor.forClass(DocumentEntity.class);
        var id = ArgumentCaptor.forClass(UUID.class);
        var uploadedAt = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(documentRepository).insertUploadedIfAbsent(inserted.capture(), id.capture(), uploadedAt.capture());
        verify(documentRepository, never()).saveAllAndFlush(any());
        assertNotNull(id.getValue());
        assertEquals(ZoneOffset.UTC, uploadedAt.getValue().getOffset());
        assertEquals(id.getValue(), item.getId());
        assertEquals(uploadedAt.getValue(), item.getUploadedAt());
        verify(notifications).recordOutcome(inserted.getValue());
        verify(extractionMessageService).sendExtract(inserted.getValue());
        assertNull(inserted.getValue().getThumbnailObjectKey());
        assertNull(inserted.getValue().getErrorCode());
        log.info("Verified metadata and dispatch for upload without a preview");
    }

    /** Verifies that unsupported files are persisted as failed without storage or AI dispatch after commit. */
    @Test
    void uploadDocumentsPersistsUnsupportedFileAsFailed() throws Exception {
        log.info("Testing unsupported document upload validation");
        MockMultipartFile file = new MockMultipartFile(
                "files", "report.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "invalid".getBytes());
        when(documentRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
            List<DocumentEntity> documents = invocation.getArgument(0);
            documents.forEach(document -> {
                document.setId(UUID.randomUUID());
                document.setUploadedAt(OffsetDateTime.now(ZoneOffset.UTC));
            });
            return documents;
        });

        DocumentUploadResponse response = documentUploadService.uploadDocuments(List.of(file), 12L);

        assertEquals(1, response.getItems().size());
        assertEquals(UploadStatus.FAILED, response.getItems().getFirst().getUploadStatus());
        assertEquals(DocumentState.UPLOADED_FAILED, response.getItems().getFirst().getCurrentState());
        assertEquals("UNSUPPORTED_FORMAT", response.getItems().getFirst().getErrorCode());
        assertNull(response.getItems().getFirst().getUploadedAt());
        verify(documentRepository, never()).findExistingChecksums(any(), any(), any(), any());
        verify(documentRepository, never()).insertUploadedIfAbsent(any(), any(), any());
        verify(minioClient, never()).putObject(any(PutObjectArgs.class));

        verifyNoInteractions(extractionMessageService);
        log.info("Unsupported document upload validation test completed successfully");
    }

    /** Verifies cleanup after a storage failure between the initial lookup and the write transaction. */
    @Test
    void storageFailureCleansStagedFileBeforeOpeningTransaction() throws Exception {
        log.info("Testing compensation for partial storage failure");
        var first = new MockMultipartFile("files", "first.png", "image/png", new byte[]{1});
        var second = new MockMultipartFile("files", "second.png", "image/png", new byte[]{2});
        when(minioClient.putObject(any(PutObjectArgs.class))).thenReturn(null)
                .thenThrow(new java.io.IOException("storage unavailable"));

        assertThrows(DocumentUploadBatchException.class,
                () -> documentUploadService.uploadDocuments(List.of(first, second), 12L));
        verify(minioClient).removeObject(any(RemoveObjectArgs.class));
        verify(notifications).recordUploadRollback(eq(12L), any());
        verify(documentRepository).findExistingChecksums(
                eq(12L), any(), eq(CommonStatus.ACTIVE), eq(UploadStatus.UPLOADED));
        verifyNoMoreInteractions(documentRepository);
        verifyNoInteractions(dataSource, statusNotifications, extractionMessageService);
        log.info("Partial storage failure compensation verified");
    }

    /** Verifies that a native insert failure rolls back, removes staged files and prevents AI dispatch. */
    @Test
    void uploadDocumentsCompensatesMinioAfterPersistenceFailure() throws Exception {
        log.info("Testing document batch compensation after persistence failure");
        MockMultipartFile file = new MockMultipartFile(
                "files", "receipt.jpg", "image/jpeg", "image-data".getBytes());
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any()))
                .thenThrow(new IllegalStateException("database unavailable"));

        assertThrows(
                DocumentUploadBatchException.class,
                () -> documentUploadService.uploadDocuments(List.of(file), 12L));

        verify(minioClient).putObject(any(PutObjectArgs.class));
        verify(minioClient).removeObject(any(RemoveObjectArgs.class));
        verify(connection).rollback();

        verify(notifications).recordUploadRollback(eq(12L), any());
        verifyNoInteractions(extractionMessageService);
        log.info("Document batch compensation test completed successfully");
    }

    /** Rejects known duplicates before staging, attempting an insert or sending an extraction request. */
    @Test
    void uploadDocumentsRejectsChecksumAlreadyUploaded() {
        log.info("Testing rejection of a known duplicate before storage");
        var file = new MockMultipartFile("files", "renamed.jpg", "image/jpeg", new byte[]{1, 2, 3});
        when(documentRepository.findExistingChecksums(
                eq(12L), any(), eq(CommonStatus.ACTIVE), eq(UploadStatus.UPLOADED)))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(documentRepository.saveAllAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var item = documentUploadService.uploadDocuments(List.of(file), 12L).getItems().getFirst();

        assertEquals(UploadStatus.FAILED, item.getUploadStatus());
        assertEquals(DocumentState.UPLOADED_FAILED, item.getCurrentState());
        assertEquals("DUPLICATE_FILE", item.getErrorCode());
        verify(documentRepository).findExistingChecksums(any(), any(), any(), any());
        verify(documentRepository, never()).insertUploadedIfAbsent(any(), any(), any());
        verify(documentRepository).saveAllAndFlush(any());
        verify(notifications).recordOutcome(any());
        verifyNoInteractions(minioClient, thumbnails, extractionMessageService);
        log.info("Verified rejection of a known duplicate before storage");
    }

    /** Verifies a single lookup, checksum-ordered inserts and request-ordered results and dispatch. */
    @Test
    void uploadDocumentsFiltersKnownChecksumsBeforeStoringNewFiles() throws Exception {
        log.info("Testing mixed upload batch with a previously stored file");
        var first = new MockMultipartFile("files", "first.png", "image/png", new byte[]{1});
        var known = new MockMultipartFile("files", "known.png", "image/png", new byte[]{2});
        var last = new MockMultipartFile("files", "last.png", "image/png", new byte[]{3});
        var sha256 = java.security.MessageDigest.getInstance("SHA-256");
        var hex = java.util.HexFormat.of();
        String firstHash = hex.formatHex(sha256.digest(first.getBytes()));
        String knownHash = hex.formatHex(sha256.digest(known.getBytes()));
        String lastHash = hex.formatHex(sha256.digest(last.getBytes()));
        Set<String> all = Set.of(firstHash, knownHash, lastHash);
        Set<String> staged = Set.of(firstHash, lastHash);
        when(documentRepository.findExistingChecksums(12L, all, CommonStatus.ACTIVE, UploadStatus.UPLOADED))
                .thenReturn(Set.of(knownHash));
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenReturn(1);

        var items = documentUploadService.uploadDocuments(List.of(first, known, last), 12L).getItems();

        assertEquals(List.of("first.png", "known.png", "last.png"),
                items.stream().map(DocumentUploadItemResponse::getOriginalFilename).toList());
        assertEquals("DUPLICATE_FILE", items.get(1).getErrorCode());
        InOrder order = inOrder(documentRepository, minioClient);
        order.verify(documentRepository).findExistingChecksums(12L, all, CommonStatus.ACTIVE, UploadStatus.UPLOADED);
        order.verify(minioClient, times(2)).putObject(any(PutObjectArgs.class));
        var inserted = ArgumentCaptor.forClass(DocumentEntity.class);
        order.verify(documentRepository, times(2)).insertUploadedIfAbsent(inserted.capture(), any(), any());
        assertEquals(staged.stream().sorted().toList(),
                inserted.getAllValues().stream().map(DocumentEntity::getChecksumSha256).toList());
        order.verify(documentRepository).saveAllAndFlush(any());
        verifyNoMoreInteractions(documentRepository, minioClient);
        verify(thumbnails).createAndStore(eq(first), eq("image/png"), anyString());
        verify(thumbnails).createAndStore(eq(last), eq("image/png"), anyString());
        verifyNoMoreInteractions(thumbnails);
        var sent = ArgumentCaptor.forClass(DocumentEntity.class);
        verify(extractionMessageService, times(2)).sendExtract(sent.capture());
        assertEquals(List.of(firstHash, lastHash),
                sent.getAllValues().stream().map(DocumentEntity::getChecksumSha256).toList());
        log.info("Verified mixed batch lookup, storage and dispatch");
    }

    /** Verifies a conflicting insert persists a fresh failure and cleans both staged objects after commit. */
    @Test
    void uploadDocumentsCleansDuplicateFoundAtInsert() throws Exception {
        log.info("Testing duplicate detected during insert");
        var file = new MockMultipartFile("files", "receipt.jpg", "image/jpeg", new byte[]{1, 2, 3});
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenReturn(0);
        when(thumbnails.createAndStore(eq(file), anyString(), anyString())).thenReturn("preview.jpg");
        UUID failedId = UUID.randomUUID();
        when(documentRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
            List<DocumentEntity> documents = invocation.getArgument(0);
            assertEquals(1, documents.size());
            DocumentEntity failed = documents.getFirst();
            assertNull(failed.getId());
            assertNull(failed.getUploadedAt());
            assertNull(failed.getObjectKey());
            assertNull(failed.getThumbnailObjectKey());
            assertEquals(UploadStatus.FAILED, failed.getUploadStatus());
            failed.setId(failedId);
            failed.setUploadedAt(OffsetDateTime.now(ZoneOffset.UTC));
            return documents;
        });

        var item = documentUploadService.uploadDocuments(List.of(file), 12L).getItems().getFirst();

        assertEquals(failedId, item.getId());
        assertEquals(UploadStatus.FAILED, item.getUploadStatus());
        assertEquals(DocumentState.UPLOADED_FAILED, item.getCurrentState());
        assertEquals("DUPLICATE_FILE", item.getErrorCode());
        assertNull(item.getUploadedAt());
        var put = ArgumentCaptor.forClass(PutObjectArgs.class);
        var removed = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        var outcome = ArgumentCaptor.forClass(DocumentEntity.class);
        InOrder order = inOrder(documentRepository, minioClient, notifications, connection);
        order.verify(documentRepository).findExistingChecksums(any(), any(), any(), any());
        order.verify(minioClient).putObject(put.capture());
        order.verify(documentRepository).insertUploadedIfAbsent(any(), any(), any());
        order.verify(documentRepository).saveAllAndFlush(any());
        order.verify(notifications).recordOutcome(outcome.capture());
        assertEquals(failedId, outcome.getValue().getId());
        order.verify(connection).commit();
        order.verify(minioClient, times(2)).removeObject(removed.capture());
        assertEquals(List.of(put.getValue().object(), "preview.jpg"),
                removed.getAllValues().stream().map(RemoveObjectArgs::object).toList());
        verifyNoMoreInteractions(documentRepository, minioClient);
        verifyNoInteractions(extractionMessageService);
        log.info("Verified cleanup of duplicate found at insert");
    }

    /** Keeps the successful upload and dispatches only that file when a sibling conflicts at insert. */
    @Test
    void uploadDocumentsCommitsNewFileAlongsideInsertConflict() throws Exception {
        log.info("Testing a mixed batch with one conflicting insert");
        var duplicate = new MockMultipartFile("files", "duplicate.png", "image/png", new byte[]{2});
        var valid = new MockMultipartFile("files", "valid.png", "image/png", new byte[]{1});
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenAnswer(invocation -> {
            DocumentEntity document = invocation.getArgument(0);
            return document.getOriginalFilename().equals("duplicate.png") ? 0 : 1;
        });
        when(documentRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
            List<DocumentEntity> failed = invocation.getArgument(0);
            assertEquals(1, failed.size());
            assertEquals("duplicate.png", failed.getFirst().getOriginalFilename());
            assertEquals(UploadStatus.FAILED, failed.getFirst().getUploadStatus());
            failed.getFirst().setId(UUID.randomUUID());
            return failed;
        });

        var items = documentUploadService.uploadDocuments(List.of(duplicate, valid), 12L).getItems();

        assertEquals(List.of("duplicate.png", "valid.png"),
                items.stream().map(DocumentUploadItemResponse::getOriginalFilename).toList());
        assertEquals("DUPLICATE_FILE", items.getFirst().getErrorCode());
        assertEquals(UploadStatus.UPLOADED, items.getLast().getUploadStatus());
        assertNotNull(items.getLast().getId());
        verify(documentRepository).findExistingChecksums(any(), any(), any(), any());
        verify(documentRepository, times(2)).insertUploadedIfAbsent(any(), any(), any());
        var put = ArgumentCaptor.forClass(PutObjectArgs.class);
        var removed = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        var outcomes = ArgumentCaptor.forClass(DocumentEntity.class);
        InOrder order = inOrder(minioClient, documentRepository, notifications, connection, extractionMessageService);
        order.verify(minioClient, times(2)).putObject(put.capture());
        order.verify(documentRepository).saveAllAndFlush(any());
        order.verify(notifications, times(2)).recordOutcome(outcomes.capture());
        assertEquals(items.stream().map(DocumentUploadItemResponse::getId).toList(),
                outcomes.getAllValues().stream().map(DocumentEntity::getId).toList());
        order.verify(connection).commit();
        order.verify(minioClient).removeObject(removed.capture());
        assertEquals(put.getAllValues().getFirst().object(), removed.getValue().object());
        DocumentEntity uploaded = outcomes.getAllValues().getLast();
        assertEquals(put.getAllValues().getLast().object(), uploaded.getObjectKey());
        order.verify(extractionMessageService).sendExtract(uploaded);
        verifyNoMoreInteractions(minioClient, extractionMessageService);
        log.info("Verified independent cleanup and dispatch after mixed batch commit");
    }

    /** Keeps identical content independent across owners while rejecting a repeat upload by its owner. */
    @Test
    void uploadDocumentsScopesDuplicatesAndExtractionToEachOwner() throws Exception {
        log.info("Testing independent uploads of identical content across owners");
        var file = new MockMultipartFile("files", "receipt.pdf", "application/pdf", new byte[]{1, 2, 3});
        List<DocumentEntity> persisted = new java.util.ArrayList<>();
        when(documentRepository.findExistingChecksums(
                any(), any(), eq(CommonStatus.ACTIVE), eq(UploadStatus.UPLOADED)))
                .thenAnswer(invocation -> {
                    Set<String> checksums = invocation.getArgument(1);
                    return persisted.stream()
                            .filter(document -> document.getUploadedById().equals(invocation.getArgument(0))
                                    && document.getUploadStatus() == UploadStatus.UPLOADED)
                            .map(DocumentEntity::getChecksumSha256)
                            .filter(checksums::contains)
                            .collect(java.util.stream.Collectors.toSet());
                });
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenAnswer(invocation -> {
            persisted.add(invocation.getArgument(0));
            return 1;
        });
        when(documentRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
            List<DocumentEntity> documents = invocation.getArgument(0);
            documents.forEach(document -> document.setId(UUID.randomUUID()));
            persisted.addAll(documents);
            return documents;
        });

        for (Long owner : List.of(12L, 13L, 12L)) {
            documentUploadService.uploadDocuments(List.of(file), owner);

        }

        assertEquals(List.of(UploadStatus.UPLOADED, UploadStatus.UPLOADED, UploadStatus.FAILED),
                persisted.stream().map(DocumentEntity::getUploadStatus).toList());
        assertEquals("DUPLICATE_FILE", persisted.get(2).getErrorCode());
        assertEquals(persisted.get(0).getChecksumSha256(), persisted.get(1).getChecksumSha256());
        org.junit.jupiter.api.Assertions.assertNotEquals(persisted.get(0).getId(), persisted.get(1).getId());
        org.junit.jupiter.api.Assertions.assertNotEquals(
                persisted.get(0).getObjectKey(), persisted.get(1).getObjectKey());
        verify(minioClient, times(2)).putObject(any(PutObjectArgs.class));
        verify(minioClient, never()).removeObject(any(RemoveObjectArgs.class));
        assertNull(persisted.get(2).getObjectKey());
        verify(extractionMessageService).sendExtract(persisted.get(0));
        verify(extractionMessageService).sendExtract(persisted.get(1));
        verifyNoMoreInteractions(extractionMessageService);
        assertEquals(List.of(12L, 13L, 12L), persisted.stream().map(DocumentEntity::getUploadedById).toList());
        verify(documentRepository, times(2)).insertUploadedIfAbsent(any(), any(), any());
        log.info("Independent owner uploads and duplicate rejection verified successfully");
    }

    /** Inserts only the first copy, saves the duplicate through JPA and defers dispatch until commit. */
    @Test
    void uploadDocumentsRejectsLaterDuplicateInSameBatch() throws Exception {
        log.info("Testing duplicate document rejection inside one batch");
        MockMultipartFile first = new MockMultipartFile(
                "files", "first.pdf", "application/pdf", "same-pdf-data".getBytes());
        MockMultipartFile second = new MockMultipartFile(
                "files", "second.pdf", "application/pdf", "same-pdf-data".getBytes());
        when(documentRepository.insertUploadedIfAbsent(any(), any(), any())).thenReturn(1);
        when(documentRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
            List<DocumentEntity> documents = invocation.getArgument(0);
            assertEquals(1, documents.size());
            assertEquals("second.pdf", documents.getFirst().getOriginalFilename());
            documents.forEach(document -> {
                document.setId(UUID.randomUUID());
                document.setUploadedAt(OffsetDateTime.now(ZoneOffset.UTC));
            });
            return documents;
        });

        DocumentUploadResponse response = documentUploadService.uploadDocuments(List.of(first, second), 12L);

        assertEquals(UploadStatus.UPLOADED, response.getItems().get(0).getUploadStatus());
        assertEquals(UploadStatus.FAILED, response.getItems().get(1).getUploadStatus());
        assertEquals("DUPLICATE_FILE", response.getItems().get(1).getErrorCode());
        verify(minioClient, times(1)).putObject(any(PutObjectArgs.class));
        InOrder order = inOrder(minioClient, dataSource, documentRepository, connection,
                statusNotifications, extractionMessageService);
        order.verify(minioClient).putObject(any(PutObjectArgs.class));
        order.verify(dataSource).getConnection();
        order.verify(documentRepository).insertUploadedIfAbsent(any(), any(), any());
        order.verify(documentRepository).saveAllAndFlush(any());
        order.verify(connection).commit();
        order.verify(connection).close();
        order.verify(statusNotifications, times(2)).notifyCommitted(any());
        order.verify(extractionMessageService).sendExtract(any());

        ArgumentCaptor<DocumentEntity> extractionDocument = ArgumentCaptor.forClass(DocumentEntity.class);
        verify(extractionMessageService).sendExtract(extractionDocument.capture());
        assertEquals(response.getItems().getFirst().getId(), extractionDocument.getValue().getId());
        assertEquals("first.pdf", extractionDocument.getValue().getOriginalFilename());
        assertEquals(UploadStatus.UPLOADED, extractionDocument.getValue().getUploadStatus());
        verifyNoMoreInteractions(extractionMessageService);
        log.info("In-batch duplicate document rejection test completed successfully");
    }

    /** Verifies that an employee resends their existing uploaded file without writing MinIO or replacing metadata. */
    @Test
    void retryExtractionResendsUploadedDocumentWithinEmployeeScope() {
        log.info("Testing employee extraction retry for an uploaded document");
        verifySuccessfulRetry(DocumentState.UPLOADED, UserRole.EMPLOYEE, false);
        log.info("Employee extraction retry test completed successfully");
    }

    /** Verifies that a manager can resend a failed extraction while retaining the existing file and document ID. */
    @Test
    void retryExtractionResendsFailedDocumentWithinManagerScope() {
        log.info("Testing manager extraction retry for a failed document");
        verifySuccessfulRetry(DocumentState.EXTRACT_FAILED, UserRole.MANAGER, true);
        log.info("Manager extraction retry test completed successfully");
    }

    /** Verifies a previous dispatch failure can be retried using the existing stored file. */
    @Test
    void retryExtractionResendsPendingFailureDocument() {
        log.info("Testing extraction retry for pending failure");
        verifySuccessfulRetry(DocumentState.PENDING_FAILURE, UserRole.EMPLOYEE, false);
        log.info("Pending failure extraction retry test completed successfully");
    }

    /** Verifies that invisible or missing documents cannot expose their metadata or dispatch extraction. */
    @Test
    void retryExtractionRejectsDocumentOutsideVisibleScope() {
        log.info("Testing extraction retry for an invisible document");
        UUID documentId = UUID.randomUUID();
        when(documentRepository.findVisibleDocumentForUpdate(documentId, 12L, false))
                .thenReturn(Optional.empty());

        assertThrows(DocumentNotFoundException.class,
                () -> documentUploadService.retryExtraction(documentId, 12L, UserRole.EMPLOYEE));

        verify(documentRepository).findVisibleDocumentForUpdate(documentId, 12L, false);
        verifyNoMoreInteractions(documentRepository);
        verifyNoInteractions(minioClient, extractionMessageService);
        log.info("Invisible document extraction retry test completed successfully");
    }

    /** Verifies that processing, completed, review, and failed-upload documents cannot be dispatched again. */
    @Test
    void retryExtractionRejectsStatesOutsideApprovedRetryScope() {
        log.info("Testing extraction retry state validation");
        for (DocumentState state : List.of(DocumentState.PROCESSING, DocumentState.EXTRACT_SUCCESS,
                DocumentState.REVIEW_REQUIRED, DocumentState.UPLOADED_FAILED)) {
            DocumentEntity document = retryDocument(state);
            when(documentRepository.findVisibleDocumentForUpdate(document.getId(), 12L, false))
                    .thenReturn(Optional.of(document));

            DocumentRetryException exception = assertThrows(DocumentRetryException.class,
                    () -> documentUploadService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE));

            assertEquals(DocumentRetryException.Reason.NOT_ALLOWED, exception.getReason());
            assertEquals(state, document.getCurrentState());
        }

        verify(documentRepository, never()).saveAndFlush(any(DocumentEntity.class));
        verifyNoInteractions(minioClient, extractionMessageService);
        log.info("Extraction retry state validation test completed successfully");
    }

    /** Verifies that missing or blank storage keys are rejected without attempting AI dispatch. */
    @Test
    void retryExtractionRejectsMissingObjectKey() {
        log.info("Testing extraction retry storage key validation");
        for (String objectKey : new String[] {null, "", "   "}) {
            DocumentEntity document = retryDocument(DocumentState.UPLOADED);
            document.setObjectKey(objectKey);
            when(documentRepository.findVisibleDocumentForUpdate(document.getId(), 12L, false))
                    .thenReturn(Optional.of(document));

            DocumentRetryException exception = assertThrows(DocumentRetryException.class,
                    () -> documentUploadService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE));

            assertEquals(DocumentRetryException.Reason.NOT_ALLOWED, exception.getReason());
            assertEquals(DocumentState.UPLOADED, document.getCurrentState());
        }

        verify(documentRepository, never()).saveAndFlush(any(DocumentEntity.class));
        verifyNoInteractions(minioClient, extractionMessageService);
        log.info("Extraction retry storage key validation test completed successfully");
    }

    /** Verifies that a file not successfully uploaded cannot be retried even when it has a storage key. */
    @Test
    void retryExtractionRejectsUnsuccessfulUpload() {
        log.info("Testing extraction retry upload completion validation");
        for (UploadStatus uploadStatus : List.of(UploadStatus.UPLOADING, UploadStatus.FAILED)) {
            DocumentEntity document = retryDocument(DocumentState.UPLOADED);
            document.setUploadStatus(uploadStatus);
            when(documentRepository.findVisibleDocumentForUpdate(document.getId(), 12L, false))
                    .thenReturn(Optional.of(document));

            DocumentRetryException exception = assertThrows(DocumentRetryException.class,
                    () -> documentUploadService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE));

            assertEquals(DocumentRetryException.Reason.NOT_ALLOWED, exception.getReason());
            assertEquals(uploadStatus, document.getUploadStatus());
            assertEquals(DocumentState.UPLOADED, document.getCurrentState());
        }

        verify(documentRepository, never()).saveAndFlush(any(DocumentEntity.class));
        verifyNoInteractions(minioClient, extractionMessageService);
        log.info("Extraction retry upload completion validation test completed successfully");
    }

    /** Verifies a failed retry commits pending failure while reporting a dispatch error. */
    @Test
    void retryExtractionCommitsPendingFailureWhenDispatchFails() {
        log.info("Testing extraction retry dispatch failure");
        DocumentEntity document = retryDocument(DocumentState.EXTRACT_FAILED);
        when(documentRepository.findVisibleDocumentForUpdate(document.getId(), 12L, false))
                .thenReturn(Optional.of(document));
        when(extractionMessageService.publishExtract(document)).thenReturn(false);

        var transactionManager = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        var transactionStatus = org.mockito.Mockito.mock(org.springframework.transaction.TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        var interceptor = new org.springframework.transaction.interceptor.TransactionInterceptor(
                transactionManager, new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
        var proxyFactory = new org.springframework.aop.framework.ProxyFactory(documentUploadService);
        proxyFactory.addAdvice(interceptor);
        var transactionalService = (DocumentUploadService) proxyFactory.getProxy();

        DocumentRetryException exception = assertThrows(DocumentRetryException.class,
                () -> transactionalService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE));

        assertEquals(DocumentRetryException.Reason.DISPATCH_FAILED, exception.getReason());
        assertEquals(DocumentState.PENDING_FAILURE, document.getCurrentState());
        assertEquals("EXTRACTION_DISPATCH_FAILED", document.getErrorCode());
        assertEquals("Không thể gửi tài liệu sang AI trích xuất", document.getErrorMessage());
        assertEquals(UploadStatus.UPLOADED, document.getUploadStatus());
        verify(transactionManager).commit(transactionStatus);
        verify(transactionManager, never()).rollback(any());
        verify(extractionMessageService).publishExtract(document);
        verifyNoMoreInteractions(extractionMessageService);
        verify(documentRepository).saveAndFlush(document);
        verifyNoInteractions(minioClient);
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
        log.info("Extraction retry dispatch failure test completed successfully");
    }

    /** Verifies that failure to persist PROCESSING is reported without sending the successful message twice. */
    @Test
    void retryExtractionDoesNotRepublishAfterPersistenceFailure() {
        log.info("Testing extraction retry persistence failure after dispatch");
        DocumentEntity document = retryDocument(DocumentState.EXTRACT_FAILED);
        IllegalStateException persistenceFailure = new IllegalStateException("database unavailable");
        when(documentRepository.findVisibleDocumentForUpdate(document.getId(), 12L, false))
                .thenReturn(Optional.of(document));
        when(extractionMessageService.publishExtract(document)).thenReturn(true);
        when(documentRepository.saveAndFlush(document)).thenThrow(persistenceFailure);

        DocumentRetryException exception = assertThrows(DocumentRetryException.class,
                () -> documentUploadService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE));

        assertEquals(DocumentRetryException.Reason.PERSISTENCE_FAILED, exception.getReason());
        assertSame(persistenceFailure, exception.getCause());
        InOrder order = inOrder(extractionMessageService, documentRepository);
        order.verify(extractionMessageService).publishExtract(document);
        order.verify(documentRepository).saveAndFlush(document);
        verifyNoMoreInteractions(extractionMessageService);
        verifyNoInteractions(minioClient);
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
        log.info("Extraction retry persistence failure test completed successfully");
    }

    /** Verifies that a subsequent retry observes PROCESSING and cannot resend the same extraction request. */
    @Test
    void retryExtractionRejectsAnotherRetryAfterProcessingStarts() {
        log.info("Testing repeat extraction retry after successful dispatch");
        DocumentEntity document = retryDocument(DocumentState.UPLOADED);
        when(documentRepository.findVisibleDocumentForUpdate(document.getId(), 12L, false))
                .thenReturn(Optional.of(document));
        when(extractionMessageService.publishExtract(document)).thenReturn(true);
        when(documentRepository.saveAndFlush(document)).thenReturn(document);

        documentUploadService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE);
        DocumentRetryException exception = assertThrows(DocumentRetryException.class,
                () -> documentUploadService.retryExtraction(document.getId(), 12L, UserRole.EMPLOYEE));

        assertEquals(DocumentRetryException.Reason.NOT_ALLOWED, exception.getReason());
        assertEquals(DocumentState.PROCESSING, document.getCurrentState());
        verify(extractionMessageService).publishExtract(document);
        verifyNoMoreInteractions(extractionMessageService);
        verify(documentRepository).saveAndFlush(document);
        verifyNoInteractions(minioClient);
        log.info("Repeat extraction retry test completed successfully");
    }

    /** Checks retry dispatch ordering, role scope, retained metadata, and the response after saving PROCESSING. */
    private void verifySuccessfulRetry(DocumentState initialState, UserRole role, boolean manager) {
        log.info("Verifying successful extraction retry. state={}, role={}", initialState, role);
        DocumentEntity document = retryDocument(initialState);
        document.setErrorCode("PREVIOUS_ERROR");
        document.setErrorMessage("Previous failure");
        Long originalOwnerId = manager ? 99L : 12L;
        document.setUploadedById(originalOwnerId);
        UUID originalId = document.getId();
        String originalKey = document.getObjectKey();
        OffsetDateTime originalUploadedAt = document.getUploadedAt();
        when(documentRepository.findVisibleDocumentForUpdate(originalId, 12L, manager))
                .thenReturn(Optional.of(document));
        when(extractionMessageService.publishExtract(document)).thenAnswer(invocation -> {
            assertEquals(initialState, document.getCurrentState());
            assertEquals(originalId, document.getId());
            assertEquals(originalKey, document.getObjectKey());
            return true;
        });
        when(documentRepository.saveAndFlush(document)).thenAnswer(invocation -> {
            assertEquals(DocumentState.PROCESSING, document.getCurrentState());
            return document;
        });

        DocumentUploadItemResponse response = documentUploadService.retryExtraction(originalId, 12L, role);
        verify(statusNotifications).afterCommit(document, initialState);

        assertEquals(originalId, response.getId());
        assertEquals("receipt.jpg", response.getOriginalFilename());
        assertEquals("image/jpeg", response.getMimeType());
        assertEquals(100L, response.getFileSize());
        assertEquals(UploadStatus.UPLOADED, response.getUploadStatus());
        assertEquals(DocumentState.PROCESSING, response.getCurrentState());
        assertNull(document.getErrorCode());
        assertNull(document.getErrorMessage());
        org.junit.jupiter.api.Assertions.assertNotNull(document.getProcessingStartedAt());
        assertNull(response.getErrorCode());
        assertNull(response.getErrorMessage());
        assertEquals(originalUploadedAt, response.getUploadedAt());
        assertEquals(originalKey, document.getObjectKey());
        assertEquals("existing-checksum", document.getChecksumSha256());
        assertEquals(CommonStatus.ACTIVE, document.getStatus());
        assertEquals(originalOwnerId, document.getUploadedById());
        InOrder order = inOrder(documentRepository, extractionMessageService);
        order.verify(documentRepository).findVisibleDocumentForUpdate(originalId, 12L, manager);
        order.verify(extractionMessageService).publishExtract(document);
        order.verify(documentRepository).saveAndFlush(document);
        verifyNoMoreInteractions(documentRepository, extractionMessageService);
        verifyNoInteractions(minioClient);
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
        log.info("Successful extraction retry verified. documentId={}", originalId);
    }

    /** Builds an existing, successfully stored document whose ID and storage metadata must survive a retry. */
    private DocumentEntity retryDocument(DocumentState state) {
        log.info("Creating existing document fixture for extraction retry. state={}", state);
        DocumentEntity document = DocumentEntity.builder()
                .id(UUID.randomUUID())
                .originalFilename("receipt.jpg")
                .mimeType("image/jpeg")
                .fileSize(100L)
                .objectKey("2026/10/existing-receipt.jpg")
                .checksumSha256("existing-checksum")
                .status(CommonStatus.ACTIVE)
                .uploadStatus(UploadStatus.UPLOADED)
                .currentState(state)
                .uploadedById(12L)
                .uploadedAt(OffsetDateTime.of(2026, 10, 1, 9, 0, 0, 0, ZoneOffset.UTC))
                .build();
        log.info("Existing extraction retry document fixture created. documentId={}", document.getId());
        return document;
    }
}
