package com.payo.disputes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "disputes")
public class Dispute {

    @Id
    private UUID id;

    @Column(name = "reference_code", nullable = false, unique = true, length = 60)
    private String referenceCode;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "customer_user_id", nullable = false)
    private UUID customerUserId;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "reason_code", nullable = false, length = 50)
    private String reasonCode;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DisputeStatus status;

    @Column(name = "resolution_notes", length = 1000)
    private String resolutionNotes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected Dispute() {
    }

    public Dispute(
            UUID id,
            String referenceCode,
            UUID transactionId,
            UUID customerUserId,
            UUID merchantId,
            String reasonCode,
            String description,
            long amountMinor,
            String currency,
            DisputeStatus status,
            String resolutionNotes,
            Instant createdAt,
            Instant updatedAt,
            Instant resolvedAt
    ) {
        this.id = id;
        this.referenceCode = referenceCode;
        this.transactionId = transactionId;
        this.customerUserId = customerUserId;
        this.merchantId = merchantId;
        this.reasonCode = reasonCode;
        this.description = description;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.status = status;
        this.resolutionNotes = resolutionNotes;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.resolvedAt = resolvedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public UUID getCustomerUserId() {
        return customerUserId;
    }

    public UUID getMerchantId() {
        return merchantId;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getDescription() {
        return description;
    }

    public long getAmountMinor() {
        return amountMinor;
    }

    public String getCurrency() {
        return currency;
    }

    public DisputeStatus getStatus() {
        return status;
    }

    public String getResolutionNotes() {
        return resolutionNotes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void updateStatus(DisputeStatus nextStatus, String notes) {
        this.status = nextStatus;
        if (notes != null) {
            this.resolutionNotes = notes;
        }
        Instant now = Instant.now();
        this.updatedAt = now;
        if (nextStatus.isTerminal()) {
            this.resolvedAt = now;
        }
    }
}
