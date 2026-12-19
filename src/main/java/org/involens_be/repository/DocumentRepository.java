package org.involens_be.repository;

import org.involens_be.entity.DocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Set;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<DocumentEntity, UUID>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<DocumentEntity> {

    /** Locks the submitted document while its AI result and related invoice are persisted atomically. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select d from DocumentEntity d where d.id = :documentId")
    java.util.Optional<DocumentEntity> findByIdForExtractionUpdate(
            @org.springframework.data.repository.query.Param("documentId") UUID documentId);

    /**
     * Inserts a staged upload in the batch transaction using the supplied ID and UTC timestamp.
     * Returns 1 on insertion or 0 if this owner already has an active upload with the same checksum.
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(value = """
            INSERT INTO documents (
                id, original_filename, mime_type, file_size, object_key, thumbnail_object_key,
                checksum_sha256, status, upload_status, current_state, uploaded_by,
                error_code, error_message, processing_started_at, uploaded_at
            ) VALUES (
                :id, :#{#document.originalFilename}, :#{#document.mimeType}, :#{#document.fileSize},
                :#{#document.objectKey}, :#{#document.thumbnailObjectKey}, :#{#document.checksumSha256},
                :#{#document.status.name()}, :#{#document.uploadStatus.name()}, :#{#document.currentState.name()},
                :#{#document.uploadedById}, :#{#document.errorCode}, :#{#document.errorMessage},
                :#{#document.processingStartedAt}, :uploadedAt
            )
            ON CONFLICT (uploaded_by, checksum_sha256)
            WHERE status = 'ACTIVE' AND upload_status = 'UPLOADED'
            DO NOTHING
            """, nativeQuery = true)
    int insertUploadedIfAbsent(
            @org.springframework.data.repository.query.Param("document") DocumentEntity document,
            @org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("uploadedAt") java.time.OffsetDateTime uploadedAt);

    /** Returns only matching content hashes for the uploader and requested document and upload statuses. */
    @org.springframework.data.jpa.repository.Query("""
            select d.checksumSha256 from DocumentEntity d
            where d.uploadedById = :uploadedById and d.checksumSha256 in :checksums
              and d.status = :status and d.uploadStatus = :uploadStatus
            """)
    Set<String> findExistingChecksums(
            @org.springframework.data.repository.query.Param("uploadedById") Long uploadedById,
            @org.springframework.data.repository.query.Param("checksums") Set<String> checksums,
            @org.springframework.data.repository.query.Param("status") org.involens_be.common.CommonStatus status,
            @org.springframework.data.repository.query.Param("uploadStatus") org.involens_be.common.UploadStatus uploadStatus);

    /**
     * Updates dispatch state, error details and the processing start time only while the document matches
     * the expected state. Participates in the dispatch transaction so state and uploader notification
     * commit together.
     *
     * @param processingStartedAt time the request was accepted for AI processing, or null when dispatch failed
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRED)
    @org.springframework.data.jpa.repository.Query("""
            update DocumentEntity d set d.currentState = :newState,
                d.errorCode = :errorCode, d.errorMessage = :errorMessage,
                d.processingStartedAt = :processingStartedAt
            where d.id = :documentId and d.currentState = :expectedState
            """)
    int updateDispatchStateIfMatching(
            @org.springframework.data.repository.query.Param("documentId") UUID documentId,
            @org.springframework.data.repository.query.Param("expectedState") org.involens_be.common.DocumentState expectedState,
            @org.springframework.data.repository.query.Param("newState") org.involens_be.common.DocumentState newState,
            @org.springframework.data.repository.query.Param("errorCode") String errorCode,
            @org.springframework.data.repository.query.Param("errorMessage") String errorMessage,
            @org.springframework.data.repository.query.Param("processingStartedAt") java.time.OffsetDateTime processingStartedAt);

    /** Lists documents in the given state whose processing started before the cutoff, for the timeout job. */
    @org.springframework.data.jpa.repository.Query("""
            select d.id from DocumentEntity d
            where d.currentState = :state and d.processingStartedAt < :cutoff
            """)
    java.util.List<UUID> findIdsByStateAndProcessingStartedBefore(
            @org.springframework.data.repository.query.Param("state") org.involens_be.common.DocumentState state,
            @org.springframework.data.repository.query.Param("cutoff") java.time.OffsetDateTime cutoff);

    /** Counts active documents by processing state within the authenticated user's visibility scope. */
    @org.springframework.data.jpa.repository.Query("""
            select d.currentState, count(d) from DocumentEntity d
            where d.status = :status and (:global = true or d.uploadedById = :ownerId)
            group by d.currentState
            """)
    java.util.List<Object[]> countByState(
            @org.springframework.data.repository.query.Param("status") org.involens_be.common.CommonStatus status,
            @org.springframework.data.repository.query.Param("global") boolean global,
            @org.springframework.data.repository.query.Param("ownerId") Long ownerId);

    /** Finds an active document without applying uploader ownership restrictions. */
    java.util.Optional<DocumentEntity> findByIdAndStatus(UUID id, org.involens_be.common.CommonStatus status);

    /** Finds an active document only when it belongs to the authenticated owner. */
    java.util.Optional<DocumentEntity> findByIdAndUploadedByIdAndStatus(
            UUID id, Long uploadedById, org.involens_be.common.CommonStatus status);

    /** Locks an active document visible to the caller until its extraction retry transaction completes. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("""
            select d from DocumentEntity d
            where d.id = :documentId
              and d.status = org.involens_be.common.CommonStatus.ACTIVE
              and (:manager = true or d.uploadedById = :userId)
            """)
    java.util.Optional<DocumentEntity> findVisibleDocumentForUpdate(
            @org.springframework.data.repository.query.Param("documentId") UUID documentId,
            @org.springframework.data.repository.query.Param("userId") Long userId,
            @org.springframework.data.repository.query.Param("manager") boolean manager);
}
