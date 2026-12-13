package com.payo.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "kyc_verifications")
public class KycVerification {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "verification_type", nullable = false, length = 40)
    private String verificationType;

    @Column(name = "masked_reference", nullable = false, length = 40)
    private String maskedReference;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "provider_reference", nullable = false, length = 120)
    private String providerReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected KycVerification() {
    }

    public KycVerification(
            UUID id,
            UUID userId,
            String providerCode,
            String verificationType,
            String maskedReference,
            String status,
            String providerReference,
            Instant createdAt,
            Instant completedAt
    ) {
        this.id = id;
        this.userId = userId;
        this.providerCode = providerCode;
        this.verificationType = verificationType;
        this.maskedReference = maskedReference;
        this.status = status;
        this.providerReference = providerReference;
        this.createdAt = createdAt;
        this.completedAt = completedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getProviderCode() {
        return providerCode;
    }

    public String getVerificationType() {
        return verificationType;
    }

    public String getMaskedReference() {
        return maskedReference;
    }

    public String getStatus() {
        return status;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
