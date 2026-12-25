package org.involens_be.repository;

import org.involens_be.entity.InvoiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.involens_be.common.DocumentState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository extends JpaRepository<InvoiceEntity, UUID> {

    /** Finds the invoice populated from a specific AI extraction result. */
    Optional<InvoiceEntity> findByExtractionResultId(UUID extractionResultId);

    /** Serializes competing approvals for the same uploader and fingerprint until commit. */
    @Query(value = """
            select 1 from pg_advisory_xact_lock(
                hashtextextended(concat(cast(:owner as text), ':', cast(:fingerprint as text)), 2))
            """, nativeQuery = true)
    Integer lockFingerprint(@Param("owner") Long owner, @Param("fingerprint") String fingerprint);

    /** Returns the earliest active, successful match for this uploader, excluding the current document. */
    @Query(value = """
            select i.* from invoices i join documents d on d.id = i.document_id
            where d.uploaded_by = :owner and d.id <> :documentId
              and d.status = 'ACTIVE' and d.upload_status = 'UPLOADED'
              and d.current_state = 'EXTRACT_SUCCESS' and i.invoice_fingerprint = :fingerprint
            order by d.uploaded_at, d.id limit 1
            """, nativeQuery = true)
    Optional<InvoiceEntity> findSuccessfulMatch(@Param("owner") Long owner, @Param("documentId") UUID documentId,
            @Param("fingerprint") String fingerprint);

    /** Pages visible outcomes matching filename or uploader and selected supplier IDs, retaining unfiltered failures. */
    @Query(value = """
            select new org.involens_be.repository.InvoiceRepository$InvoiceListRow(
                i.id, d.id, d.originalFilename, i.sellerName, i.invoiceNumber, i.invoiceDate,
                i.totalAmount, i.currency, u.fullName, d.uploadedAt, d.currentState, d.errorCode, d.errorMessage, d.thumbnailObjectKey)
            from DocumentEntity d
            left join InvoiceEntity i on i.documentId = d.id
            left join UserEntity u on u.id = d.uploadedById
            where d.status = org.involens_be.common.CommonStatus.ACTIVE
              and d.currentState in :states
              and (:manager = true or d.uploadedById = :userId)
              and (:keywordPattern is null
                    or lower(d.originalFilename) like :keywordPattern escape '!'
                    or lower(u.fullName) like :keywordPattern escape '!')
              and (:filterVendors = false or i.vendorId in :vendorIds)
              and (cast(:dateFrom as date) is null or i.invoiceDate >= :dateFrom)
              and (cast(:dateTo as date) is null or i.invoiceDate <= :dateTo)
            order by d.uploadedAt desc, d.id desc
            """, countQuery = """
            select count(d.id) from DocumentEntity d
            left join InvoiceEntity i on i.documentId = d.id
            left join UserEntity u on u.id = d.uploadedById
            where d.status = org.involens_be.common.CommonStatus.ACTIVE
              and d.currentState in :states
              and (:manager = true or d.uploadedById = :userId)
              and (:keywordPattern is null
                    or lower(d.originalFilename) like :keywordPattern escape '!'
                    or lower(u.fullName) like :keywordPattern escape '!')
              and (:filterVendors = false or i.vendorId in :vendorIds)
              and (cast(:dateFrom as date) is null or i.invoiceDate >= :dateFrom)
              and (cast(:dateTo as date) is null or i.invoiceDate <= :dateTo)
            """)
    Page<InvoiceListRow> findVisibleInvoices(@Param("states") List<DocumentState> states,
            @Param("manager") boolean manager, @Param("userId") Long userId,
            @Param("keywordPattern") String keywordPattern,
            @Param("filterVendors") boolean filterVendors, @Param("vendorIds") List<Long> vendorIds,
            @Param("dateFrom") LocalDate dateFrom,
            @Param("dateTo") LocalDate dateTo, Pageable pageable);

    /** Carries nullable invoice data alongside the document's authoritative processing state. */
    record InvoiceListRow(UUID id, UUID documentId, String originalFilename, String sellerName,
            String invoiceNumber, LocalDate invoiceDate, BigDecimal totalAmount, String currency,
            String uploadedByName, OffsetDateTime uploadedAt, DocumentState currentState,
            String errorCode, String errorMessage, String thumbnailObjectKey) { }
}
