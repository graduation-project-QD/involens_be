package org.involens_be.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.DocumentState;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.repository.DocumentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/** Releases documents whose extraction request AI never answered, so uploaders can retry them. */
@Slf4j(topic = "EXTRACTION-TIMEOUT-SERVICE")
@Service
@RequiredArgsConstructor
public class ExtractionTimeoutService {

    public static final String TIMEOUT_CODE = "EXTRACTION_TIMEOUT";
    public static final String TIMEOUT_MESSAGE =
            "AI không trả kết quả trong thời gian cho phép. Vui lòng gửi lại tài liệu.";

    private final DocumentRepository documents;
    private final NotificationService notifications;
    private final DocumentStatusNotificationService statusNotifications;
    private final PlatformTransactionManager transactionManager;

    /** Longest time a document may stay in PROCESSING before it is treated as unanswered. */
    @Value("${app.extraction.processing-timeout:PT45M}")
    private Duration processingTimeout = Duration.ofMinutes(45);

    /**
     * Periodically marks documents left in PROCESSING beyond the timeout as EXTRACT_FAILED.
     * Each document is handled in its own transaction so one failure does not block the others.
     */
    @Scheduled(fixedDelayString = "${app.extraction.timeout-check-interval:PT5M}")
    public void failTimedOutDocuments() {
        log.info("Start checking for timed-out extractions.");
        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minus(processingTimeout);
        List<UUID> documentIds = documents.findIdsByStateAndProcessingStartedBefore(DocumentState.PROCESSING, cutoff);
        if (documentIds.isEmpty()) {
            return;
        }
        log.info("Found timed-out extractions. count={}", documentIds.size());
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        for (UUID documentId : documentIds) {
            try {
                transaction.executeWithoutResult(status -> failIfStillTimedOut(documentId, cutoff));
            } catch (RuntimeException exception) {
                log.warn("Could not mark the extraction as timed out. documentId={}", documentId, exception);
            }
        }
        log.info("Finished checking for timed-out extractions.");
    }

    /**
     * Locks one document and, only if it is still PROCESSING past the cutoff, records EXTRACT_FAILED with the
     * timeout reason, a failure notification and a status push after commit. A result or retry that arrived
     * since the scan leaves the document untouched.
     */
    private void failIfStillTimedOut(UUID documentId, OffsetDateTime cutoff) {
        log.info("Start marking a timed-out extraction. documentId={}", documentId);
        DocumentEntity document = documents.findByIdForExtractionUpdate(documentId).orElse(null);
        if (document == null || document.getCurrentState() != DocumentState.PROCESSING
                || document.getProcessingStartedAt() == null
                || !document.getProcessingStartedAt().isBefore(cutoff)) {
            log.info("Skipping a document that is no longer timed out. documentId={}", documentId);
            return;
        }
        document.setCurrentState(DocumentState.EXTRACT_FAILED);
        document.setErrorCode(TIMEOUT_CODE);
        document.setErrorMessage(TIMEOUT_MESSAGE);
        documents.save(document);
        notifications.recordOutcome(document);
        statusNotifications.afterCommit(document, DocumentState.PROCESSING);
        log.info("Marked the extraction as timed out. documentId={}", documentId);
    }
}
