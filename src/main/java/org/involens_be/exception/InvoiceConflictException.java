package org.involens_be.exception;

import lombok.extern.slf4j.Slf4j;
import lombok.Getter;
import org.involens_be.dto.response.InvoiceResponse;

@Slf4j
public class InvoiceConflictException extends RuntimeException {
    @Getter
    private InvoiceResponse duplicateInvoice;

    /** Carries the visible match so the reviewer can compare a newly detected duplicate before retrying. */
    public InvoiceConflictException(String message, InvoiceResponse duplicateInvoice) {
        super(message);
        this.duplicateInvoice = duplicateInvoice;
        log.info("Approval needs duplicate confirmation. matchId={}", duplicateInvoice.getId());
    }

    /** Reports a stale invoice edit so the reviewer can reload the latest saved values. */
    public InvoiceConflictException(String message) {
        super(message);
        log.info("Start initializing the invoice conflict exception.");
    }
}
