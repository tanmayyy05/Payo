package com.payo.users;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface KycVerificationRepository extends JpaRepository<KycVerification, UUID> {
    List<KycVerification> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
