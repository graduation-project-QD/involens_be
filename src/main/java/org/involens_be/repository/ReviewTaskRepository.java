package org.involens_be.repository;

import org.involens_be.common.ReviewStatus;
import org.involens_be.entity.ReviewTaskEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.List;

public interface ReviewTaskRepository extends JpaRepository<ReviewTaskEntity, UUID> {

    /** Finds every review task associated with the extraction result being confirmed. */
    List<ReviewTaskEntity> findAllByExtractionResultId(UUID extractionResultId);

    /** Closes only pending reviews for a deactivated document without modifying extraction history. */
    @Modifying
    @Query("""
            update ReviewTaskEntity rt set rt.status = org.involens_be.common.ReviewStatus.CANCELLED
            where rt.status = org.involens_be.common.ReviewStatus.PENDING and rt.extractionResultId in
                (select er.id from ExtractionResultEntity er where er.documentId = :documentId)
            """)
    int cancelPendingForDocument(@Param("documentId") UUID documentId);

    /** Pages visible tasks with the same current duplicate check as InvoiceRepository.findSuccessfulMatch. */
    @Query(value = """
            select new org.involens_be.repository.ReviewTaskRepository$ReviewTaskRow(
                rt.id, d.id, d.originalFilename, i.sellerName, rt.createdAt, rt.reason, rt.status, rt.priority,
                d.thumbnailObjectKey,
                exists (
                    select 1 from InvoiceEntity otherInvoice
                    join DocumentEntity otherDoc on otherDoc.id = otherInvoice.documentId
                    where otherInvoice.invoiceFingerprint = i.invoiceFingerprint
                      and otherDoc.uploadedById = d.uploadedById and otherDoc.id <> d.id
                      and otherDoc.status = org.involens_be.common.CommonStatus.ACTIVE
                      and otherDoc.uploadStatus = org.involens_be.common.UploadStatus.UPLOADED
                      and otherDoc.currentState = org.involens_be.common.DocumentState.EXTRACT_SUCCESS
                ))
            from ReviewTaskEntity rt
            join ExtractionResultEntity er on er.id = rt.extractionResultId
            join DocumentEntity d on d.id = er.documentId
            left join UserEntity u on u.id = d.uploadedById
            left join InvoiceEntity i on i.extractionResultId = er.id
            where d.status = org.involens_be.common.CommonStatus.ACTIVE
              and d.currentState = org.involens_be.common.DocumentState.REVIEW_REQUIRED
              and (:status is null or rt.status = :status)
              and (:manager = true or d.uploadedById = :userId)
              and (:filterVendors = false or i.vendorId in :vendorIds)
              and (:keywordPattern is null
                    or lower(d.originalFilename) like :keywordPattern escape '!'
                    or lower(u.fullName) like :keywordPattern escape '!')
              and (cast(:uploadedFrom as timestamp) is null or d.uploadedAt >= :uploadedFrom)
              and (cast(:uploadedUntil as timestamp) is null or d.uploadedAt < :uploadedUntil)
            """,
            countQuery = """
            select count(rt.id)
            from ReviewTaskEntity rt
            join ExtractionResultEntity er on er.id = rt.extractionResultId
            join DocumentEntity d on d.id = er.documentId
            left join UserEntity u on u.id = d.uploadedById
            left join InvoiceEntity i on i.extractionResultId = er.id
            where d.status = org.involens_be.common.CommonStatus.ACTIVE
              and d.currentState = org.involens_be.common.DocumentState.REVIEW_REQUIRED
              and (:status is null or rt.status = :status)
              and (:manager = true or d.uploadedById = :userId)
              and (:filterVendors = false or i.vendorId in :vendorIds)
              and (:keywordPattern is null
                    or lower(d.originalFilename) like :keywordPattern escape '!'
                    or lower(u.fullName) like :keywordPattern escape '!')
              and (cast(:uploadedFrom as timestamp) is null or d.uploadedAt >= :uploadedFrom)
              and (cast(:uploadedUntil as timestamp) is null or d.uploadedAt < :uploadedUntil)
            """)
    Page<ReviewTaskRow> findVisibleTasks(
            @Param("status") ReviewStatus status,
            @Param("manager") boolean manager,
            @Param("userId") Long userId,
            @Param("keywordPattern") String keywordPattern,
            @Param("filterVendors") boolean filterVendors,
            @Param("vendorIds") List<Long> vendorIds,
            @Param("uploadedFrom") OffsetDateTime uploadedFrom,
            @Param("uploadedUntil") OffsetDateTime uploadedUntil,
            Pageable pageable);

    /** Carries review-task list columns selected across task, extraction, document, and invoice tables. */
    record ReviewTaskRow(
            UUID id,
            UUID documentId,
            String documentFilename,
            String vendorName,
            LocalDateTime createdAt,
            String reason,
            ReviewStatus status,
            Integer priority, String thumbnailObjectKey, boolean duplicate) {
    }
}
