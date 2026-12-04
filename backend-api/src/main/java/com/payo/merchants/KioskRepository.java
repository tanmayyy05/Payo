package com.payo.merchants;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KioskRepository extends JpaRepository<Kiosk, UUID> {
    List<Kiosk> findByMerchantIdOrderByCreatedAtDesc(UUID merchantId);
    Optional<Kiosk> findByIdAndMerchantId(UUID id, UUID merchantId);
}
