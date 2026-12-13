package com.payo.payments;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    public record CreatePaymentRequest(
            @NotNull @Min(100) @Max(10_000_000) Long amountMinor,
            @Size(min = 3, max = 3) String currency,
            @NotBlank @Size(min = 2, max = 255) String description,
            UUID kioskId,
            VerificationMode verificationMode,
            @Size(max = 50) String providerCode
    ) {}

    public record ApprovePaymentRequest(
            @NotNull ApprovalMethod approvalMethod,
            String pin
    ) {}

    public record DeclinePaymentRequest(
            @Size(max = 255) String reason
    ) {}

    public record PaymentRequestView(
            UUID id,
            String publicId,
            UUID merchantId,
            String merchantPublicId,
            String merchantName,
            UUID kioskId,
            long amountMinor,
            String currency,
            String description,
            PaymentRequestStatus status,
            VerificationMode verificationMode,
            String preferredProviderCode,
            Instant expiresAt,
            Instant createdAt,
            UUID transactionId
    ) {}

    public record TransactionView(
            UUID id,
            String referenceCode,
            UUID paymentRequestId,
            UUID customerUserId,
            UUID merchantId,
            String merchantName,
            long amountMinor,
            long refundedMinor,
            String currency,
            String providerCode,
            String providerReference,
            TransactionStatus status,
            UUID ledgerTransactionId,
            String failureReason,
            Instant createdAt
    ) {}

    public record ReconcileRequest(
            @NotNull Boolean succeeded,
            @Size(max = 255) String reason
    ) {}
}
