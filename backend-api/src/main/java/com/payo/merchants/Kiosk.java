package com.payo.merchants;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "kiosks")
public class Kiosk {

    @Id
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "device_label", nullable = false, length = 120)
    private String deviceLabel;

    @Column(name = "device_code", nullable = false, unique = true, length = 60)
    private String deviceCode;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Kiosk() {
    }

    public Kiosk(
            UUID id,
            UUID merchantId,
            String deviceLabel,
            String deviceCode,
            String status,
            Instant lastSeenAt,
            Instant createdAt
    ) {
        this.id = id;
        this.merchantId = merchantId;
        this.deviceLabel = deviceLabel;
        this.deviceCode = deviceCode;
        this.status = status;
        this.lastSeenAt = lastSeenAt;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getMerchantId() {
        return merchantId;
    }

    public String getDeviceLabel() {
        return deviceLabel;
    }

    public String getDeviceCode() {
        return deviceCode;
    }

    public String getStatus() {
        return status;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
