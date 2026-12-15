package org.involens_be.repository;

import org.involens_be.common.DocumentState;
import org.involens_be.dto.response.VendorListItemResponse;
import org.involens_be.entity.VendorEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface VendorRepository extends JpaRepository<VendorEntity, Long> {
    /**
     * Serializes supplier lookup and creation for one normalized seller name until the caller's
     * transaction completes, so concurrent invoices cannot create duplicate suppliers. The lock key
     * uses the same normalization as {@link #findByNormalizedName(String)}.
     */
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended("
            + "lower(btrim(regexp_replace(normalize(:name, NFC), '\\s+', ' ', 'g'))), 1))",
            nativeQuery = true)
    Integer acquireNameLock(@Param("name") String name);

    /**
     * Finds suppliers whose names differ only in case, Unicode composition form, surrounding spaces
     * or repeated inner whitespace, oldest first, so callers can tolerate legacy duplicates by
     * reusing the first match.
     */
    @Query(value = "select v.* from vendors v "
            + "where lower(btrim(regexp_replace(normalize(v.name, NFC), '\\s+', ' ', 'g'))) "
            + "= lower(btrim(regexp_replace(normalize(:name, NFC), '\\s+', ' ', 'g'))) "
            + "order by v.id asc",
            nativeQuery = true)
    List<VendorEntity> findByNormalizedName(@Param("name") String name);

    /** Lists each active supplier once when an eligible invoice belongs to the uploader. */
    @Query("""
            select new org.involens_be.dto.response.VendorListItemResponse(v.id, v.name)
            from VendorEntity v
            where v.status = 'ACTIVE'
              and (:keywordPattern is null or lower(v.name) like :keywordPattern escape '!')
              and exists (
                  select i.id from InvoiceEntity i
                  join DocumentEntity d on d.id = i.documentId
                  where i.vendorId = v.id
                    and d.uploadedById = :userId
                    and d.status = org.involens_be.common.CommonStatus.ACTIVE
                    and d.currentState in :states
              )
            order by v.name asc, v.id asc
            """)
    List<VendorListItemResponse> findForUploader(@Param("userId") Long userId,
            @Param("keywordPattern") String keywordPattern, @Param("states") List<DocumentState> states);
}
