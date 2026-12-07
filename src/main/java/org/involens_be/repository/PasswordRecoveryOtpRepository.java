package org.involens_be.repository;

import org.involens_be.entity.PasswordRecoveryOtpEntity;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persists the current recovery challenge while the owning account is locked by the service. */
public interface PasswordRecoveryOtpRepository extends JpaRepository<PasswordRecoveryOtpEntity, Long> {
}
