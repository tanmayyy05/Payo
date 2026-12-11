package com.payo.payments;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_requests")
public class PaymentRequest {

    @Id
    private UUID id;

    @Column(name = "public_id", nullable = false, unique = true, length = 40)
    private String publicId;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "kiosk_id")
    private UUID kioskId;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 255)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentRequestStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_mode", nullable = false, length = 30)
    private VerificationMode verificationMode;

    @Column(name = "candidate_customer_user_id")
    private UUID candidateCustomerUserId;

    @Column(name = "preferred_provider_code", nullable = false, length = 50)
    private String preferredProviderCode;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentRequest() {
    }

    public PaymentRequest(
            UUID id,
            String publicId,
            UUID merchantId,
            UUID kioskId,
            long amountMinor,
            String currency,
            String description,
            PaymentRequestStatus status,
            VerificationMode verificationMode,
            UUID candidateCustomerUserId,
            String preferredProviderCode,
            Instant expiresAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.publicId = publicId;
        this.merchantId = merchantId;
        this.kioskId = kioskId;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.description = description;
        this.status = status;
        this.verificationMode = verificationMode;
        this.candidateCustomerUserId = candidateCustomerUserId;
        this.preferredProviderCode = preferredProviderCode;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public UUID getMerchantId() {
        return merchantId;
    }

    public UUID getKioskId() {
        return kioskId;
    }

    public long getAmountMinor() {
        return amountMinor;
    }

    public String getCurrency() {
        return currency;
    }

    public String getDescription() {
        return description;
    }

    public PaymentRequestStatus getStatus() {
        return status;
    }

    public void transitionTo(PaymentRequestStatus nextStatus) {
        this.status = nextStatus;
        this.updatedAt = Instant.now();
    }

    public VerificationMode getVerificationMode() {
        return verificationMode;
    }

    public UUID getCandidateCustomerUserId() {
        return candidateCustomerUserId;
    }

    public void bindCandidateCustomer(UUID customerUserId) {
        this.candidateCustomerUserId = customerUserId;
        this.verificationMode = VerificationMode.FACE_ASSISTED;
        this.updatedAt = Instant.now();
    }

    public String getPreferredProviderCode() {
        return preferredProviderCode;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
