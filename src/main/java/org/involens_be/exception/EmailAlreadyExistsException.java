package org.involens_be.exception;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class EmailAlreadyExistsException extends RuntimeException {

    /** Creates the business error returned when an account email is already registered. */
    public EmailAlreadyExistsException() {
        super("Email is already registered");
        log.info("Start initializing the email already exists exception.");
    }
}
