package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.DocumentState;
import org.involens_be.entity.VendorEntity;
import org.involens_be.repository.VendorRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Checks literal search handling and the uploader constraints passed to persistence. */
@Slf4j
class VendorServiceTest {
    /** Creates an active supplier with the trimmed seller name and supplied tax code for invoice linking. */
    @Test
    void createsSupplierForNewSeller() {
        log.info("Testing supplier creation for a new seller");
        var repository = mock(VendorRepository.class);
        when(repository.findByNormalizedName("ABC")).thenReturn(List.of());
        when(repository.save(any(VendorEntity.class))).thenAnswer(invocation -> {
            VendorEntity vendor = invocation.getArgument(0);
            vendor.setId(7L);
            return vendor;
        });
        assertEquals(7L, new VendorService(repository, 0.85).resolveVendorId("  ABC  ", "TAX-1"));
        verify(repository).save(argThat(vendor -> "ABC".equals(vendor.getName())
                && "ACTIVE".equals(vendor.getStatus()) && "TAX-1".equals(vendor.getTaxCode())));
    }

    /** Reuses the name match without overwriting supplier details from another invoice. */
    @Test
    void reusesSupplierWithoutUpdatingDetails() {
        log.info("Testing supplier reuse by seller name");
        var repository = mock(VendorRepository.class);
        var vendor = VendorEntity.builder().id(7L).name("ABC").taxCode("OLD-TAX").status("ACTIVE").build();
        when(repository.findByNormalizedName("abc")).thenReturn(List.of(vendor));
        assertEquals(7L, new VendorService(repository, 0.85).resolveVendorId(" abc ", "NEW-TAX"));
        assertEquals("OLD-TAX", vendor.getTaxCode());
        verify(repository, never()).save(any());
    }

