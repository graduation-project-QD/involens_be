package org.involens_be.repository;

import org.involens_be.entity.RegistrationOtpEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RegistrationOtpRepository extends JpaRepository<RegistrationOtpEntity, String> {
    /** Serializes OTP requests for an email even before its first challenge exists. */
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(:email, 0))", nativeQuery = true)
    int lockEmail(@Param("email") String email);
}
