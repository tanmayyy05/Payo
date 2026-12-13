package com.payo.payments;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProviderReconciliationRunRepository extends JpaRepository<ProviderReconciliationRun, UUID> {
    List<ProviderReconciliationRun> findTop20ByOrderByCreatedAtDesc();
}
