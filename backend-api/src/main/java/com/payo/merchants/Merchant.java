package com.payo.merchants;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "merchants")
public class Merchant {

    @Id
    private UUID id;

    @Column(name = "public_id", nullable = false, unique = true, length = 40)
    private String publicId;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "business_name", nullable = false, length = 200)
    private String businessName;

    @Column(name = "legal_name", length = 200)
    private String legalName;

    @Column(name = "category_code", nullable = false, length = 50)
    private String categoryCode;

    @Column(name = "kyb_status", nullable = false, length = 30)
    private String kybStatus;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Merchant() {
    }

    public Merchant(
            UUID id,
            String publicId,
            UUID ownerUserId,
            String businessName,
            String legalName,
            String categoryCode,
            String kybStatus,
            String status,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.publicId = publicId;
        this.ownerUserId = ownerUserId;
        this.businessName = businessName;
        this.legalName = legalName;
        this.categoryCode = categoryCode;
        this.kybStatus = kybStatus;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getBusinessName() {
        return businessName;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public String getKybStatus() {
        return kybStatus;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
