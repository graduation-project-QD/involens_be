package org.involens_be.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.entity.InvoiceEntity;
import org.involens_be.repository.InvoiceRepository;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

/** Shares the same invoice identity and locking rules across extraction and human approval. */
@Service
@RequiredArgsConstructor
@Slf4j
public class InvoiceFingerprintService {
    public static final String DUPLICATE_CODE = "POSSIBLE_DUPLICATE_INVOICE";
    public static final String DUPLICATE_MESSAGE = "Hóa đơn có khả năng trùng với hóa đơn đã được duyệt";
    private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private final InvoiceRepository invoices;

    /** Combines current invoice fields with the original receipt time, skipping incomplete identities. */
    String calculate(InvoiceEntity invoice, Map<String, Object> raw) {
        log.debug("Calculating invoice fingerprint. documentId={}", invoice.getDocumentId());
        if (invoice.getSellerName() == null || invoice.getTotalAmount() == null || invoice.getInvoiceDate() == null
                || raw == null || !(raw.get("data") instanceof Map<?, ?> data)
                || !(data.get("fields") instanceof Map<?, ?> fields)
                || !(fields.get("timestamp") instanceof Map<?, ?> timestamp)
                || !"found".equals(timestamp.get("status")) || !(timestamp.get("value") instanceof String value)) {
            log.debug("Skipping incomplete invoice identity. documentId={}", invoice.getDocumentId());
            return null;
        }
        String seller = Normalizer.normalize(invoice.getSellerName(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toUpperCase(Locale.ROOT).replace('Đ', 'D')
                .replaceAll("(?U)\\s+", " ").strip();
        if (seller.isEmpty()) {
            log.debug("Skipping blank normalized seller. documentId={}", invoice.getDocumentId());
            return null;
        }
        try {
            String time = LocalDateTime.parse(value).format(SECONDS);
            String identity = seller + "|" + invoice.getTotalAmount().setScale(2).toPlainString()
                    + "|" + invoice.getInvoiceDate() + "T" + time;
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            log.debug("Calculated invoice fingerprint. documentId={}", invoice.getDocumentId());
            return HexFormat.of().formatHex(digest);
        } catch (DateTimeParseException | ArithmeticException invalid) {
            log.warn("Skipping invalid invoice time or amount. documentId={}", invoice.getDocumentId());
            return null;
        } catch (NoSuchAlgorithmException unavailable) {
            log.error("SHA-256 unavailable for invoice fingerprinting", unavailable);
            throw new IllegalStateException(unavailable);
        }
    }

    /** Holds the uploader's transaction lock before reading committed approvals in a separate statement. */
    InvoiceEntity lockAndFindMatch(DocumentEntity document, String fingerprint) {
        log.debug("Checking successful invoices. documentId={}", document.getId());
        if (fingerprint == null) {
            log.debug("No fingerprint to compare. documentId={}", document.getId());
            return null;
        }
        Long owner = document.getUploadedById();
        invoices.lockFingerprint(owner, fingerprint);
        var match = invoices.findSuccessfulMatch(owner, document.getId(), fingerprint);
        log.info("Invoice comparison completed. documentId={} matched={}", document.getId(), match.isPresent());
        return match.orElse(null);
    }
}
