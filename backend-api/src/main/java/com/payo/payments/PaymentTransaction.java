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
@Table(name = "transactions")
public class PaymentTransaction {

    @Id
    private UUID id;

    @Column(name = "reference_code", nullable = false, unique = true, length = 60)
    private String referenceCode;

    @Column(name = "payment_request_id", nullable = false, unique = true)
    private UUID paymentRequestId;

    @Column(name = "customer_user_id", nullable = false)
    private UUID customerUserId;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "provider_reference", length = 120)
    private String providerReference;

    @Column(name = "idempotency_key", nullable = false, length = 120)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TransactionStatus status;

    @Column(name = "refunded_minor", nullable = false)
    private long refundedMinor;

    @Column(name = "ledger_transaction_id")
    private UUID ledgerTransactionId;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentTransaction() {
    }

    public PaymentTransaction(
            UUID id,
            String referenceCode,
            UUID paymentRequestId,
            UUID customerUserId,
            UUID merchantId,
            long amountMinor,
            String currency,
            String providerCode,
            String providerReference,
            String idempotencyKey,
            TransactionStatus status,
            long refundedMinor,
            UUID ledgerTransactionId,
            String failureReason,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.referenceCode = referenceCode;
        this.paymentRequestId = paymentRequestId;
        this.customerUserId = customerUserId;
        this.merchantId = merchantId;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.providerCode = providerCode;
        this.providerReference = providerReference;
        this.idempotencyKey = idempotencyKey;
        this.status = status;
        this.refundedMinor = refundedMinor;
        this.ledgerTransactionId = ledgerTransactionId;
        this.failureReason = failureReason;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public UUID getPaymentRequestId() {
        return paymentRequestId;
    }

    public UUID getCustomerUserId() {
        return customerUserId;
    }

    public UUID getMerchantId() {
        return merchantId;
    }

    public long getAmountMinor() {
        return amountMinor;
    }

    public String getCurrency() {
        return currency;
    }

    public String getProviderCode() {
        return providerCode;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public long getRefundedMinor() {
        return refundedMinor;
    }

    public UUID getLedgerTransactionId() {
        return ledgerTransactionId;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void applyRefund(long refundAmountMinor) {
        long nextRefunded = Math.addExact(this.refundedMinor, refundAmountMinor);
        if (nextRefunded > this.amountMinor) {
            throw new IllegalStateException("Refund exceeds original transaction amount");
        }
        this.refundedMinor = nextRefunded;
        this.status = nextRefunded == this.amountMinor
                ? TransactionStatus.REFUNDED
                : TransactionStatus.PARTIALLY_REFUNDED;
        this.updatedAt = Instant.now();
    }

    public void markReconciled(TransactionStatus finalStatus, UUID ledgerTxId, String reason) {
        this.status = finalStatus;
        this.ledgerTransactionId = ledgerTxId;
        this.failureReason = reason;
        this.updatedAt = Instant.now();
    }
}
