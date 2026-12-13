package com.payo.disputes;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DisputeRepository extends JpaRepository<Dispute, UUID> {
    List<Dispute> findByCustomerUserIdOrderByCreatedAtDesc(UUID customerUserId);
    List<Dispute> findByMerchantIdOrderByCreatedAtDesc(UUID merchantId);
    List<Dispute> findAllByOrderByCreatedAtDesc();
    boolean existsByTransactionIdAndStatusIn(UUID transactionId, List<DisputeStatus> statuses);
}
