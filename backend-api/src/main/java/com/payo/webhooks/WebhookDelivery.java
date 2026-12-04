package com.payo.webhooks;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_deliveries")
public class WebhookDelivery {

    @Id
    private UUID id;

    @Column(name = "webhook_endpoint_id", nullable = false)
    private UUID webhookEndpointId;

    @Column(name = "event_type", nullable = false, length = 60)
    private String eventType;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "signature_header", nullable = false, length = 128)
    private String signatureHeader;

    @Column(name = "delivery_status", nullable = false, length = 30)
    private String deliveryStatus;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected WebhookDelivery() {
    }

    public WebhookDelivery(
            UUID id,
            UUID webhookEndpointId,
            String eventType,
            String payloadJson,
            String signatureHeader,
            String deliveryStatus,
            int attemptCount,
            Instant createdAt
    ) {
        this.id = id;
        this.webhookEndpointId = webhookEndpointId;
        this.eventType = eventType;
        this.payloadJson = payloadJson;
        this.signatureHeader = signatureHeader;
        this.deliveryStatus = deliveryStatus;
        this.attemptCount = attemptCount;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getWebhookEndpointId() {
        return webhookEndpointId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public String getSignatureHeader() {
        return signatureHeader;
    }

    public String getDeliveryStatus() {
        return deliveryStatus;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
