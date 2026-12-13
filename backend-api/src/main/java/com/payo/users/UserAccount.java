package com.payo.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class UserAccount {

    @Id
    private UUID id;

    @Column(name = "public_id", nullable = false, unique = true, length = 40)
    private String publicId;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "email_normalized", nullable = false, unique = true, length = 254)
    private String emailNormalized;

    @Column(unique = true, length = 30)
    private String phone;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "pin_hash", length = 255)
    private String pinHash;

    @Column(name = "face_auto_approval_enabled", nullable = false)
    private boolean faceAutoApprovalEnabled;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UserStatus status;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(name = "kyc_status", nullable = false, length = 30)
    private String kycStatus;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserAccount() {
    }

    public UserAccount(
            UUID id,
            String publicId,
            String fullName,
            String emailNormalized,
            String phone,
            String passwordHash,
            String pinHash,
            UserRole role,
            UserStatus status,
            String countryCode,
            String kycStatus,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.publicId = publicId;
        this.fullName = fullName;
        this.emailNormalized = emailNormalized;
        this.phone = phone;
        this.passwordHash = passwordHash;
        this.pinHash = pinHash;
        this.role = role;
        this.status = status;
        this.countryCode = countryCode;
        this.kycStatus = kycStatus;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmailNormalized() {
        return emailNormalized;
    }

    public String getPhone() {
        return phone;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getPinHash() {
        return pinHash;
    }

    public boolean isFaceAutoApprovalEnabled() {
        return faceAutoApprovalEnabled;
    }

    public void setFaceAutoApprovalEnabled(boolean enabled) {
        this.faceAutoApprovalEnabled = enabled;
        this.updatedAt = Instant.now();
    }

    public UserRole getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public String getCountryCode() {
        return countryCode;
    }

    public String getKycStatus() {
        return kycStatus;
    }

    public void setKycStatus(String kycStatus) {
        this.kycStatus = kycStatus;
        this.updatedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
