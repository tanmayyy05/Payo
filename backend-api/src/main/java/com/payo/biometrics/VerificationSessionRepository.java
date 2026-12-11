package com.payo.biometrics;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VerificationSessionRepository extends JpaRepository<VerificationSession, UUID> {
    List<VerificationSession> findByPaymentRequestIdOrderByCreatedAtDesc(UUID paymentRequestId);
}
