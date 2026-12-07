package org.involens_be.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.DocumentState;
import org.involens_be.dto.request.SpendingDashboardRequest;
import org.involens_be.dto.response.SpendingDashboardResponse;
import org.involens_be.dto.response.SpendingDashboardResponse.*;
import org.involens_be.repository.SpendingDashboardRepository;
import org.involens_be.repository.SpendingDashboardRepository.SpendingRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SpendingDashboardService {
    private final SpendingDashboardRepository repository;

    /** Computes the caller's annual and selected-period spending, previous-period comparison and pending count. */
    @Transactional(readOnly = true)
    public SpendingDashboardResponse report(SpendingDashboardRequest request, Long userId) {
        log.info("Starting personal spending dashboard. userId={}, year={}, month={}", userId, request.getYear(), request.getMonth());
        LocalDate yearStart = LocalDate.of(request.getYear(), 1, 1);
        LocalDate yearEnd = LocalDate.of(request.getYear(), 12, 31);
        LocalDate start = request.getMonth() == null ? yearStart : yearStart.withMonth(request.getMonth());
        LocalDate end = request.getMonth() == null ? yearEnd : start.withDayOfMonth(start.lengthOfMonth());
        LocalDate previousStart = request.getMonth() == null ? start.minusYears(1) : start.minusMonths(1);
        List<SpendingRow> rows;
        try {
            rows = repository.findSpendingRows(userId, previousStart.isBefore(yearStart) ? previousStart : yearStart, yearEnd);
        } catch (RuntimeException exception) {
            log.error("Failed to load personal spending dashboard. userId={}", userId, exception);
            throw exception;
        }
        List<SpendingRow> approved = rows.stream().filter(row -> row.state() == DocumentState.EXTRACT_SUCCESS
                && row.totalAmount() != null && row.invoiceDate() != null).toList();
        List<SpendingRow> selected = within(approved, start, end);
        Summary annual = summarize(within(approved, yearStart, yearEnd));
        Summary period = summarize(selected);
        BigDecimal previous = summarize(within(approved, previousStart, start.minusDays(1))).totalAmount();
        BigDecimal change = previous.signum() == 0 ? null : period.totalAmount().subtract(previous)
                .multiply(BigDecimal.valueOf(100)).divide(previous, 1, RoundingMode.HALF_UP);
        log.debug("Computed comparison. userId={}, previousPeriodHasZeroAmount={}", userId, previous.signum() == 0);
        List<MonthlySpending> months = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            LocalDate monthStart = yearStart.withMonth(month);
            Summary total = summarize(within(approved, monthStart, monthStart.withDayOfMonth(monthStart.lengthOfMonth())));
            months.add(new MonthlySpending(month, total.totalAmount(), total.invoiceCount()));
        }
        long pending = within(rows, start, end).stream().filter(row -> row.state() == DocumentState.REVIEW_REQUIRED).count();
        List<VendorSpending> vendors = rankVendors(selected);
        log.info("Personal spending dashboard completed. userId={}, invoices={}, pending={}", userId, period.invoiceCount(), pending);
        return new SpendingDashboardResponse(request.getYear(), request.getMonth(), annual, period, previous, change,
                months, vendors, pending);
    }

    /** Selects rows using inclusive invoice dates, excluding invoices without a date. */
    private List<SpendingRow> within(List<SpendingRow> rows, LocalDate from, LocalDate to) {
        log.trace("Selecting dashboard invoice dates. from={}, to={}", from, to);
        return rows.stream().filter(row -> row.invoiceDate() != null && !row.invoiceDate().isBefore(from)
                && !row.invoiceDate().isAfter(to)).toList();
    }

    /** Totals eligible invoices and rounds their average to two decimal places. */
    private Summary summarize(List<SpendingRow> rows) {
        log.trace("Summarizing dashboard invoices. count={}", rows.size());
        BigDecimal amount = rows.stream().map(SpendingRow::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Summary(amount, rows.size(), rows.isEmpty() ? BigDecimal.ZERO
                : amount.divide(BigDecimal.valueOf(rows.size()), 2, RoundingMode.HALF_UP));
    }

    /** Ranks five suppliers by amount, using ID for ties, and combines remaining or unidentified suppliers as Other. */
    private List<VendorSpending> rankVendors(List<SpendingRow> rows) {
        log.debug("Ranking dashboard suppliers. invoices={}", rows.size());
        Map<Long, BigDecimal> amounts = new HashMap<>();
        Map<Long, String> names = new HashMap<>();
        BigDecimal other = BigDecimal.ZERO;
        boolean hasOther = false;
        for (SpendingRow row : rows) {
            if (row.vendorId() == null) {
                other = other.add(row.totalAmount());
                hasOther = true;
            } else {
                amounts.merge(row.vendorId(), row.totalAmount(), BigDecimal::add);
                names.put(row.vendorId(), row.vendorName());
            }
        }
        List<VendorSpending> ranked = amounts.entrySet().stream()
                .map(entry -> new VendorSpending(entry.getKey(), names.get(entry.getKey()), entry.getValue(), false))
                .sorted(Comparator.comparing(VendorSpending::totalAmount).reversed().thenComparing(VendorSpending::vendorId)).toList();
        List<VendorSpending> result = new ArrayList<>(ranked.subList(0, Math.min(5, ranked.size())));
        for (int index = 5; index < ranked.size(); index++) {
            other = other.add(ranked.get(index).totalAmount());
            hasOther = true;
        }
        if (hasOther) {
            result.add(new VendorSpending(null, "Khác", other, true));
        }
        log.debug("Dashboard supplier ranking completed. groups={}", result.size());
        return result;
    }
}
