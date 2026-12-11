package com.payo.biometrics;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "verification_sessions")
public class VerificationSession {

    @Id
    private UUID id;

    @Column(name = "payment_request_id", nullable = false)
    private UUID paymentRequestId;

    @Column(name = "matched_user_id")
    private UUID matchedUserId;

    @Column(nullable = false, length = 30)
    private String result;

    @Column(name = "liveness_result", nullable = false, length = 30)
    private String livenessResult;

    @Column(name = "model_version", nullable = false, length = 60)
    private String modelVersion;

    @Column(nullable = false, length = 255)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected VerificationSession() {
    }

    public VerificationSession(
            UUID id,
            UUID paymentRequestId,
            UUID matchedUserId,
            String result,
            String livenessResult,
            String modelVersion,
            String reason,
            Instant createdAt
    ) {
        this.id = id;
        this.paymentRequestId = paymentRequestId;
        this.matchedUserId = matchedUserId;
        this.result = result;
        this.livenessResult = livenessResult;
        this.modelVersion = modelVersion;
        this.reason = reason;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPaymentRequestId() {
        return paymentRequestId;
    }

    public UUID getMatchedUserId() {
        return matchedUserId;
    }

    public String getResult() {
        return result;
    }

    public String getLivenessResult() {
        return livenessResult;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
