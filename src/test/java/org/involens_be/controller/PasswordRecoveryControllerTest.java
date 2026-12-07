package org.involens_be.controller;

import org.involens_be.dto.request.RecoverPasswordRequest;
import org.involens_be.exception.GlobalExceptionHandler;
import org.involens_be.exception.PasswordRecoveryException;
import org.involens_be.service.AuthService;
import org.involens_be.service.PasswordRecoveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PasswordRecoveryControllerTest {
    private final PasswordRecoveryService recovery = mock(PasswordRecoveryService.class);
    private MockMvc mvc;

    /** Exercises request validation and response envelopes without a user principal. */
    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(mock(AuthService.class), recovery))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    /** Returns a generic acknowledgment for processed OTP requests, including delivery failures. */
    @Test
    void acknowledgesOtpRequest() throws Exception {
        mvc.perform(post("/api/v1/auth/forgot-password").contentType("application/json")
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(0))
                .andExpect(jsonPath("$.error.message").value("If the email is registered, you will receive password recovery instructions"));
        verify(recovery).requestOtp("user@example.com");
    }

    /** Missing accounts return the agreed email message and cooldowns have a distinct HTTP status. */
    @Test
    void mapsEmailAndCooldownErrors() throws Exception {
        doThrow(new PasswordRecoveryException(PasswordRecoveryException.Reason.INVALID_EMAIL, "email không đúng"))
                .when(recovery).requestOtp("missing@example.com");
        mvc.perform(post("/api/v1/auth/forgot-password").contentType("application/json")
                        .content("{\"email\":\"missing@example.com\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value("email không đúng"));
        doThrow(new PasswordRecoveryException(PasswordRecoveryException.Reason.RESEND_TOO_SOON, "Please wait 60 seconds"))
                .when(recovery).requestOtp("user@example.com");
        mvc.perform(post("/api/v1/auth/forgot-password").contentType("application/json")
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isTooManyRequests());
    }

    /** Recovery JSON preserves leading OTP zeroes and deserializes the inherited replacement password. */
    @Test
    void acceptsConfirmedPasswordAndSixDigitCode() throws Exception {
        mvc.perform(post("/api/v1/auth/reset-password").contentType("application/json").content(validBody()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(0));
        var request = org.mockito.ArgumentCaptor.forClass(RecoverPasswordRequest.class);
        verify(recovery).recoverPassword(request.capture());
        org.junit.jupiter.api.Assertions.assertEquals("012345", request.getValue().getOtp());
        org.junit.jupiter.api.Assertions.assertEquals("NewPass!123", request.getValue().getNewPassword());
    }

    /** Weak passwords, mismatching confirmation, malformed OTPs and invalid emails never reach recovery logic. */
    @Test
    void rejectsInvalidRecoveryInputs() throws Exception {
        String valid = validBody();
        String[] invalid = {
                valid.replace("NewPass!123", "weak"),
                valid.replace("\"confirmPassword\":\"NewPass!123\"", "\"confirmPassword\":\"Different!123\""),
                valid.replace("012345", "12345"),
                valid.replace("012345", "abcdef"),
                valid.replace("user@example.com", "invalid"),
                valid.replace("\"otp\":\"012345\",", ""),
                valid.replace("\"newPassword\":\"NewPass!123\",", "")
        };
        for (String body : invalid) {
            mvc.perform(post("/api/v1/auth/reset-password").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(recovery);
    }

    /** Supplies a complete public recovery request using the approved password policy. */
    private String validBody() {
        return """
                {"email":"user@example.com","otp":"012345","newPassword":"NewPass!123","confirmPassword":"NewPass!123"}
                """;
    }
}
