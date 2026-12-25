package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;
import org.involens_be.entity.InvoiceEntity;
import org.involens_be.repository.InvoiceRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@Slf4j
class InvoiceFingerprintServiceTest {
    private final InvoiceFingerprintService service = new InvoiceFingerprintService(mock(InvoiceRepository.class));

    /** Checks the PostgreSQL backfill sample, ignoring OCR address changes and using the corrected date. */
    @Test
    void matchesBackfillAndIgnoresAddress() {
        log.info("Checking normalized fingerprint against SQL example");
        var invoice = InvoiceEntity.builder().sellerName("  ĐẶNG   Nguyễn  ").totalAmount(new BigDecimal("30000"))
                .invoiceDate(LocalDate.of(2026, 12, 25)).build();
        Map<String, Object> raw = Map.of("data", Map.of("fields", Map.of("timestamp",
                Map.of("status", "found", "value", "2026-02-01T09:30:00.100"))));
        String hash = service.calculate(invoice, raw);
        assertEquals("0915e02f03cac8255368dde7bfd99906c3e34e77f7b7b719fbf7b0aebbb72fdf", hash);
        invoice.setSellerName("dang nguyen");
        invoice.setSellerAddress("Different address");
        invoice.setTotalAmount(new BigDecimal("30000.00"));
        assertEquals(hash, service.calculate(invoice, raw));
        invoice.setInvoiceDate(invoice.getInvoiceDate().plusDays(1));
        assertNotEquals(hash, service.calculate(invoice, raw));
        assertNull(service.calculate(invoice, Map.of()));
        invoice.setSellerName("  ");
        assertNull(service.calculate(invoice, raw));
        log.info("Verified normalization, corrected date and missing inputs");
    }
}
