package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.CommonStatus;
import org.involens_be.common.DocumentState;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.repository.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Verifies unanswered extractions are released for retry without overwriting newer document states. */
@Slf4j
@ExtendWith(MockitoExtension.class)
class ExtractionTimeoutServiceTest {

    @Mock private DocumentRepository documents;
    @Mock private NotificationService notifications;
    @Mock private DocumentStatusNotificationService statusNotifications;
    @Mock private PlatformTransactionManager transactionManager;
    private ExtractionTimeoutService service;

    /** Prepares the job with a 45-minute timeout and a transaction manager that needs no database. */
    @BeforeEach
    void setUp() {
        log.info("Preparing extraction timeout test");
        service = new ExtractionTimeoutService(documents, notifications, statusNotifications, transactionManager);
        ReflectionTestUtils.setField(service, "processingTimeout", Duration.ofMinutes(45));
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    /** Builds an active document that entered PROCESSING the given number of minutes ago. */
    private DocumentEntity processingDocument(long minutesAgo) {
        return DocumentEntity.builder().id(UUID.randomUUID()).status(CommonStatus.ACTIVE)
                .currentState(DocumentState.PROCESSING)
                .processingStartedAt(OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(minutesAgo)).build();
    }

    /** Returns the given documents from the timeout scan and from the per-document lock. */
    private void scanFinds(DocumentEntity... found) {
        when(documents.findIdsByStateAndProcessingStartedBefore(eq(DocumentState.PROCESSING), any()))
                .thenReturn(List.of(found).stream().map(DocumentEntity::getId).toList());
        for (DocumentEntity document : found) {
            lenient().when(documents.findByIdForExtractionUpdate(document.getId())).thenReturn(Optional.of(document));
        }
    }

    /** Marks an unanswered document failed with the timeout reason and notifies its uploader. */
    @Test
    void marksTimedOutDocumentAsFailed() {
        log.info("Testing timeout of an unanswered extraction");
        DocumentEntity document = processingDocument(60);
        scanFinds(document);

        service.failTimedOutDocuments();

        assertEquals(DocumentState.EXTRACT_FAILED, document.getCurrentState());
        assertEquals(ExtractionTimeoutService.TIMEOUT_CODE, document.getErrorCode());
        assertEquals(ExtractionTimeoutService.TIMEOUT_MESSAGE, document.getErrorMessage());
        verify(documents).save(document);
        verify(notifications).recordOutcome(document);
        verify(statusNotifications).afterCommit(document, DocumentState.PROCESSING);
    }

    /** Uses the configured timeout to compute the scan cutoff. */
    @Test
    void scansWithConfiguredTimeout() {
        log.info("Testing the timeout scan cutoff");
        var cutoff = org.mockito.ArgumentCaptor.forClass(OffsetDateTime.class);
        when(documents.findIdsByStateAndProcessingStartedBefore(eq(DocumentState.PROCESSING), cutoff.capture()))
                .thenReturn(List.of());
        OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(45);

        service.failTimedOutDocuments();

        OffsetDateTime after = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(45);
        org.junit.jupiter.api.Assertions.assertFalse(cutoff.getValue().isBefore(before));
        org.junit.jupiter.api.Assertions.assertFalse(cutoff.getValue().isAfter(after));
        verifyNoInteractions(notifications, statusNotifications, transactionManager);
    }

    /** Leaves a document alone when its AI result arrived between the scan and the lock. */
    @Test
    void skipsDocumentWhoseResultArrivedAfterScan() {
        log.info("Testing timeout when the document already advanced");
        DocumentEntity document = processingDocument(60);
        scanFinds(document);
        document.setCurrentState(DocumentState.EXTRACT_SUCCESS);

        service.failTimedOutDocuments();

        assertEquals(DocumentState.EXTRACT_SUCCESS, document.getCurrentState());
        assertNull(document.getErrorCode());
        verify(documents, never()).save(any());
        verifyNoInteractions(notifications, statusNotifications);
    }

    /** Leaves a document alone when a retry restarted its processing time after the scan. */
    @Test
    void skipsDocumentRetriedAfterScan() {
        log.info("Testing timeout when the document was retried");
        DocumentEntity document = processingDocument(60);
        scanFinds(document);
        document.setProcessingStartedAt(OffsetDateTime.now(ZoneOffset.UTC));

        service.failTimedOutDocuments();

        assertEquals(DocumentState.PROCESSING, document.getCurrentState());
        verify(documents, never()).save(any());
        verifyNoInteractions(notifications, statusNotifications);
    }

    /** Continues with the remaining documents when one cannot be updated. */
    @Test
    void continuesAfterOneDocumentFails() {
        log.info("Testing timeout isolation between documents");
        DocumentEntity broken = processingDocument(60);
        DocumentEntity healthy = processingDocument(90);
        scanFinds(broken, healthy);
        doThrow(new IllegalStateException("database unavailable")).when(documents).save(broken);

        service.failTimedOutDocuments();

        assertEquals(DocumentState.EXTRACT_FAILED, healthy.getCurrentState());
        verify(notifications).recordOutcome(healthy);
        verify(notifications, never()).recordOutcome(broken);
    }
}
