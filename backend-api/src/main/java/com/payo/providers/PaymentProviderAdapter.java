package com.payo.providers;

import java.util.UUID;

/**
 * Service Provider Interface (SPI) for payment rails.
 * Phase 1 implements only SimulatedSandboxProvider; live rails stay disabled by default.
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
}
