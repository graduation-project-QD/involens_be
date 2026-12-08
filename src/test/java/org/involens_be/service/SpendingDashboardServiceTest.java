package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.DocumentState;
import org.involens_be.dto.request.SpendingDashboardRequest;
import org.involens_be.repository.SpendingDashboardRepository;
import org.involens_be.repository.SpendingDashboardRepository.SpendingRow;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@Slf4j
class SpendingDashboardServiceTest {
    private final SpendingDashboardRepository repository = mock(SpendingDashboardRepository.class);
    private final SpendingDashboardService service = new SpendingDashboardService(repository);

    /** Verifies year-boundary comparison, missing values, calendar buckets and period-specific pending counts. */
    @Test
    void calculatesJanuaryAndPendingWithinSelection() {
        log.info("Testing January spending and pending filters");
        when(repository.findSpendingRows(anyLong(), any(), any())).thenReturn(Arrays.asList(
                row("2025-12-31", "100", 1L, DocumentState.EXTRACT_SUCCESS),
                row("2026-01-01", "60", 1L, DocumentState.EXTRACT_SUCCESS),
                row("2026-01-31", "30", null, DocumentState.EXTRACT_SUCCESS),
                row("2026-02-01", "200", 1L, DocumentState.EXTRACT_SUCCESS),
                row("2026-01-15", null, 1L, DocumentState.EXTRACT_SUCCESS),
                row(null, "80", 1L, DocumentState.EXTRACT_SUCCESS),
                row("2026-01-15", null, 1L, DocumentState.REVIEW_REQUIRED),
                row("2026-02-01", "50", 1L, DocumentState.REVIEW_REQUIRED)));
        var result = service.report(request(1), 12L);
        assertEquals(new BigDecimal("290"), result.annual().totalAmount());
        assertEquals(3, result.annual().invoiceCount());
        assertEquals(new BigDecimal("90"), result.selectedPeriod().totalAmount());
        assertEquals(new BigDecimal("45.00"), result.selectedPeriod().averageInvoiceAmount());
        assertEquals(new BigDecimal("-10"), result.changeAmount());
        assertEquals(1, result.pendingInvoiceCount());
        assertEquals(12, result.monthlySpending().size());
        assertEquals(BigDecimal.ZERO, result.monthlySpending().get(2).totalAmount());
        assertEquals(new BigDecimal("30"), result.topVendors().getLast().totalAmount());
        assertTrue(result.topVendors().getLast().other());
        verify(repository).findSpendingRows(12L, LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 31));
    }

    /** Verifies annual comparison and conservation of amounts across top five and Other. */
    @Test
    void calculatesAnnualTopFiveAndOther() {
        log.info("Testing annual supplier ranking");
        List<SpendingRow> rows = new ArrayList<>();
        for (long id = 1; id <= 6; id++) rows.add(row("2026-07-01", "10", id, DocumentState.EXTRACT_SUCCESS));
        rows.add(row("2026-07-02", "5", null, DocumentState.EXTRACT_SUCCESS));
        rows.add(row("2025-01-01", "50", 1L, DocumentState.EXTRACT_SUCCESS));
        when(repository.findSpendingRows(anyLong(), any(), any())).thenReturn(rows);
        var result = service.report(request(null), 12L);
        assertEquals(new BigDecimal("15"), result.changeAmount());
        assertEquals(6, result.topVendors().size());
        assertEquals(1L, result.topVendors().getFirst().vendorId());
        assertEquals(new BigDecimal("15"), result.topVendors().getLast().totalAmount());
        assertEquals(result.selectedPeriod().totalAmount(), result.topVendors().stream()
                .map(v -> v.totalAmount()).reduce(BigDecimal.ZERO, BigDecimal::add));
        verify(repository).findSpendingRows(12L, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 31));
    }

    /** Keeps an empty dashboard complete and avoids dividing by a zero previous total. */
    @Test
    void returnsEmptyDashboard() {
        log.info("Testing empty spending dashboard");
        when(repository.findSpendingRows(anyLong(), any(), any())).thenReturn(List.of());
        var result = service.report(request(null), 12L);
        assertNull(result.changeAmount());
        assertEquals(0, result.annual().invoiceCount());
        assertEquals(BigDecimal.ZERO, result.selectedPeriod().averageInvoiceAmount());
        assertEquals(12, result.monthlySpending().size());
        assertTrue(result.topVendors().isEmpty());
    }

    /** Treats months without approved invoices as zero when calculating the monthly change. */
    @Test
    void comparesMonthsWithMissingData() {
        log.info("Testing monthly comparisons with missing data");
        when(repository.findSpendingRows(anyLong(), any(), any())).thenReturn(List.of(
                row("2026-10-01", "1012008", 1L, DocumentState.EXTRACT_SUCCESS)));
        assertEquals(new BigDecimal("1012008"), service.report(request(10), 12L).changeAmount());
        assertEquals(new BigDecimal("-1012008"), service.report(request(11), 12L).changeAmount());
        assertEquals(BigDecimal.ZERO, service.report(request(8), 12L).changeAmount());
    }

    /** Creates the selected year and optional month used by report scenarios. */
    private SpendingDashboardRequest request(Integer month) {
        log.trace("Creating dashboard test filters");
        var request = new SpendingDashboardRequest();
        request.setYear(2026);
        request.setMonth(month);
        return request;
    }

    /** Creates nullable extracted invoice values for aggregation edge cases. */
    private SpendingRow row(String date, String amount, Long vendor, DocumentState state) {
        log.trace("Creating dashboard test row");
        return new SpendingRow(date == null ? null : LocalDate.parse(date), amount == null ? null : new BigDecimal(amount),
                vendor, vendor == null ? null : "Vendor " + vendor, state);
    }
}
