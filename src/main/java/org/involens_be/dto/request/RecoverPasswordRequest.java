package org.involens_be.dto.request;

import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Applies the existing new-password policy to a recovery request without current credentials. */
@Getter
@NoArgsConstructor
@Slf4j
public class RecoverPasswordRequest extends ResetPasswordRequest {
    @NotBlank(message = "email không đúng")
    @Email(message = "email không đúng")
    private String email;

    @NotBlank(message = "OTP is required")
    @Pattern(regexp = "[0-9]{6}", message = "OTP must contain 6 digits")
    private String otp;

    @NotBlank(message = "Password confirmation is required")
    private String confirmPassword;

    /** Carries the account email, emailed OTP and repeated replacement password into recovery. */
    public RecoverPasswordRequest(String email, String otp, String newPassword, String confirmPassword) {
        super(newPassword);
        log.info("Start initializing a recovery request.");
        this.email = email;
        this.otp = otp;
        this.confirmPassword = confirmPassword;
    }

    /** Requires the repeated replacement password to match; field constraints handle missing values. */
    @AssertTrue(message = "Password confirmation must match password")
    @JsonIgnore
    public boolean isPasswordConfirmed() {
        log.info("Start checking password confirmation.");
        return getNewPassword() == null || confirmPassword == null || getNewPassword().equals(confirmPassword);
    }
}
