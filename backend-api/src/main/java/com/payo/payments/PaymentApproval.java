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
@Table(name = "payment_approvals")
public class PaymentApproval {

    @Id
    private UUID id;

    @Column(name = "payment_request_id", nullable = false)
    private UUID paymentRequestId;

    @Column(name = "customer_user_id", nullable = false)
    private UUID customerUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ApprovalDecision decision;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_method", nullable = false, length = 30)
    private ApprovalMethod approvalMethod;

    @Column(name = "idempotency_key", nullable = false, length = 120)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PaymentApproval() {
    }

    public PaymentApproval(
            UUID id,
            UUID paymentRequestId,
            UUID customerUserId,
            ApprovalDecision decision,
            ApprovalMethod approvalMethod,
            String idempotencyKey,
            Instant createdAt
    ) {
        this.id = id;
        this.paymentRequestId = paymentRequestId;
        this.customerUserId = customerUserId;
        this.decision = decision;
        this.approvalMethod = approvalMethod;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPaymentRequestId() {
        return paymentRequestId;
    }

    public UUID getCustomerUserId() {
        return customerUserId;
    }

    public ApprovalDecision getDecision() {
        return decision;
    }

    public ApprovalMethod getApprovalMethod() {
        return approvalMethod;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
