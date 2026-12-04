package com.payo.payments;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRequestRepository extends JpaRepository<PaymentRequest, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pr FROM PaymentRequest pr WHERE pr.id = :id")
    Optional<PaymentRequest> findByIdForUpdate(@Param("id") UUID id);

    List<PaymentRequest> findByMerchantIdOrderByCreatedAtDesc(UUID merchantId);

    List<PaymentRequest> findByStatusInOrderByCreatedAtDesc(List<PaymentRequestStatus> statuses);
}
