package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;

import lombok.RequiredArgsConstructor;
import org.involens_be.exception.EmailAlreadyExistsException;
import org.involens_be.entity.RegistrationOtpEntity;
import org.involens_be.exception.PasswordRecoveryException;
import org.involens_be.repository.RegistrationOtpRepository;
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
public class RegistrationOtpService {
    private static final int OTP_LIFETIME_SECONDS = 300;
    private static final int RESEND_DELAY_SECONDS = 60;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private final SecureRandom random = new SecureRandom();
    private final UserRepository userRepository;
    private final RegistrationOtpRepository otpRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    /** Sends a fresh challenge for a new email, preserving the previous challenge when SMTP fails. */
    @Transactional
    public void requestOtp(String email) {
        log.info("Start requesting a registration code.");
        email = email.trim().toLowerCase(Locale.ROOT);
        otpRepository.lockEmail(email);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyExistsException();
        }
        RegistrationOtpEntity challenge = otpRepository.findById(email).orElse(null);
        Instant now = Instant.now();
        if (challenge != null && now.isBefore(challenge.getSentAt().plusSeconds(RESEND_DELAY_SECONDS))) {
            throw new PasswordRecoveryException(RESEND_TOO_SOON, "Please wait 60 seconds before requesting another OTP");
        }
        String otp = generateOtp(challenge);
        String hash = passwordEncoder.encode(otp);
        boolean sent = emailService.sendOtp(email, "Involens - Registration OTP",
                "Nhập mã bên dưới vào trang đăng ký để xác nhận địa chỉ email của bạn.", otp);
        if (!sent) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Could not send registration OTP");
        }
        if (challenge == null) {
            challenge = new RegistrationOtpEntity();
            challenge.setEmail(email);
        }
        Instant sentAt = Instant.now();
        challenge.setOtpHash(hash);
        challenge.setSentAt(sentAt);
        challenge.setExpiresAt(sentAt.plusSeconds(OTP_LIFETIME_SECONDS));
        challenge.setFailedAttempts(0);
        otpRepository.saveAndFlush(challenge);
    }

    /** Verifies and consumes the email challenge in the account creation transaction. */
    public void consume(String email, String otp) {
        log.info("Start consuming a registration code.");
        String key = email.trim().toLowerCase(Locale.ROOT);
        otpRepository.lockEmail(key);
        RegistrationOtpEntity challenge = otpRepository.findById(key).orElseThrow(this::invalidOtp);
        if (challenge.getFailedAttempts() >= MAX_FAILED_ATTEMPTS || !Instant.now().isBefore(challenge.getExpiresAt())) {
            throw invalidOtp();
        }
        if (!passwordEncoder.matches(otp, challenge.getOtpHash())) {
            challenge.setFailedAttempts(challenge.getFailedAttempts() + 1);
            throw invalidOtp();
        }
        otpRepository.delete(challenge);
    }

    /** Generates six unpredictable digits different from the previous challenge so resend invalidates its code. */
    private String generateOtp(RegistrationOtpEntity previous) {
        log.info("Start generating a registration code.");
        String otp;
        do {
            otp = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        } while (previous != null && passwordEncoder.matches(otp, previous.getOtpHash()));
        return otp;
    }

    /** Uses one safe explanation for missing, incorrect, expired, exhausted or already consumed OTPs. */
    private PasswordRecoveryException invalidOtp() {
        log.info("Start building a registration code error.");
        return new PasswordRecoveryException(INVALID_OTP, "OTP is invalid or expired");
    }
}