    /** Locks the normalized seller name before looking it up so concurrent invoices cannot both create it. */
    @Test
    void locksSellerNameBeforeLookup() {
        log.info("Testing supplier name lock ordering");
        var repository = mock(VendorRepository.class);
        when(repository.findByNormalizedName("ABC")).thenReturn(List.of());
        when(repository.save(any(VendorEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        new VendorService(repository, 0.85).resolveVendorId("  ABC ", null);
        var order = inOrder(repository);
        order.verify(repository).acquireNameLock("ABC");
        order.verify(repository).findByNormalizedName("ABC");
        order.verify(repository).save(any(VendorEntity.class));
    }

    /** Reuses the oldest supplier when legacy duplicates share a name instead of failing the invoice. */
    @Test
    void reusesOldestSupplierWhenDuplicatesExist() {
        log.info("Testing supplier resolution with legacy duplicates");
        var repository = mock(VendorRepository.class);
        var oldest = VendorEntity.builder().id(10L).name("Minh Phat").status("ACTIVE").build();
        var duplicate = VendorEntity.builder().id(11L).name("MINH PHAT ").status("ACTIVE").build();
        when(repository.findByNormalizedName("Minh Phat")).thenReturn(List.of(oldest, duplicate));
        assertEquals(10L, new VendorService(repository, 0.85).resolveVendorId("Minh Phat", null));
        verify(repository, never()).save(any());
    }

    /** Sends a likely misspelling of an existing supplier to review instead of creating a duplicate supplier. */
    @Test
    void reportsSimilarSupplierForExtractedSeller() {
        log.info("Testing similar supplier detection for an extracted seller");
        var repository = mock(VendorRepository.class);
        var existing = VendorEntity.builder().id(10L).name("Công ty TNHH Minh Phát").status("ACTIVE").build();
        when(repository.findByNormalizedName("Cong ty TNHH Minh Phat")).thenReturn(List.of());
        when(repository.findAll(any(Sort.class))).thenReturn(List.of(existing));
        var resolution = new VendorService(repository, 0.85).resolveExtractedVendor("Cong ty TNHH Minh Phat", null);
        assertNull(resolution.vendorId());
        assertEquals("Công ty TNHH Minh Phát", resolution.similarVendorName());
        verify(repository, never()).save(any());
    }

    /** Reports the closest supplier when several existing names are similar enough. */
    @Test
    void reportsClosestSimilarSupplier() {
        log.info("Testing closest similar supplier selection");
        var repository = mock(VendorRepository.class);
        var farther = VendorEntity.builder().id(10L).name("Cong ty TNHH Minh Phuc").status("ACTIVE").build();
        var closer = VendorEntity.builder().id(11L).name("Cong ty TNHH Minh Phat").status("ACTIVE").build();
        when(repository.findAll(any(Sort.class))).thenReturn(List.of(farther, closer));
        var resolution = new VendorService(repository, 0.85).resolveExtractedVendor("Cong ty TNHH Minh Pha", null);
        assertNull(resolution.vendorId());
        assertEquals("Cong ty TNHH Minh Phat", resolution.similarVendorName());
    }

    /** Creates a supplier for an extracted seller whose name is not close to any existing supplier. */
    @Test
    void createsSupplierForDissimilarExtractedSeller() {
        log.info("Testing supplier creation for a dissimilar extracted seller");
        var repository = mock(VendorRepository.class);
        var existing = VendorEntity.builder().id(10L).name("Công ty TNHH Minh Phát").status("ACTIVE").build();
        when(repository.findAll(any(Sort.class))).thenReturn(List.of(existing));
        when(repository.save(any(VendorEntity.class))).thenAnswer(invocation -> {
            VendorEntity vendor = invocation.getArgument(0);
            vendor.setId(12L);
            return vendor;
        });
        var resolution = new VendorService(repository, 0.85).resolveExtractedVendor("Nhà sách Phương Nam", null);
        assertEquals(12L, resolution.vendorId());
        assertNull(resolution.similarVendorName());
    }

    /** Reuses an exact name match for an extracted seller without comparing against other suppliers. */
    @Test
    void reusesExactMatchForExtractedSeller() {
        log.info("Testing exact supplier reuse for an extracted seller");
        var repository = mock(VendorRepository.class);
        var vendor = VendorEntity.builder().id(7L).name("ABC").status("ACTIVE").build();
        when(repository.findByNormalizedName("abc")).thenReturn(List.of(vendor));
        var resolution = new VendorService(repository, 0.85).resolveExtractedVendor(" abc ", null);
        assertEquals(7L, resolution.vendorId());
        assertNull(resolution.similarVendorName());
        verify(repository, never()).findAll(any(Sort.class));
        verify(repository, never()).save(any());
    }

    /** Trusts a human-confirmed seller name: a new supplier is created even when a similar one exists. */
    @Test
    void createsSupplierForConfirmedSellerDespiteSimilarName() {
        log.info("Testing supplier creation for a confirmed seller with a similar existing name");
        var repository = mock(VendorRepository.class);
        when(repository.save(any(VendorEntity.class))).thenAnswer(invocation -> {
            VendorEntity vendor = invocation.getArgument(0);
            vendor.setId(12L);
            return vendor;
        });
        assertEquals(12L, new VendorService(repository, 0.85).resolveVendorId("Cong ty TNHH Minh Phat", null));
        verify(repository, never()).findAll(any(Sort.class));
    }

    /** Leaves an extracted invoice without a supplier, and without review, when the seller name is absent. */
    @Test
    void skipsSupplierForMissingExtractedSellerName() {
        log.info("Testing extracted supplier resolution without seller names");
        var repository = mock(VendorRepository.class);
        var resolution = new VendorService(repository, 0.85).resolveExtractedVendor("  ", null);
        assertNull(resolution.vendorId());
        assertNull(resolution.similarVendorName());
        verifyNoInteractions(repository);
    }

    /** Allows invoices with absent seller names to be saved without creating empty suppliers. */
    @Test
    void skipsSupplierForMissingSellerName() {
        log.info("Testing supplier resolution without seller names");
        var repository = mock(VendorRepository.class);
        var service = new VendorService(repository, 0.85);
        for (String name : new String[]{null, "", "   "}) {
            assertNull(service.resolveVendorId(name, null));
        }
        verifyNoInteractions(repository);
    }

    /** Propagates supplier write failures so the surrounding invoice transaction cannot commit partially. */
    @Test
    void propagatesSupplierCreationFailure() {
        log.info("Testing supplier creation failure propagation");
        var repository = mock(VendorRepository.class);
        var failure = new IllegalStateException("Database unavailable");
        when(repository.save(any())).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> new VendorService(repository, 0.85).resolveVendorId("ABC", null)));
    }

    /** Prevents wildcard input from broadening supplier searches and preserves uploader scope. */
    @Test
    void searchesLiteralNamesWithinEligibleUploads() {
        log.info("Testing scoped literal supplier search");
        var repository = mock(VendorRepository.class);
        var states = List.of(DocumentState.EXTRACT_SUCCESS, DocumentState.REVIEW_REQUIRED, DocumentState.EXTRACT_FAILED);
        when(repository.findForUploader(12L, "%abc!_50!%!!%", states)).thenReturn(List.of());
        assertTrue(new VendorService(repository, 0.85).listVendors(12L, "  ABC_50%!  ").isEmpty());
        verify(repository).findForUploader(12L, "%abc!_50!%!!%", states);
    }

    /** Allows dropdown loading without a keyword, including blank search text. */
    @Test
    void ignoresAbsentAndBlankSearch() {
        log.info("Testing unfiltered supplier dropdown loading");
        var repository = mock(VendorRepository.class);
        var service = new VendorService(repository, 0.85);
        for (String query : new String[]{null, "", "   "}) {
            assertTrue(service.listVendors(12L, query).isEmpty());
        }
        verify(repository, times(3)).findForUploader(eq(12L), isNull(), anyList());
    }

    /** Keeps database failures distinguishable from a successful empty supplier list. */
    @Test
    void propagatesPersistenceFailure() {
        log.info("Testing supplier persistence failure");
        var repository = mock(VendorRepository.class);
        var failure = new IllegalStateException("Database unavailable");
        when(repository.findForUploader(eq(12L), isNull(), anyList())).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> new VendorService(repository, 0.85).listVendors(12L, null)));
    }
}
