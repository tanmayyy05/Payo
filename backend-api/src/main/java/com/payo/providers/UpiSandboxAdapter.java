package com.payo.providers;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.UUID;

/**
 * Simulated UPI PSP sandbox adapter (offline simulation until NPCI/sponsor-bank sandbox credentials are supplied).
 */
@Component
public class UpiSandboxAdapter implements PaymentProviderAdapter {

    @Override
    public String providerCode() {
        return "UPI_SANDBOX_ADAPTER";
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
        if (!"INR".equalsIgnoreCase(currency)) {
            return new ProviderExecutionResult(
                    ProviderExecutionResult.Outcome.FAILED,
                    providerCode(),
                    "UPI-ERR-" + paymentRequestId.toString().substring(0, 8).toUpperCase(Locale.ROOT),
                    "UPI sandbox supports INR only"
            );
        }
        String upper = description == null ? "" : description.toUpperCase(Locale.ROOT);
        String ref = "UPI-SBX-" + paymentRequestId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        if (upper.contains("[SIMULATE_TIMEOUT]")) {
            return new ProviderExecutionResult(
                    ProviderExecutionResult.Outcome.PENDING_RECONCILIATION,
                    providerCode(),
                    ref,
                    "UPI collect status pending PSP callback; reconciliation required"
            );
        }
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                ref,
                "Simulated UPI sandbox payment settled"
        );
    }

    @Override
    public ProviderExecutionResult executeRefund(UUID transactionId, long amountMinor, String currency, String reason) {
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                "UPI-RF-" + transactionId.toString().substring(0, 8).toUpperCase(Locale.ROOT),
                "Simulated UPI sandbox refund accepted"
        );
    }

    @Override
    public ProviderExecutionResult queryStatus(String providerReference, String description) {
        String upper = description == null ? "" : description.toUpperCase(Locale.ROOT);
        if (upper.contains("[RECONCILE_FAIL]")) {
            return new ProviderExecutionResult(
                    ProviderExecutionResult.Outcome.FAILED,
                    providerCode(),
                    providerReference,
                    "UPI PSP reconciliation confirmed failure"
            );
        }
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                providerReference,
                "UPI PSP reconciliation confirmed success"
        );
    }
}
