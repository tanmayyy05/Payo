package com.payo.biometrics;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BiometricEnrollmentRepository extends JpaRepository<BiometricEnrollment, UUID> {
    Optional<BiometricEnrollment> findFirstByUserIdOrderByEnrolledAtDesc(UUID userId);
    List<BiometricEnrollment> findByUserIdAndStatus(UUID userId, String status);
    List<BiometricEnrollment> findByStatus(String status);
}
