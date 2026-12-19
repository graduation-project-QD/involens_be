package org.involens_be.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.*;
import org.involens_be.dto.response.NotificationResponse;
import org.involens_be.entity.*;
import org.involens_be.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** Maintains durable uploader-only notifications, one per file outcome. */
@Service @RequiredArgsConstructor @Slf4j
public class NotificationService {
    private final NotificationRepository notifications;
    private final NotificationItemRepository items;
    private final DocumentRepository documents;
    private final NotificationPushService push;

    /** Records an upload or AI outcome in the caller's transaction, excluding intermediate states. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordOutcome(DocumentEntity document) {
        log.info("Start recording an extraction outcome.");
        if (document.getStatus() != CommonStatus.ACTIVE) {
            return;
        }
        NotificationType type = switch (document.getCurrentState()) {
            case EXTRACT_SUCCESS -> NotificationType.SUCCESS;
            case REVIEW_REQUIRED -> NotificationType.REVIEW_REQUIRED;
            case UPLOADED_FAILED, EXTRACT_FAILED, PENDING_FAILURE -> NotificationType.FAILURE;
            default -> null;
        };
        if (type == null) {
            return;
        }
        notifications.lockOwner(document.getUploadedById());
        add(document.getUploadedById(), type, document.getId(), document.getId(),
                document.getOriginalFilename(), document.getErrorCode(), document.getErrorMessage());
    }

    /** Removes outstanding review contributions and informs the uploader only when someone else approved. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordApproval(DocumentEntity document, DocumentState previousState, Long reviewerId) {
        log.info("Start recording an approval.");
        if (document.getStatus() != CommonStatus.ACTIVE || previousState == DocumentState.EXTRACT_SUCCESS) {
            return;
        }
        Long owner = document.getUploadedById();
        notifications.lockOwner(owner);
        for (NotificationEntity notification : notifications.findContaining(owner, NotificationType.REVIEW_REQUIRED, document.getId())) {
            items.findByNotificationIdAndDocumentIdAndActiveTrue(notification.getId(), document.getId()).ifPresent(item -> {
                item.setActive(false);
                items.save(item);
                notification.setItemCount(notification.getItemCount() - 1);
                notification.setVisible(notification.getItemCount() > 0);
                notification.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
                notifications.save(notification);
                push.afterCommit(owner, notification.getId());
            });
        }
        if (!Objects.equals(owner, reviewerId)) {
            add(owner, NotificationType.SUCCESS, document.getId(), document.getId(), document.getOriginalFilename(), null, null);
        }
    }

    /**
     * Commits dispatch state and its failure notification together after the upload transaction has completed.
     * A PROCESSING dispatch also stores the processing start time used by the extraction timeout job.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int recordDispatch(DocumentEntity document, DocumentState state) {
        log.info("Start recording a dispatch.");
        String errorCode = state == DocumentState.PENDING_FAILURE ? ExtractionMessageService.DISPATCH_FAILED_CODE : null;
        String errorMessage = state == DocumentState.PENDING_FAILURE ? ExtractionMessageService.DISPATCH_FAILED_MESSAGE : null;
        OffsetDateTime processingStartedAt = state == DocumentState.PROCESSING ? OffsetDateTime.now(ZoneOffset.UTC) : null;
        int updated = documents.updateDispatchStateIfMatching(document.getId(), DocumentState.UPLOADED, state,
                errorCode, errorMessage, processingStartedAt);
        if (updated > 0 && state == DocumentState.PENDING_FAILURE) {
            notifications.lockOwner(document.getUploadedById());
            add(document.getUploadedById(), NotificationType.FAILURE, document.getId(), document.getId(),
                    document.getOriginalFilename(), errorCode, errorMessage);
        }
        return updated;
    }

    /** Records each failed file after an upload rollback, when no persisted document is available. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordUploadRollback(Long owner, Map<UUID, String> files) {
        log.info("Start recording an upload rollback.");
        notifications.lockOwner(owner);
        files.forEach((source, filename) -> add(owner, NotificationType.FAILURE, source, null, filename,
                "UPLOAD_ROLLED_BACK", "Lần tải lên thất bại. Vui lòng tải lại tài liệu."));
    }

    /** Creates one entry per unique unread file outcome while the uploader's transaction lock is held. */
    private void add(Long owner, NotificationType type, UUID sourceId, UUID documentId,
                     String filename, String errorCode, String errorMessage) {
        log.info("Recording file notification. source={} type={}", sourceId, type);
        if (notifications.existsUnreadSource(owner, type, sourceId)) {
            log.debug("Skipping duplicate unread outcome. source={} type={}", sourceId, type);
            return;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        NotificationEntity notification = notifications.save(NotificationEntity.builder()
                .recipientId(owner).type(type).itemCount(1).visible(true).createdAt(now).updatedAt(now).build());
        items.save(NotificationItemEntity.builder().notificationId(notification.getId()).sourceId(sourceId)
                .documentId(documentId).filename(filename).errorCode(errorCode).errorMessage(errorMessage)
                .active(true).createdAt(now).build());
        push.afterCommit(owner, notification.getId());
        log.info("Registered file notification. id={}", notification.getId());
    }

    /** Lists visible entries newest first, attaching file details only for single-file entries. */
    @Transactional(readOnly = true)
    public NotificationResponse.Listing list(Long owner, int page, int pageSize) {
        log.info("Start listing notifications.");
        var result = notifications.findByRecipientIdAndVisibleTrue(owner, pagination(page, pageSize));
        var ids = result.getContent().stream().filter(entry -> entry.getItemCount() == 1)
                .map(NotificationEntity::getId).toList();
        Map<UUID, NotificationItemEntity> files = new HashMap<>();
        if (!ids.isEmpty()) {
            for (var file : items.findByNotificationIdInAndActiveTrue(ids)) {
                files.put(file.getNotificationId(), file);
            }
        }
        var entries = result.map(entry -> response(entry, files.get(entry.getId()))).getContent();
        log.debug("Listed {} notifications with {} file details", entries.size(), files.size());
        return new NotificationResponse.Listing(entries, result.getTotalElements(), page, pageSize);
    }

    /** Returns unread group count for the red badge and unread file totals for each outcome. */
    @Transactional(readOnly = true)
    public NotificationResponse.Summary summary(Long owner) {
        log.info("Start summarizing notifications.");
        var unread = notifications.findByRecipientIdAndReadAtIsNullAndVisibleTrue(owner);
        Map<NotificationType, Long> counts = new EnumMap<>(NotificationType.class);
        unread.forEach(notification -> counts.merge(notification.getType(), notification.getItemCount(), Long::sum));
        return new NotificationResponse.Summary(unread.size(), counts.getOrDefault(NotificationType.SUCCESS, 0L),
                counts.getOrDefault(NotificationType.REVIEW_REQUIRED, 0L), counts.getOrDefault(NotificationType.FAILURE, 0L));
    }

    /** Lists the files still represented by a visible notification belonging to the caller. */
    @Transactional(readOnly = true)
    public NotificationResponse.ItemListing listItems(Long owner, UUID notificationId, int page, int pageSize) {
        log.info("Start listing notification items.");
        owned(owner, notificationId);
        var result = items.findByNotificationIdAndActiveTrue(notificationId,
                pagination(page, pageSize).withSort(Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        var entries = result.map(item -> new NotificationResponse.Item(item.getId(), item.getDocumentId(),
                item.getFilename(), item.getErrorCode(), item.getErrorMessage())).getContent();
        return new NotificationResponse.ItemListing(entries, result.getTotalElements(), page, pageSize);
    }

    /** Clears one unread dot without removing history, serialized against incoming outcomes. */
    @Transactional
    public void markRead(Long owner, UUID notificationId) {
        log.info("Start marking a notification as read.");
        notifications.lockOwner(owner);
        NotificationEntity notification = owned(owner, notificationId);
        if (notification.getReadAt() == null) {
            notification.setReadAt(OffsetDateTime.now(ZoneOffset.UTC));
            notifications.save(notification);
            push.afterCommit(owner, notificationId);
        }
    }

    /** Clears all current unread dots atomically; events arriving after this operation remain unread. */
    @Transactional
    public void markAllRead(Long owner) {
        log.info("Start marking all notifications as read.");
        notifications.lockOwner(owner);
        var unread = notifications.findByRecipientIdAndReadAtIsNullAndVisibleTrue(owner);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        unread.forEach(notification -> notification.setReadAt(now));
        notifications.saveAll(unread);
        if (!unread.isEmpty()) {
            push.afterCommit(owner, null);
        }
    }

    /** Rejects absent, hidden or foreign notification IDs without revealing their ownership. */
    private NotificationEntity owned(Long owner, UUID id) {
        log.info("Start checking notification ownership.");
        return notifications.findByIdAndRecipientIdAndVisibleTrue(id, owner).orElseThrow(() -> {
            return new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found");
        });
    }

    /** Validates pagination using the existing document API's one-based page and size limits. */
    private PageRequest pagination(int page, int pageSize) {
        log.info("Start building pagination.");
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page >= 1 and page_size between 1 and 100 required");
        }
        return PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt", "id"));
    }

    /** Includes an optional file link while preserving legacy group counts. */
    private NotificationResponse response(NotificationEntity notification, NotificationItemEntity file) {
        log.debug("Mapping notification. id={} singleFile={}", notification.getId(), file != null);
        return new NotificationResponse(notification.getId(), notification.getType(), notification.getItemCount(),
                notification.getReadAt() != null, notification.getReadAt(), notification.getCreatedAt(), notification.getUpdatedAt(),
                file == null ? null : file.getFilename(), file == null ? null : file.getDocumentId());
    }
}
