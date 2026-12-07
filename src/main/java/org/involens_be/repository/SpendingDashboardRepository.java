package org.involens_be.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.involens_be.common.DocumentState;
import org.involens_be.entity.InvoiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpendingDashboardRepository extends JpaRepository<InvoiceEntity, UUID> {
    /** Loads dated active invoices belonging exclusively to the caller, including pending invoices without amounts. */
    @Query("""
            select new org.involens_be.repository.SpendingDashboardRepository$SpendingRow(
                i.invoiceDate, i.totalAmount, i.vendorId, v.name, d.currentState)
            from InvoiceEntity i
            join DocumentEntity d on d.id = i.documentId
            left join VendorEntity v on v.id = i.vendorId
            where d.status = org.involens_be.common.CommonStatus.ACTIVE
              and d.uploadedById = :userId
              and d.currentState in (org.involens_be.common.DocumentState.EXTRACT_SUCCESS,
                                     org.involens_be.common.DocumentState.REVIEW_REQUIRED)
              and i.invoiceDate >= :dateFrom and i.invoiceDate <= :dateTo
            """)
    List<SpendingRow> findSpendingRows(@Param("userId") Long userId,
            @Param("dateFrom") LocalDate dateFrom, @Param("dateTo") LocalDate dateTo);

    record SpendingRow(LocalDate invoiceDate, BigDecimal totalAmount, Long vendorId,
                       String vendorName, DocumentState state) { }
}
