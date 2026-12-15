package org.involens_be.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.UserRole;
import org.involens_be.dto.request.ExportPreviewRequest;
import org.involens_be.dto.response.ExportPreviewResponse;
import org.involens_be.exception.InvalidExportPreviewFilterException;
import org.involens_be.repository.ExportJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.involens_be.common.DocumentState;
import org.involens_be.exception.InvoiceExportException;
import org.involens_be.exception.NoInvoicesToExportException;
import java.io.IOException;

@Slf4j(topic = "EXPORT-JOB-SERVICE")
@Service
@RequiredArgsConstructor
public class ExportJobService {

    private final ExportJobRepository exportJobRepository;
    private final InvoiceExcelWriter invoiceExcelWriter;
    private final InvoiceCsvWriter invoiceCsvWriter;

    /** Downloads CSV invoice summaries using the same selection and visibility rules as Excel. */
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public byte[] exportCsv(ExportPreviewRequest request, Long userId, UserRole role) {
        log.info("Start exporting invoices to CSV.");
        LocalDate dateFrom = parseDate(request.getDateFrom(), "dateFrom");
        LocalDate dateTo = parseDate(request.getDateTo(), "dateTo");
        validateDateRange(dateFrom, dateTo);
        boolean filterVendors = request.getVendorIds() != null && !request.getVendorIds().isEmpty();
        java.util.List<Long> vendorIds = filterVendors ? request.getVendorIds() : java.util.Collections.singletonList(null);
        boolean manager = role == UserRole.MANAGER;
        boolean approvedOnly = request.getStatus() == ExportPreviewRequest.Status.APPROVED;
        boolean pendingOnly = request.getStatus() == ExportPreviewRequest.Status.PENDING_REVIEW;
        try {
            byte[] result = invoiceCsvWriter.write(batch -> {
                return exportJobRepository.findExportBatch(dateFrom, dateTo, approvedOnly, pendingOnly,
                        manager, filterVendors, vendorIds, userId, PageRequest.of(batch, 1000));
            });
            return result;
        } catch (NoInvoicesToExportException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new InvoiceExportException("CSV", exception);
        }
    }

    /** Downloads all visible invoices matching the preview selection as an accounting workbook. */
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public byte[] exportExcel(ExportPreviewRequest request, Long userId, UserRole role) {
        log.info("Start exporting invoices to Excel.");
        LocalDate dateFrom = parseDate(request.getDateFrom(), "dateFrom");
        LocalDate dateTo = parseDate(request.getDateTo(), "dateTo");
        validateDateRange(dateFrom, dateTo);
        boolean filterVendors = request.getVendorIds() != null && !request.getVendorIds().isEmpty();
        java.util.List<Long> vendorIds = filterVendors ? request.getVendorIds() : java.util.Collections.singletonList(null);
        boolean manager = role == UserRole.MANAGER;
        boolean approvedOnly = request.getStatus() == ExportPreviewRequest.Status.APPROVED;
        boolean pendingOnly = request.getStatus() == ExportPreviewRequest.Status.PENDING_REVIEW;
        try {
            byte[] result = invoiceExcelWriter.write(batch -> {
                return exportJobRepository.findExportBatch(dateFrom, dateTo, approvedOnly, pendingOnly,
                        manager, filterVendors, vendorIds, userId, PageRequest.of(batch, 1000));
            });
            return result;
        } catch (NoInvoicesToExportException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new InvoiceExportException(exception);
        }
    }

    /** Returns invoice counts and all Excel-selected rows within the caller's visibility scope. */
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ExportPreviewResponse preview(ExportPreviewRequest request, Long userId, UserRole role) {
        log.info("Start previewing an export.");
        LocalDate dateFrom = parseDate(request.getDateFrom(), "dateFrom");
        LocalDate dateTo = parseDate(request.getDateTo(), "dateTo");
        validateDateRange(dateFrom, dateTo);
        boolean filterVendors = request.getVendorIds() != null && !request.getVendorIds().isEmpty();
        java.util.List<Long> vendorIds = filterVendors ? request.getVendorIds() : java.util.Collections.singletonList(null);
        boolean manager = role == UserRole.MANAGER;
        boolean approvedOnly = request.getStatus() == ExportPreviewRequest.Status.APPROVED;
        boolean pendingOnly = request.getStatus() == ExportPreviewRequest.Status.PENDING_REVIEW;
        var counts = exportJobRepository.countPreview(dateFrom, dateTo,
                approvedOnly, pendingOnly, manager, filterVendors, vendorIds, userId);
        var items = exportJobRepository.findExportBatch(dateFrom, dateTo,
                        approvedOnly, pendingOnly, manager, filterVendors, vendorIds, userId, Pageable.unpaged())
                .stream().map(this::toPreviewItem).toList();
        boolean includeApproved = request.getStatus() != ExportPreviewRequest.Status.PENDING_REVIEW;
        boolean includePending = request.getStatus() != ExportPreviewRequest.Status.APPROVED;
        var response = ExportPreviewResponse.builder()
                .totalInvoices(counts.totalInvoices())
                .approved(includeApproved ? counts.approved() : null)
                .pendingReview(includePending ? counts.pendingReview() : null)
                .items(items)
                .build();
        return response;
    }

    /** Maps an Excel-selected invoice to the fields displayed in the scrollable preview. */
    private ExportPreviewResponse.Item toPreviewItem(ExportJobRepository.InvoiceExportRow invoice) {
        log.info("Start mapping a preview item.");
        return ExportPreviewResponse.Item.builder()
                .invoiceNumber(invoice.invoiceNumber())
                .sellerName(invoice.sellerName())
                .invoiceDate(invoice.invoiceDate())
                .totalAmount(invoice.totalAmount())
                .status(invoice.state() == DocumentState.EXTRACT_SUCCESS
                        ? ExportPreviewRequest.Status.APPROVED : ExportPreviewRequest.Status.PENDING_REVIEW)
                .build();
    }

    /** Ensures the inclusive invoice-date range is chronologically valid when both bounds are supplied. */
    private void validateDateRange(LocalDate dateFrom, LocalDate dateTo) {
        log.info("Start validating the export date range.");
        if (dateFrom != null && dateTo != null && dateFrom.isAfter(dateTo)) {
            throw new InvalidExportPreviewFilterException("dateFrom must be on or before dateTo");
        }
    }

    /** Converts an optional ISO invoice-date filter, treating a literal null as an omitted query value. */
    private LocalDate parseDate(String value, String parameterName) {
        log.info("Start parsing an export date.");
        if (value == null || value.isBlank() || "null".equalsIgnoreCase(value)) {
            return null;
        }
        try {
            LocalDate parsedDate = LocalDate.parse(value);
            return parsedDate;
        } catch (DateTimeParseException exception) {
            throw new InvalidExportPreviewFilterException(parameterName + " must use YYYY-MM-DD format");
        }
    }
}
