package com.payo.disputes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dispute_messages")
public class DisputeMessage {

    @Id
    private UUID id;

    @Column(name = "dispute_id", nullable = false)
    private UUID disputeId;

    @Column(name = "sender_user_id", nullable = false)
    private UUID senderUserId;

    @Column(name = "sender_role", nullable = false, length = 30)
    private String senderRole;

    @Column(nullable = false, length = 1000)
    private String message;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DisputeMessage() {
    }

    public DisputeMessage(UUID id, UUID disputeId, UUID senderUserId, String senderRole, String message, Instant createdAt) {
        this.id = id;
        this.disputeId = disputeId;
        this.senderUserId = senderUserId;
        this.senderRole = senderRole;
        this.message = message;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getDisputeId() {
        return disputeId;
    }

    public UUID getSenderUserId() {
        return senderUserId;
    }

    public String getSenderRole() {
        return senderRole;
    }

    public String getMessage() {
        return message;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
