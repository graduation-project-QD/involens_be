package org.involens_be.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Validates the proposed registration password before sending a code to the mailbox. */
public record RegistrationOtpRequest(@NotBlank @Email String email, @RegisterRequest.RegistrationPassword String password) {}
