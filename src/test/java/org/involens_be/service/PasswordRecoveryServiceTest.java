package org.involens_be.service;

import org.involens_be.common.CommonStatus;
import org.involens_be.common.UserRole;
import org.involens_be.dto.request.RecoverPasswordRequest;
import org.involens_be.entity.PasswordRecoveryOtpEntity;
import org.involens_be.entity.UserEntity;
import org.involens_be.exception.InvalidAccountOperationException;
import org.involens_be.exception.PasswordRecoveryException;
import org.involens_be.mapper.UserMapper;
import org.involens_be.repository.PasswordRecoveryOtpRepository;
import org.involens_be.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PasswordRecoveryServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordRecoveryOtpRepository otps = mock(PasswordRecoveryOtpRepository.class);
    private final EmailService email = mock(EmailService.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private UserEntity user;
    private PasswordRecoveryService service;

    /** Uses real password hashing and replacement with isolated persistence and email delivery. */
    @BeforeEach
    void setUp() {
        user = UserEntity.builder().id(7L).email("user@example.com").status(CommonStatus.ACTIVE)
                .role(UserRole.EMPLOYEE).passwordHash(encoder.encode("OldPass!123")).tokenVersion(2).build();
        when(users.findByEmailForUpdate("user@example.com")).thenReturn(Optional.of(user));
        AuthService auth = new AuthService(users, encoder, mock(UserMapper.class), mock(RefreshTokenService.class), mock(RegistrationOtpService.class));
        service = new PasswordRecoveryService(users, otps, encoder, email, auth);
    }

    /** Sends exactly six digits and stores a salted hash with the approved lifetime. */
    @Test
    void sendsOtpWithoutPersistingPlaintext() {
        when(email.sendOtp(anyString(), anyString(), anyString(), anyString())).thenReturn(true);
        service.requestOtp(" user@example.com ");
        var code = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(email).sendOtp(eq(user.getEmail()), anyString(), anyString(), code.capture());
        String otp = code.getValue();
        assertTrue(otp.matches("[0-9]{6}"));
        var saved = org.mockito.ArgumentCaptor.forClass(PasswordRecoveryOtpEntity.class);
        verify(otps).saveAndFlush(saved.capture());
        assertNotEquals(otp, saved.getValue().getOtpHash());
        assertTrue(encoder.matches(otp, saved.getValue().getOtpHash()));
        assertEquals(saved.getValue().getSentAt().plusSeconds(300), saved.getValue().getExpiresAt());
        assertEquals(2, saved.getValue().getTokenVersion());
    }

    /** Missing and inactive accounts both return the exact requested email error without sending. */
    @Test
    void rejectsUnavailableAccounts() {
        user.setStatus(CommonStatus.INACTIVE);
        assertEquals("email không đúng", assertThrows(PasswordRecoveryException.class,
                () -> service.requestOtp(user.getEmail())).getMessage());
        when(users.findByEmailForUpdate(user.getEmail())).thenReturn(Optional.empty());
        assertEquals("email không đúng", assertThrows(PasswordRecoveryException.class,
                () -> service.recoverPassword(request("012345", "NewPass!123"))).getMessage());
        verifyNoInteractions(email, otps);
    }

    /** A recent successful send prevents another email even when its OTP has been consumed. */
    @Test
    void enforcesResendCooldown() {
        var challenge = challenge();
        challenge.setSentAt(Instant.now());
        challenge.setConsumed(true);
        assertEquals(PasswordRecoveryException.Reason.RESEND_TOO_SOON,
                assertThrows(PasswordRecoveryException.class, () -> service.requestOtp(user.getEmail())).getReason());
        verifyNoInteractions(email);
    }

    /** SMTP rejection preserves the previously usable OTP and does not persist a replacement. */
    @Test
    void preservesOldOtpWhenEmailFails() {
        var challenge = challenge();
        String hash = challenge.getOtpHash();
        Instant expires = challenge.getExpiresAt();
        service.requestOtp(user.getEmail());
        assertEquals(hash, challenge.getOtpHash());
        assertEquals(expires, challenge.getExpiresAt());
        verify(otps, never()).saveAndFlush(any());
        service.recoverPassword(request("012345", "NewPass!123"));
        assertTrue(challenge.isConsumed());
    }

    /** A successful resend replaces the previous code and resets its exhausted attempt allowance. */
    @Test
    void resendReplacesExhaustedChallenge() {
        var challenge = challenge();
        String oldHash = challenge.getOtpHash();
        challenge.setFailedAttempts(5);
        when(email.sendOtp(anyString(), anyString(), anyString(), anyString())).thenReturn(true);
        service.requestOtp(user.getEmail());
        assertNotEquals(oldHash, challenge.getOtpHash());
        assertFalse(encoder.matches("012345", challenge.getOtpHash()));
        assertEquals(0, challenge.getFailedAttempts());
        assertFalse(challenge.isConsumed());
        assertTrue(challenge.getSentAt().isAfter(Instant.now().minusSeconds(5)));
    }

    /** Five incorrect codes remain recorded and prevent a correct sixth attempt from changing the password. */
    @Test
    void locksChallengeAfterFiveFailures() {
        var challenge = challenge();
        for (int attempt = 1; attempt <= 5; attempt++) {
            assertThrows(PasswordRecoveryException.class,
                    () -> service.recoverPassword(request("999999", "NewPass!123")));
            assertEquals(attempt, challenge.getFailedAttempts());
        }
        assertThrows(PasswordRecoveryException.class,
                () -> service.recoverPassword(request("012345", "NewPass!123")));
        assertTrue(encoder.matches("OldPass!123", user.getPasswordHash()));
        verify(users, never()).saveAndFlush(any());
    }

    /** An accepted OTP changes the encoded password and token version exactly once. */
    @Test
    void consumesOtpAndRevokesSessions() {
        var challenge = challenge();
        service.recoverPassword(request("012345", "NewPass!123"));
        assertTrue(encoder.matches("NewPass!123", user.getPasswordHash()));
        assertEquals(3, user.getTokenVersion());
        assertTrue(challenge.isConsumed());
        assertThrows(PasswordRecoveryException.class,
                () -> service.recoverPassword(request("012345", "Another!123")));
        verify(users, times(1)).saveAndFlush(user);
    }

    /** Expired challenges and challenges predating another password change cannot reset the account. */
    @Test
    void rejectsExpiredOrRevokedChallenges() {
        var challenge = challenge();
        challenge.setExpiresAt(Instant.now().minusSeconds(1));
        assertThrows(PasswordRecoveryException.class,
                () -> service.recoverPassword(request("012345", "NewPass!123")));
        challenge.setExpiresAt(Instant.now().plusSeconds(300));
        user.setTokenVersion(3);
        assertThrows(PasswordRecoveryException.class,
                () -> service.recoverPassword(request("012345", "NewPass!123")));
        verify(users, never()).saveAndFlush(any());
    }

    /** Reusing the existing password leaves the OTP available for a valid replacement. */
    @Test
    void rejectsSamePasswordWithoutConsumingOtp() {
        var challenge = challenge();
        assertThrows(InvalidAccountOperationException.class,
                () -> service.recoverPassword(request("012345", "OldPass!123")));
        assertFalse(challenge.isConsumed());
        assertEquals(2, user.getTokenVersion());
    }

    /** Actual transaction advice commits rejected OTP attempts but rolls back persistence failures. */
    @Test
    void commitsFailedAttemptsButRollsBackTechnicalErrors() {
        challenge();
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactions);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory factory = new ProxyFactory(service);
        factory.addAdvice(interceptor);
        PasswordRecoveryService transactional = (PasswordRecoveryService) factory.getProxy();
        assertThrows(PasswordRecoveryException.class,
                () -> transactional.recoverPassword(request("999999", "NewPass!123")));
        verify(transactions).commit(status);
        verify(transactions, never()).rollback(any());
        doThrow(new IllegalStateException("Database unavailable")).when(otps).saveAndFlush(any());
        assertThrows(IllegalStateException.class,
                () -> transactional.recoverPassword(request("012345", "NewPass!123")));
        verify(transactions).rollback(status);
    }

    /** Provides an issued challenge past its resend delay and still within its validity window. */
    private PasswordRecoveryOtpEntity challenge() {
        var challenge = new PasswordRecoveryOtpEntity();
        challenge.setUserId(user.getId());
        challenge.setOtpHash(encoder.encode("012345"));
        challenge.setSentAt(Instant.now().minusSeconds(61));
        challenge.setExpiresAt(Instant.now().plusSeconds(239));
        challenge.setTokenVersion(user.getTokenVersion());
        when(otps.findById(user.getId())).thenReturn(Optional.of(challenge));
        return challenge;
    }

    /** Builds a confirmed password replacement for the test account and specified OTP. */
    private RecoverPasswordRequest request(String otp, String password) {
        return new RecoverPasswordRequest(user.getEmail(), otp, password, password);
    }
}
