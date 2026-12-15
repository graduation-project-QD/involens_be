package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;

import lombok.RequiredArgsConstructor;
import org.involens_be.common.CommonStatus;
import org.involens_be.dto.request.RecoverPasswordRequest;
import org.involens_be.entity.PasswordRecoveryOtpEntity;
import org.involens_be.entity.UserEntity;
import org.involens_be.exception.PasswordRecoveryException;
import org.involens_be.repository.PasswordRecoveryOtpRepository;
import org.involens_be.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;

import static org.involens_be.exception.PasswordRecoveryException.Reason.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordRecoveryService {
    private static final int OTP_LIFETIME_SECONDS = 300;
    private static final int RESEND_DELAY_SECONDS = 60;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private final SecureRandom random = new SecureRandom();
    private final UserRepository userRepository;
    private final PasswordRecoveryOtpRepository otpRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AuthService authService;

    /** Sends a fresh challenge for an active account, preserving the previous challenge when SMTP fails. */
    @Transactional
    public void requestOtp(String email) {
        log.info("Start requesting a recovery code.");
        UserEntity user = lockActiveAccount(email);
        PasswordRecoveryOtpEntity challenge = otpRepository.findById(user.getId()).orElse(null);
        Instant now = Instant.now();
        if (challenge != null && now.isBefore(challenge.getSentAt().plusSeconds(RESEND_DELAY_SECONDS))) {
            throw new PasswordRecoveryException(RESEND_TOO_SOON, "Please wait 60 seconds before requesting another OTP");
        }
        String otp = generateOtp(challenge);
        String hash = passwordEncoder.encode(otp);
        boolean sent = emailService.sendOtp(user.getEmail(), "Involens - Password recovery OTP",
                "Nhập mã bên dưới vào trang xác thực để đặt lại mật khẩu của bạn.", otp);
        if (!sent) {
            return;
        }
        if (challenge == null) {
            challenge = new PasswordRecoveryOtpEntity();
            challenge.setUserId(user.getId());
        }
        Instant sentAt = Instant.now();
        challenge.setOtpHash(hash);
        challenge.setSentAt(sentAt);
        challenge.setExpiresAt(sentAt.plusSeconds(OTP_LIFETIME_SECONDS));
        challenge.setFailedAttempts(0);
        challenge.setConsumed(false);
        challenge.setTokenVersion(user.getTokenVersion());
        otpRepository.saveAndFlush(challenge);
    }

    /** Consumes a valid OTP and replaces the password atomically; incorrect attempts must survive rejection. */
    @Transactional(noRollbackFor = PasswordRecoveryException.class)
    public void recoverPassword(RecoverPasswordRequest request) {
        log.info("Start recovering a password.");
        UserEntity user = lockActiveAccount(request.getEmail());
        PasswordRecoveryOtpEntity challenge = otpRepository.findById(user.getId())
                .orElseThrow(this::invalidOtp);
        if (challenge.isConsumed() || challenge.getFailedAttempts() >= MAX_FAILED_ATTEMPTS
                || !Instant.now().isBefore(challenge.getExpiresAt())
                || challenge.getTokenVersion() != user.getTokenVersion()) {
            throw invalidOtp();
        }
        if (!passwordEncoder.matches(request.getOtp(), challenge.getOtpHash())) {
            challenge.setFailedAttempts(challenge.getFailedAttempts() + 1);
            otpRepository.saveAndFlush(challenge);
            throw invalidOtp();
        }
        authService.replacePassword(user, request.getNewPassword());
        challenge.setConsumed(true);
        otpRepository.saveAndFlush(challenge);
    }

    /** Locks the account shared by OTP issuance and consumption and rejects unavailable email addresses. */
    private UserEntity lockActiveAccount(String email) {
        log.info("Start locking the active account.");
        return userRepository.findByEmailForUpdate(email.trim())
                .filter(user -> user.getStatus() == CommonStatus.ACTIVE)
                .orElseThrow(() -> new PasswordRecoveryException(INVALID_EMAIL, "email không đúng"));
    }

    /** Generates six unpredictable digits different from the previous challenge so resend invalidates its code. */
    private String generateOtp(PasswordRecoveryOtpEntity previous) {
        log.info("Start generating a recovery code.");
        String otp;
        do {
            otp = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        } while (previous != null && passwordEncoder.matches(otp, previous.getOtpHash()));
        return otp;
    }

    /** Uses one safe explanation for missing, incorrect, expired, exhausted or already consumed OTPs. */
    private PasswordRecoveryException invalidOtp() {
        log.info("Start building a recovery code error.");
        return new PasswordRecoveryException(INVALID_OTP, "OTP is invalid or expired");
    }
}
