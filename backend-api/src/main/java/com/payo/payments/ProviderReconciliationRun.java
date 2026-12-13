package com.payo.payments;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "provider_reconciliation_runs")
public class ProviderReconciliationRun {

    @Id
    private UUID id;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "checked_count", nullable = false)
    private int checkedCount;

    @Column(name = "reconciled_count", nullable = false)
    private int reconciledCount;

    @Column(name = "ledger_balanced", nullable = false)
    private boolean ledgerBalanced;

    @Column(nullable = false, length = 500)
    private String summary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ProviderReconciliationRun() {
    }

    public ProviderReconciliationRun(
            UUID id,
            String providerCode,
            int checkedCount,
            int reconciledCount,
            boolean ledgerBalanced,
            String summary,
            Instant createdAt
    ) {
        this.id = id;
        this.providerCode = providerCode;
        this.checkedCount = checkedCount;
        this.reconciledCount = reconciledCount;
        this.ledgerBalanced = ledgerBalanced;
        this.summary = summary;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getProviderCode() {
        return providerCode;
    }

    public int getCheckedCount() {
        return checkedCount;
    }

    public int getReconciledCount() {
        return reconciledCount;
    }

    public boolean isLedgerBalanced() {
        return ledgerBalanced;
    }

    public String getSummary() {
        return summary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
