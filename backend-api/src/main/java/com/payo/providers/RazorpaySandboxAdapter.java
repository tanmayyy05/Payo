package com.payo.providers;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.UUID;

/**
 * Simulated Payment Aggregator (Razorpay-compatible shape) sandbox adapter.
 * Keeps PCI-DSS card data out of Payo servers (hosted/tokenized model only).
 */
@Component
public class RazorpaySandboxAdapter implements PaymentProviderAdapter {

    @Override
    public String providerCode() {
        return "RAZORPAY_SANDBOX_ADAPTER";
    }

    @Override
    public boolean isLive() {
        return false;
    }

    @Override
    public ProviderExecutionResult executePayment(
            UUID paymentRequestId,
            UUID customerUserId,
            UUID merchantId,
            long amountMinor,
            String currency,
            String description
    ) {
        String upper = description == null ? "" : description.toUpperCase(Locale.ROOT);
        String ref = "RZP-SBX-" + paymentRequestId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        if (upper.contains("[SIMULATE_TIMEOUT]")) {
            return new ProviderExecutionResult(
                    ProviderExecutionResult.Outcome.PENDING_RECONCILIATION,
                    providerCode(),
                    ref,
                    "Payment aggregator order timed out; awaiting webhook/reconciliation"
            );
        }
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                ref,
                "Simulated PA sandbox capture succeeded (no raw card PAN touched)"
        );
    }

    @Override
    public ProviderExecutionResult executeRefund(UUID transactionId, long amountMinor, String currency, String reason) {
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                "RZP-RF-" + transactionId.toString().substring(0, 8).toUpperCase(Locale.ROOT),
                "Simulated PA sandbox refund accepted"
        );
    }
}
