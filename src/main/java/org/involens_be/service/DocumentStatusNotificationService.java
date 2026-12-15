package org.involens_be.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.CommonStatus;
import org.involens_be.common.DocumentState;
import org.involens_be.dto.response.DocumentStatusResponse;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.repository.DocumentRepository;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Delivers active document transitions after persistence, without affecting committed business operations. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentStatusNotificationService {
    private final SimpMessagingTemplate messagingTemplate;
    private final WebSocketSessionService sessions;
    private final DocumentRepository documents;
    private final PlatformTransactionManager transactionManager;

    /** Captures a new active document or changed state and defers delivery until its transaction commits. */
    public void afterCommit(DocumentEntity document, DocumentState previousState) {
        log.info("Start scheduling a document status notification.");
        if (document.getStatus() != CommonStatus.ACTIVE || previousState == document.getCurrentState()) {
            return;
        }
        DocumentStatusChangedEvent event = new DocumentStatusChangedEvent(document.getUploadedById(),
                new DocumentStatusResponse(document.getId(), document.getCurrentState(),
                        document.getErrorCode(), document.getErrorMessage()));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Document status notification requires transaction synchronization");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /** Sends the captured transition only when the document transaction has committed successfully. */
            @Override
            public void afterCommit() {
                log.info("Start processing a committed status change.");
                notifyCommitted(event);
            }
        });
    }

    /** Sends an already committed snapshot to authorized live sessions, suppressing notification failures. */
    public void notifyCommitted(DocumentStatusChangedEvent event) {
        log.info("Start sending a committed status change.");
        try {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            transaction.setReadOnly(true);
            Boolean active = transaction.execute(status -> documents.findByIdAndStatus(
                    event.payload().documentId(), CommonStatus.ACTIVE).isPresent());
            if (!Boolean.TRUE.equals(active)) {
                return;
            }
            for (String sessionId : sessions.recipients(event.ownerId())) {
                try {
                    messagingTemplate.convertAndSendToUser(sessionId, "/queue/document-status", event.payload());
                } catch (RuntimeException exception) {
                    // Continue delivery to the remaining sessions.
                }
            }
        } catch (RuntimeException exception) {
            // A failed notification cannot undo the committed transaction.
        }
    }
}
