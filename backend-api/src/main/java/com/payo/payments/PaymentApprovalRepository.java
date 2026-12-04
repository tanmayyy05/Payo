package com.payo.payments;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentApprovalRepository extends JpaRepository<PaymentApproval, UUID> {
    Optional<PaymentApproval> findByCustomerUserIdAndIdempotencyKey(UUID customerUserId, String idempotencyKey);
}
