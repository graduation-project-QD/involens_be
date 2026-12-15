package org.involens_be.dto.request;

import lombok.extern.slf4j.Slf4j;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.involens_be.common.DocumentState;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import java.util.List;

/** Filters extracted invoice outcomes using the document processing state. */
@Getter
@Setter
@Slf4j
public class InvoiceListRequest {
    @io.swagger.v3.oas.annotations.Parameter(hidden = true)
    private String q;
    @io.swagger.v3.oas.annotations.Parameter(hidden = true)
    private List<Long> vendor_ids;

    /** Carries text and supplier selections in the JSON body of the invoice list request. */
    public record Filters(String q, List<Long> vendor_ids) { }
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date_from;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date_to;
    private DocumentState current_state;
    @Min(1)
    private int page = 1;
    @Min(1)
    @Max(100)
    private int page_size = 8;

    /** Allows open-ended invoice date filters and rejects reversed inclusive date ranges. */
    @AssertTrue(message = "date_from must not be after date_to")
    public boolean isValidDateRange() {
        log.info("Start validating the invoice date range.");
        boolean valid = date_from == null || date_to == null || !date_from.isAfter(date_to);
        return valid;
    }

    /** Allows only completed extraction outcomes, or all three when no state is supplied. */
    @AssertTrue(message = "current_state must be EXTRACT_SUCCESS, REVIEW_REQUIRED or EXTRACT_FAILED")
    public boolean isSupportedState() {
        log.info("Start validating the invoice state.");
        boolean supported = current_state == null || current_state == DocumentState.EXTRACT_SUCCESS
                || current_state == DocumentState.REVIEW_REQUIRED || current_state == DocumentState.EXTRACT_FAILED;
        return supported;
    }
}
