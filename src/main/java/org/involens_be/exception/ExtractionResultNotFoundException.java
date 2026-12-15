package org.involens_be.exception;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ExtractionResultNotFoundException extends RuntimeException {

    /** Creates the stable business error used when a document has no extraction result. */
    public ExtractionResultNotFoundException() {
        super("Extraction result not found");
        log.info("Start initializing the extraction result not found exception.");
    }
}
