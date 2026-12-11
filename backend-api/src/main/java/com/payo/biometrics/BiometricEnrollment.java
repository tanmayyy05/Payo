package com.payo.biometrics;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "biometric_enrollments")
public class BiometricEnrollment {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "consent_version", nullable = false, length = 40)
    private String consentVersion;

    @Column(name = "consent_accepted", nullable = false)
    private boolean consentAccepted;

    @Column(name = "protected_template", columnDefinition = "TEXT")
    private String protectedTemplate;

    @Column(name = "encryption_key_version", nullable = false, length = 30)
    private String encryptionKeyVersion;

    @Column(name = "model_version", nullable = false, length = 60)
    private String modelVersion;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "enrolled_at", nullable = false)
    private Instant enrolledAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected BiometricEnrollment() {
    }

    public BiometricEnrollment(
            UUID id,
            UUID userId,
            String consentVersion,
            boolean consentAccepted,
            String protectedTemplate,
            String encryptionKeyVersion,
            String modelVersion,
            String status,
            Instant enrolledAt,
            Instant revokedAt
    ) {
        this.id = id;
        this.userId = userId;
        this.consentVersion = consentVersion;
        this.consentAccepted = consentAccepted;
        this.protectedTemplate = protectedTemplate;
        this.encryptionKeyVersion = encryptionKeyVersion;
        this.modelVersion = modelVersion;
        this.status = status;
        this.enrolledAt = enrolledAt;
        this.revokedAt = revokedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getConsentVersion() {
        return consentVersion;
    }

    public boolean isConsentAccepted() {
        return consentAccepted;
    }

    public String getProtectedTemplate() {
        return protectedTemplate;
    }

    public String getEncryptionKeyVersion() {
        return encryptionKeyVersion;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public String getStatus() {
        return status;
    }

    public Instant getEnrolledAt() {
        return enrolledAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void revokeAndDeleteTemplate(Instant now) {
        this.status = "REVOKED";
        this.protectedTemplate = null;
        this.revokedAt = now;
    }
}
