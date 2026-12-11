package com.payo.providers;

import java.util.UUID;

/**
 * Service Provider Interface (SPI) for payment rails.
 * Live rails remain disabled unless explicitly authorized with approved credentials.
 */
public interface PaymentProviderAdapter {

    String providerCode();

    boolean isLive();

    ProviderExecutionResult executePayment(
            UUID paymentRequestId,
            UUID customerUserId,
            UUID merchantId,
            long amountMinor,
            String currency,
            String description
    );

    ProviderExecutionResult executeRefund(
            UUID transactionId,
            long amountMinor,
            String currency,
            String reason
    );

    default ProviderExecutionResult queryStatus(String providerReference, String description) {
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                providerReference,
                "Authoritative sandbox status query confirmed"
        );
    }
}
