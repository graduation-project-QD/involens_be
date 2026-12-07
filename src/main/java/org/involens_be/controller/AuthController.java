package org.involens_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.dto.request.LoginRequest;
import org.involens_be.dto.request.RefreshTokenRequest;
import org.involens_be.dto.request.CreateUserAccountRequest;
import org.involens_be.dto.response.AuthUserResponse;
import org.involens_be.dto.response.CurrentUserResponse;
import org.involens_be.dto.response.BaseResponse;
import org.involens_be.dto.response.LoginResponse;
import org.involens_be.config.OpenApiConfig;
import org.involens_be.service.AuthService;
import org.involens_be.dto.request.AccountListRequest;
import org.involens_be.dto.request.UpdateAccountRequest;
import org.involens_be.dto.request.UpdateProfileRequest;
import org.involens_be.dto.request.ChangePasswordRequest;
import org.involens_be.dto.request.ResetPasswordRequest;
import org.involens_be.dto.response.AccountListItemResponse;
import org.involens_be.dto.response.AccountListResponse;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.involens_be.common.UserRole;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "User authentication and current-session operations")
public class AuthController {

    private final AuthService authService;
    private final org.involens_be.service.PasswordRecoveryService passwordRecoveryService;

    /** Requests or resends an emailed OTP without requiring an authenticated session. */
    @Operation(summary = "Request password recovery OTP", description = "Public. OTP expires in 5 minutes; resend after 60 seconds.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Request processed; email delivery is not guaranteed"),
            @ApiResponse(responseCode = "400", description = "Invalid email or inactive account"),
            @ApiResponse(responseCode = "429", description = "Resend requested before 60 seconds")})
    @PostMapping("/forgot-password")
    public BaseResponse<Void> forgotPassword(
            @Valid @RequestBody org.involens_be.dto.request.ForgotPasswordRequest request) {
        passwordRecoveryService.requestOtp(request.getEmail());
        return BaseResponse.ok(null, "If the email is registered, you will receive password recovery instructions");
    }

    /** Replaces a forgotten password using the emailed OTP and revokes every previous login session. */
    @Operation(summary = "Recover password with OTP", description = "Public. Requires email, 6-digit OTP, newPassword and confirmPassword. At most 5 incorrect OTP attempts.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Password replaced; OTP consumed and all sessions revoked"),
            @ApiResponse(responseCode = "400", description = "Invalid email, OTP or replacement password")})
    @PostMapping("/reset-password")
    public BaseResponse<Void> recoverPassword(
            @Valid @RequestBody org.involens_be.dto.request.RecoverPasswordRequest request) {
        passwordRecoveryService.recoverPassword(request);
        return BaseResponse.success(null);
    }

    /** Sends or resends a verification code to the proposed registration email. */
    @Operation(summary = "Request registration OTP", description = "Requires email and password for both initial requests and resends. Validates the password before sending the OTP.")
    @PostMapping("/register/otp")
    public BaseResponse<Void> requestRegistrationOtp(
            @Valid @RequestBody org.involens_be.dto.request.RegistrationOtpRequest request) {
        authService.requestRegistrationOtp(request.email());
        return BaseResponse.ok(null, "Registration OTP sent");
    }

    /** Registers a public caller as an active employee and returns the first access/refresh token pair. */
    @Operation(summary = "Register and log in", description = "Public registration. Creates an ACTIVE EMPLOYEE account and returns the login response.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account created and login tokens issued"),
            @ApiResponse(responseCode = "400", description = "Invalid details or password confirmation"),
            @ApiResponse(responseCode = "409", description = "Email already exists")
    })
    @PostMapping("/register")
    public BaseResponse<LoginResponse> register(
            @Valid @RequestBody org.involens_be.dto.request.RegisterRequest request) {
        log.info("Received public registration request. email={}", request.getEmail());
        LoginResponse response = authService.register(request);
        log.info("Public registration completed. email={}", request.getEmail());
        return BaseResponse.success(response);
    }

    /** Returns active account management details to a manager, including status and audit timestamps. */
    @Operation(summary = "Get account details", security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Account returned"),
            @ApiResponse(responseCode = "401", description = "Invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Manager required"),
            @ApiResponse(responseCode = "404", description = "Account not found or inactive")})
    @GetMapping("/accounts/{id}")
    public BaseResponse<AccountListItemResponse> getAccount(@PathVariable Long id,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        var response = authService.getAccount(id, readRole(jwt));
        log.info("Account detail request completed. userId={}", id);
        return BaseResponse.success(response);
    }

    /** Applies manager-selected role/status changes and returns updated account information. */
    @Operation(summary = "Update account permissions", description = "Partial role/status update. "
            + "Status must be ACTIVE or INACTIVE; ACTIVE can restore a soft-deleted account. "
            + "Cannot remove the last active manager. Changed permissions revoke existing JWTs.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Account updated"),
            @ApiResponse(responseCode = "400", description = "Invalid change"),
            @ApiResponse(responseCode = "401", description = "Invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Manager required"),
            @ApiResponse(responseCode = "404", description = "Account not found")})
    @PatchMapping("/accounts/{id}")
    public BaseResponse<AccountListItemResponse> updateAccount(@PathVariable Long id,
            @Valid @RequestBody UpdateAccountRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        log.info("Received account permission update. userId={}", id);
        var response = authService.updateAccount(id, request, readRole(jwt));
        return BaseResponse.success(response);
    }

    /** Soft-deletes a manager-selected account and acknowledges success after revoking its existing sessions. */
    @Operation(summary = "Soft-delete an account", description = "Manager only. Sets status to INACTIVE and revokes JWTs. "
            + "Already inactive accounts succeed. Cannot delete the last active manager.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Account soft-deleted or already inactive"),
            @ApiResponse(responseCode = "400", description = "Cannot delete the last active manager"),
            @ApiResponse(responseCode = "401", description = "Invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Manager required"),
            @ApiResponse(responseCode = "404", description = "Account not found")})
    @DeleteMapping("/accounts/{id}")
    public BaseResponse<Void> deleteAccount(@PathVariable Long id,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        log.info("Received account soft deletion request. userId={}", id);
        authService.deleteAccount(id, readRole(jwt));
        return BaseResponse.success(null);
    }

    /** Changes the authenticated user's password and requires a new login after success. */
    @Operation(summary = "Change my password", security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Password changed; all sessions revoked"),
            @ApiResponse(responseCode = "400", description = "Invalid password or current password incorrect"),
            @ApiResponse(responseCode = "401", description = "Invalid JWT")})
    @PostMapping("/me/change-password")
    public BaseResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        Long id = ((Number) jwt.getClaim("userId")).longValue();
        log.info("Received self-service password change. userId={}", id);
        authService.changePassword(id, request);
        return BaseResponse.success(null);
    }

    /** Resets a target account password for a manager and revokes that account's existing sessions. */
    @Operation(summary = "Reset account password", security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Password reset; all target sessions revoked"),
            @ApiResponse(responseCode = "400", description = "Invalid new password"),
            @ApiResponse(responseCode = "401", description = "Invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Manager required"),
            @ApiResponse(responseCode = "404", description = "Account not found")})
    @PostMapping("/accounts/{id}/reset-password")
    public BaseResponse<Void> resetPassword(@PathVariable Long id,
            @Valid @RequestBody ResetPasswordRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        log.info("Received manager password reset. userId={}", id);
        authService.resetPassword(id, request, readRole(jwt));
        return BaseResponse.success(null);
    }

    /** Returns a page of active accounts for an authenticated manager, excluding soft-deleted accounts. */
    @Operation(summary = "List accounts",
            description = "Manager only. Includes all roles with ACTIVE status, sorted by id ascending. "
                    + "Defaults: page=1, page_size=8; page_size must be between 1 and 100.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account page returned, possibly empty"),
            @ApiResponse(responseCode = "400", description = "Invalid pagination"),
            @ApiResponse(responseCode = "401", description = "JWT is missing or invalid"),
            @ApiResponse(responseCode = "403", description = "Caller is not a manager")
    })
    @GetMapping("/accounts")
    public BaseResponse<AccountListResponse> listAccounts(
            @Valid @ModelAttribute @ParameterObject AccountListRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        UserRole role = readRole(jwt);
        log.info("Received account listing request. role={}, page={}, pageSize={}",
                role, request.getPage(), request.getPage_size());
        var response = authService.listAccounts(request, role);
        return BaseResponse.success(response);
    }

    /**
     * Creates an active user account from credentials and a role supplied by an authenticated manager.
     *
     * @param request validated account details chosen by the manager
     * @param jwt authenticated token used to enforce manager-only account creation
     * @return successful response containing the newly created account
     */
    @Operation(
            summary = "Create an account",
            description = "Allows a manager to create an active EMPLOYEE or MANAGER account.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account created successfully"),
            @ApiResponse(responseCode = "400", description = "Request validation failed"),
            @ApiResponse(responseCode = "401", description = "JWT is missing or invalid"),
            @ApiResponse(responseCode = "403", description = "Caller is not a manager"),
            @ApiResponse(responseCode = "409", description = "Email is already registered")
    })
    @PostMapping("/create-accounts")
    public BaseResponse<AuthUserResponse> createAccount(
            @Valid @RequestBody CreateUserAccountRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        UserRole creatorRole = readRole(jwt);
        log.info("Received manager account creation request. email={}, requestedRole={}, creatorRole={}",
                request.getEmail(), request.getRole(), creatorRole);
        AuthUserResponse response = authService.createAccount(request, creatorRole);
        return BaseResponse.success(response);
    }

    /**
     * Authenticates an account using email and password and issues access and refresh tokens.
     *
     * @param request validated login credentials
     * @return successful response containing token and user information
    */
    @Operation(
            summary = "Log in",
            description = "Authenticates an account and returns an access token and a single-use refresh token.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authentication succeeded"),
            @ApiResponse(responseCode = "400", description = "Request validation failed"),
            @ApiResponse(responseCode = "401", description = "Email or password is invalid, or account does not exist")
    })
    @PostMapping("/login")
    public BaseResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        log.info("Received login request. email={}", request.getEmail());
        LoginResponse response = authService.login(request);
        return BaseResponse.success(response);
    }

    /** Exchanges one valid refresh credential for new access and refresh tokens without requiring an access token. */
    @Operation(summary = "Refresh authentication tokens",
            description = "Send only the refresh token body, without an Authorization header. "
                    + "The refresh token is single-use; successful rotation replaces it with a new seven-day token.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Token pair rotated"),
            @ApiResponse(responseCode = "400", description = "Refresh token is required"),
            @ApiResponse(responseCode = "401", description = "Refresh token is invalid, expired or revoked")})
    @PostMapping("/refresh-token")
    public BaseResponse<LoginResponse> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        log.info("Received authentication refresh request");
        LoginResponse response = authService.refreshToken(request.getRefreshToken());
        log.info("Authentication refresh request completed");
        return BaseResponse.success(response);
    }

    /**
     * Returns the public profile for the user represented by the bearer token.
     *
     * @param authentication current validated authentication
     * @return current user profile
    */
    @Operation(
            summary = "Get current user",
            description = "Returns the profile represented by the current JWT.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Current user returned successfully"),
            @ApiResponse(responseCode = "401", description = "JWT is missing or invalid, or account does not exist")
    })
    @GetMapping("/me")
    public BaseResponse<CurrentUserResponse> me(@Parameter(hidden = true) Authentication authentication) {
        log.info("Received current-user request. subject={}", authentication.getName());
        CurrentUserResponse response = authService.getCurrentUser(authentication);
        return BaseResponse.success(response);
    }

    /** Updates the authenticated user's name and returns their updated profile. */
    @Operation(summary = "Update current user profile", security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @PatchMapping("/me")
    public BaseResponse<CurrentUserResponse> updateProfile(@Valid @RequestBody UpdateProfileRequest request,
            @Parameter(hidden = true) Authentication authentication) {
        return BaseResponse.success(authService.updateProfile(authentication, request));
    }

    /**
     * Revokes the current session's refresh token; the client must discard both tokens and close its WebSocket.
     *
     * @param jwt current validated access token identifying the session owner
     * @return success response acknowledging logout
    */
    @Operation(
            summary = "Log out",
            description = "Revokes the supplied refresh token belonging to the bearer user. Other sessions remain active. "
                    + "The existing access token remains valid until expiry; discard both tokens and close WebSocket.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Current refresh token revoked"),
            @ApiResponse(responseCode = "400", description = "Refresh token is required"),
            @ApiResponse(responseCode = "401", description = "Access or refresh token is invalid")
    })
    @PostMapping("/logout")
    public BaseResponse<Void> logout(@Valid @RequestBody RefreshTokenRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        Long userId = ((Number) jwt.getClaim("userId")).longValue();
        log.info("Received current session logout. userId={}", userId);
        authService.logout(request.getRefreshToken(), userId);
        log.info("Current session logout request completed. userId={}", userId);
        return BaseResponse.ok(null, "Logout successfully");
    }

    /**
     * Reads the application role from a validated token for manager-only operations.
     *
     * @param jwt validated application-issued bearer token
     * @return role represented by the token
     */
    private UserRole readRole(Jwt jwt) {
        String roleClaim = jwt.getClaimAsString("role");
        try {
            UserRole role = UserRole.valueOf(roleClaim);
            log.debug("Authenticated role read for manager account operations. role={}", role);
            return role;
        } catch (IllegalArgumentException | NullPointerException exception) {
            log.error("Authenticated token does not contain a valid role claim. subject={}", jwt.getSubject());
            throw new IllegalStateException("Authenticated token does not contain a valid role");
        }
    }
}
