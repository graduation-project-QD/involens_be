package org.involens_be.exception;

import lombok.extern.slf4j.Slf4j;

import lombok.Getter;

/** Reports recovery rejections while allowing a failed OTP attempt to remain committed. */
@Getter
@Slf4j
public class PasswordRecoveryException extends RuntimeException {
    public enum Reason { INVALID_EMAIL, INVALID_OTP, RESEND_TOO_SOON }

    private final Reason reason;

    /** Associates an approved recovery rejection with a safe client-facing explanation. */
    public PasswordRecoveryException(Reason reason, String message) {
        super(message);
        log.info("Start initializing the password recovery exception.");
        this.reason = reason;
    }
}
