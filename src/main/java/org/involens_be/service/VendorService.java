package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.DocumentState;
import org.involens_be.common.CommonStatus;
import org.involens_be.dto.response.VendorListItemResponse;
import org.involens_be.entity.VendorEntity;
import org.involens_be.repository.VendorRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Resolves invoice suppliers by name, defers likely misspellings to review and supplies filter options scoped to the authenticated uploader. */
@Slf4j
@Service
public class VendorService {
    private final VendorRepository vendors;
    private final double similarNameThreshold;

    /**
     * Outcome of resolving an AI-extracted seller: either the linked supplier, or the name of an existing
     * supplier that is similar enough to require human confirmation before any supplier is linked.
     */
    public record VendorResolution(Long vendorId, String similarVendorName) { }

    /**
     * Wires supplier persistence and the minimum name similarity (0 to 1) at which an unmatched
     * AI-extracted seller is treated as a possible misspelling of an existing supplier.
     */
    public VendorService(VendorRepository vendors,
                         @Value("${app.vendor.similar-name-threshold}") double similarNameThreshold) {
        this.vendors = vendors;
        this.similarNameThreshold = similarNameThreshold;
    }

    /**
     * Reuses a supplier by a human-confirmed seller name or creates an active one without an address in the
     * invoice transaction. Holds a per-name transaction lock before the lookup so concurrent invoices reuse one
     * supplier; when legacy duplicates exist, the oldest supplier is reused instead of failing.
     */
    @Transactional
    public Long resolveVendorId(String sellerName, String taxCode) {
        log.info("Start resolving a vendor ID.");
        return resolve(sellerName, taxCode, false).vendorId();
    }

    /**
     * Resolves the supplier of an AI-extracted seller name that no human has confirmed yet. Reuses an exact
     * match; when none exists but an existing supplier has a similar name, links no supplier and reports that
     * name so the invoice can be sent to review instead of creating a likely duplicate; otherwise creates
     * an active supplier.
     */
    @Transactional
    public VendorResolution resolveExtractedVendor(String sellerName, String taxCode) {
        log.info("Start resolving a vendor for an extracted seller.");
        return resolve(sellerName, taxCode, true);
    }

    /**
     * Looks the seller up under the per-name lock and creates it when absent. With {@code checkSimilar},
     * an unmatched name close to an existing supplier is reported instead of being created.
     */
    private VendorResolution resolve(String sellerName, String taxCode, boolean checkSimilar) {
        if (sellerName == null || sellerName.isBlank()) {
            log.info("Seller name is absent; no vendor is linked.");
            return new VendorResolution(null, null);
        }
        String name = sellerName.trim();
        vendors.acquireNameLock(name);
        var matches = vendors.findByNormalizedName(name);
        if (!matches.isEmpty()) {
            Long vendorId = matches.getFirst().getId();
            log.info("Reusing vendor {} matched by name.", vendorId);
            return new VendorResolution(vendorId, null);
        }
        if (checkSimilar) {
            VendorEntity similar = findSimilarVendor(name);
            if (similar != null) {
                log.info("Seller name is similar to vendor {}; no vendor is linked until review.", similar.getId());
                return new VendorResolution(null, similar.getName());
            }
        }
        VendorEntity saved = vendors.save(VendorEntity.builder()
                .name(name)
                .taxCode(taxCode)
                .status(CommonStatus.ACTIVE.name())
                .build());
        log.info("Created vendor {}.", saved.getId());
        return new VendorResolution(saved.getId(), null);
    }

    /**
     * Finds the existing supplier whose name is closest to the seller name and at least as similar as the
     * configured threshold, preferring the oldest on ties; returns null when none is close enough.
     */
    private VendorEntity findSimilarVendor(String name) {
        log.info("Start searching for a vendor with a similar name.");
        String key = comparisonKey(name);
        VendorEntity closest = null;
        double closestSimilarity = 0;
        for (VendorEntity vendor : vendors.findAll(Sort.by("id"))) {
            double similarity = similarity(key, comparisonKey(vendor.getName()));
            if (similarity >= similarNameThreshold && similarity > closestSimilarity) {
                closest = vendor;
                closestSimilarity = similarity;
            }
        }
        return closest;
    }

    /** Reduces a name to the form compared for similarity: composed Unicode, lower case, single inner spaces. */
    private String comparisonKey(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).strip()
                .replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Scores two names from 0 (nothing in common) to 1 (identical) as one minus the share of characters
     * that must be inserted, deleted or replaced to turn one into the other.
     */
    private double similarity(String left, String right) {
        int longest = Math.max(left.length(), right.length());
        if (longest == 0) {
            return 1;
        }
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];
        for (int column = 0; column <= right.length(); column++) {
            previous[column] = column;
        }
        for (int row = 1; row <= left.length(); row++) {
            current[0] = row;
            for (int column = 1; column <= right.length(); column++) {
                int replace = previous[column - 1] + (left.charAt(row - 1) == right.charAt(column - 1) ? 0 : 1);
                current[column] = Math.min(replace, Math.min(previous[column], current[column - 1]) + 1);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return 1 - (double) previous[right.length()] / longest;
    }

    /** Finds active suppliers of the caller's eligible uploads, optionally matching their names. */
    @Transactional(readOnly = true)
    public List<VendorListItemResponse> listVendors(Long userId, String query) {
        log.info("Start listing vendors.");
        try {
            var result = vendors.findForUploader(userId, keywordPattern(query),
                    List.of(DocumentState.EXTRACT_SUCCESS, DocumentState.REVIEW_REQUIRED, DocumentState.EXTRACT_FAILED));
            return result;
        } catch (RuntimeException exception) {
            throw exception;
        }
    }

    /** Converts a supplier name search to a literal substring, treating blank text as no filter. */
    private String keywordPattern(String query) {
        log.info("Start building a vendor search pattern.");
        if (query == null || query.isBlank()) {
            return null;
        }
        return "%" + query.trim().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
