package org.involens_be.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Stores only the latest recovery challenge for an account, never its plaintext OTP. */
@Entity
@Table(name = "password_recovery_otps")
@Getter
@Setter
@NoArgsConstructor
public class PasswordRecoveryOtpEntity {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "otp_hash", nullable = false)
    private String otpHash;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "token_version", nullable = false)
    private long tokenVersion;

    @Column(nullable = false)
    private boolean consumed;
}
