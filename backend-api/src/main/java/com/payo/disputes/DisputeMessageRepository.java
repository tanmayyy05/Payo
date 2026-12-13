package com.payo.disputes;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DisputeMessageRepository extends JpaRepository<DisputeMessage, UUID> {
    List<DisputeMessage> findByDisputeIdOrderByCreatedAtAsc(UUID disputeId);
}
