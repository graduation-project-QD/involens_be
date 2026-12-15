package org.involens_be.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.dto.request.LoginRequest;
import org.involens_be.dto.request.CreateUserAccountRequest;
import org.involens_be.dto.response.AuthUserResponse;
import org.involens_be.dto.response.CurrentUserResponse;
import org.involens_be.dto.response.LoginResponse;
import org.involens_be.entity.UserEntity;
import org.involens_be.common.UserRole;
import org.involens_be.common.CommonStatus;
import org.involens_be.exception.InvalidCredentialsException;
import org.involens_be.exception.EmailAlreadyExistsException;
import org.involens_be.mapper.UserMapper;
import org.involens_be.repository.UserRepository;
import org.involens_be.dto.request.AccountListRequest;
import org.involens_be.dto.response.AccountListResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.involens_be.dto.request.UpdateAccountRequest;
import org.involens_be.dto.request.ChangePasswordRequest;
import org.involens_be.dto.request.ResetPasswordRequest;
import org.involens_be.dto.response.AccountListItemResponse;
import org.involens_be.exception.AccountNotFoundException;
import org.involens_be.exception.InvalidAccountOperationException;

import java.util.List;

@Slf4j(topic = "AUTH-SERVICE")
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final RefreshTokenService refreshTokenService;

    private final RegistrationOtpService registrationOtpService;

    /** Sends an email verification code for public registration. */
    public void requestRegistrationOtp(String email) {
        log.info("Start requesting a registration code.");
        registrationOtpService.requestOtp(email);
    }

    /** Creates an active employee and their first login session atomically from validated public registration details. */
    @Transactional(noRollbackFor = org.involens_be.exception.PasswordRecoveryException.class)
    public LoginResponse register(org.involens_be.dto.request.RegisterRequest request) {
        log.info("Start registering an account.");
        String email = request.getEmail().trim();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyExistsException();
        }
        registrationOtpService.consume(email, request.getOtp());
        try {
            UserEntity user = UserEntity.builder()
                    .email(email)
                    .passwordHash(passwordEncoder.encode(request.getPassword()))
                    .fullName(request.getFullName().trim())
                    .role(UserRole.EMPLOYEE)
                    .status(CommonStatus.ACTIVE)
                    .build();
            UserEntity savedUser = userRepository.saveAndFlush(user);
            LoginResponse response = refreshTokenService.issue(savedUser);
            return response;
        } catch (RuntimeException exception) {
            throw exception;
        }
    }

    /** Returns management information for an active account after checking manager access. */
    public AccountListItemResponse getAccount(Long id, UserRole role) {
        log.info("Start retrieving an account.");
        requireManager(role);
        var user = userRepository.findByIdAndStatus(id, CommonStatus.ACTIVE)
                .orElseThrow(AccountNotFoundException::new);
        return userMapper.toAccountListItemResponse(user);
    }

    /** Updates supplied role/status fields while preserving an active manager and revoking changed account sessions. */
    @Transactional
    public AccountListItemResponse updateAccount(Long id, UpdateAccountRequest request, UserRole role) {
        log.info("Start updating an account.");
        requireManager(role);
        if (request.getRole() == null && request.getStatus() == null) {
            throw new InvalidAccountOperationException("At least one of role or status is required");
        }
        var accounts = userRepository.findAllForAccountUpdate();
        var user = accounts.stream().filter(account -> account.getId().equals(id))
                .findFirst().orElseThrow(AccountNotFoundException::new);
        UserRole newRole = request.getRole() == null ? user.getRole() : request.getRole();
        CommonStatus newStatus = request.getStatus() == null ? user.getStatus() : request.getStatus();
        requireActiveManagerRemains(user, newRole, newStatus, accounts);
        if (newRole != user.getRole() || newStatus != user.getStatus()) {
            user.setRole(newRole);
            user.setStatus(newStatus);
            user.setTokenVersion(user.getTokenVersion() + 1);
            userRepository.saveAndFlush(user);
        }
        return userMapper.toAccountListItemResponse(user);
    }

    /** Soft-deletes an account for a manager and revokes its sessions; repeated deletion succeeds without changes. */
    @Transactional
    public void deleteAccount(Long id, UserRole role) {
        log.info("Start deactivating an account.");
        requireManager(role);
        var accounts = userRepository.findAllForAccountUpdate();
        var user = accounts.stream().filter(account -> account.getId().equals(id))
                .findFirst().orElseThrow(AccountNotFoundException::new);
        if (user.getStatus() == CommonStatus.INACTIVE) {
            return;
        }
        requireActiveManagerRemains(user, user.getRole(), CommonStatus.INACTIVE, accounts);
        user.setStatus(CommonStatus.INACTIVE);
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.saveAndFlush(user);
    }

    /** Rejects role or status changes that would remove the final active manager from the locked account set. */
    private void requireActiveManagerRemains(UserEntity user, UserRole newRole, CommonStatus newStatus,
            List<UserEntity> accounts) {
        log.info("Start checking for a remaining active manager.");
        if (user.getRole() == UserRole.MANAGER && user.getStatus() == CommonStatus.ACTIVE
                && (newRole != UserRole.MANAGER || newStatus != CommonStatus.ACTIVE)
                && accounts.stream().noneMatch(account -> !account.getId().equals(user.getId())
                        && account.getRole() == UserRole.MANAGER && account.getStatus() == CommonStatus.ACTIVE)) {
            throw new InvalidAccountOperationException("Cannot deactivate or demote the last active manager");
        }
    }

    /** Changes the caller's password after verifying current credentials and revokes every existing session. */
    @Transactional
    public void changePassword(Long id, ChangePasswordRequest request) {
        log.info("Start changing a password.");
        var user = userRepository.findByIdForUpdate(id).orElseThrow(AccountNotFoundException::new);
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new InvalidAccountOperationException("Current password is incorrect");
        }
        replacePassword(user, request.getNewPassword());
    }

    /** Allows a manager to reset any existing account's password without requiring its current password. */
    @Transactional
    public void resetPassword(Long id, ResetPasswordRequest request, UserRole role) {
        log.info("Start resetting a password.");
        requireManager(role);
        var user = userRepository.findByIdForUpdate(id).orElseThrow(AccountNotFoundException::new);
        replacePassword(user, request.getNewPassword());
    }

    /** Persists a different encoded password and a new token version as part of the caller's transaction. */
    void replacePassword(UserEntity user, String newPassword) {
        log.info("Start replacing a password.");
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new InvalidAccountOperationException("New password must differ from the current password");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.saveAndFlush(user);
    }

    /** Enforces manager-only access before account management reads or writes. */
    private void requireManager(UserRole role) {
        log.info("Start checking manager access.");
        if (role != UserRole.MANAGER) {
            throw new AccessDeniedException("Only managers can manage accounts");
        }
    }

    /** Loads an id-ordered page of active accounts across all roles after verifying manager access. */
    public AccountListResponse listAccounts(AccountListRequest request, UserRole callerRole) {
        log.info("Start listing accounts.");
        if (callerRole != UserRole.MANAGER) {
            throw new AccessDeniedException("Only managers can list accounts");
        }
        try {
            var accounts = userRepository.findByStatus(CommonStatus.ACTIVE, PageRequest.of(
                    request.getPage() - 1, request.getPage_size(),
                    Sort.by("id").ascending()));
            var response = AccountListResponse.builder()
                    .items(accounts.getContent().stream().map(userMapper::toAccountListItemResponse).toList())
                    .total(accounts.getTotalElements())
                    .page(request.getPage()).pageSize(request.getPage_size()).build();
            return response;
        } catch (RuntimeException exception) {
            throw exception;
        }
    }

    /**
     * Creates an active account with manager-supplied credentials and role.
     *
     * @param request validated account information supplied by the manager
     * @param creatorRole role embedded in the authenticated manager's token
     * @return public information for the newly persisted account
     */
    public AuthUserResponse createAccount(CreateUserAccountRequest request, UserRole creatorRole) {
        log.info("Start creating an account.");
        String email = request.getEmail().trim();
        if (creatorRole != UserRole.MANAGER) {
            throw new AccessDeniedException("Only managers can create accounts");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyExistsException();
        }

        UserEntity user = UserEntity.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName().trim())
                .role(request.getRole())
                .status(CommonStatus.ACTIVE)
                .build();
        UserEntity savedUser = userRepository.save(user);
        return userMapper.toAuthUserResponse(savedUser);
    }

    /**
     * Authenticates a user by email and password and creates an independent access and refresh token session.
     *
     * @param request submitted login credentials
     * @return access token details and authenticated user profile
     */
    public LoginResponse login(LoginRequest request) {
        log.info("Start authenticating a user.");
        String email = request.getEmail().trim();
        UserEntity user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> {
                    return new InvalidCredentialsException();
                });

        if (user.getStatus() == CommonStatus.INACTIVE) {
            throw new InvalidCredentialsException("Account not found");
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        LoginResponse response = refreshTokenService.issue(user);
        return response;
    }

    /** Replaces a single-use refresh credential after validating current account authorization. */
    public LoginResponse refreshToken(String token) {
        log.info("Start refreshing a token.");
        LoginResponse response = refreshTokenService.refresh(token);
        return response;
    }

    /** Revokes the current session's refresh credential while leaving other device sessions available. */
    public void logout(String token, Long userId) {
        log.info("Start revoking a session.");
        refreshTokenService.revoke(token, userId);
    }

    /**
     * Loads the profile belonging to the bearer token's authenticated subject.
     *
     * @param authentication validated JWT authentication
     * @return current user's public profile
     */
    public CurrentUserResponse getCurrentUser(Authentication authentication) {
        log.info("Start retrieving the current user.");
        String email = authentication.getName();
        UserEntity user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> {
                    return new InvalidCredentialsException();
                });
        if (user.getStatus() == CommonStatus.INACTIVE) {
            throw new InvalidCredentialsException("Account not found");
        }
        return userMapper.toCurrentUserResponse(user);
    }

    /** Updates the authenticated user's name and returns their current profile. */
    @Transactional
    public CurrentUserResponse updateProfile(Authentication authentication, org.involens_be.dto.request.UpdateProfileRequest request) {
        log.info("Start updating the current profile.");
        UserEntity user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(InvalidCredentialsException::new);
        if (user.getStatus() == CommonStatus.INACTIVE) {
            throw new InvalidCredentialsException("Account not found");
        }
        user.setFullName(request.getFullName().trim());
        return userMapper.toCurrentUserResponse(userRepository.save(user));
    }
}
