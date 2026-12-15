package org.involens_be.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.UserRole;
import org.involens_be.common.CommonStatus;
import org.involens_be.entity.UserEntity;
import org.involens_be.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class AdminAccountInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.email:}")
    private String email;

    @Value("${app.admin.password:}")
    private String password;

    @Value("${app.admin.full-name:}")
    private String fullName;

    /**
     * Creates the configured active manager account on development startup when its email
     * is absent, preserving existing accounts and allowing startup to continue on failure.
     * Passwords are encoded with the application's password encoder before persistence.
     *
     * @param args application startup arguments
     */
    @Override
    public void run(ApplicationArguments args) {
        log.info("Start initializing the development administrator.");
        try {
            if (email.isBlank()) {
                return;
            }

            String normalizedEmail = email.trim();
            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                return;
            }

            if (password.isBlank() || fullName.isBlank()) {
                return;
            }

            UserEntity user = UserEntity.builder()
                    .email(normalizedEmail)
                    .passwordHash(passwordEncoder.encode(password))
                    .fullName(fullName.trim())
                    .role(UserRole.MANAGER)
                    .status(CommonStatus.ACTIVE)
                    .build();
            userRepository.saveAndFlush(user);
        } catch (Exception exception) {
            // Allow startup to continue without the development administrator.
        }
    }
}
