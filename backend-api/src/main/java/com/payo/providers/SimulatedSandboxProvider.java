package com.payo.providers;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.UUID;

/**
 * Simulated sandbox provider. Never touches external bank/NPCI/card infrastructure.
 * Descriptions containing "[SIMULATE_TIMEOUT]" or "[SIMULATE_FAIL]" deterministically exercise
 * PENDING_RECONCILIATION and FAILED provider branches for negative testing.
 */
@Component
@Primary
public class SimulatedSandboxProvider implements PaymentProviderAdapter {

    @Override
    public String providerCode() {
        return "SIMULATED_SANDBOX_WALLET";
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
        String upperDesc = description == null ? "" : description.toUpperCase(Locale.ROOT);
        String ref = "SIM-" + paymentRequestId.toString().substring(0, 8).toUpperCase(Locale.ROOT);

        if (upperDesc.contains("[SIMULATE_TIMEOUT]")) {
            return new ProviderExecutionResult(
                    ProviderExecutionResult.Outcome.PENDING_RECONCILIATION,
                    providerCode(),
                    ref,
                    "Simulated provider timeout; outcome requires reconciliation"
            );
        }
        if (upperDesc.contains("[SIMULATE_FAIL]")) {
            return new ProviderExecutionResult(
                    ProviderExecutionResult.Outcome.FAILED,
                    providerCode(),
                    ref,
                    "Simulated provider declined transaction"
            );
        }

        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                ref,
                "Simulated sandbox payment authorized"
        );
    }

    @Override
    public ProviderExecutionResult executeRefund(
            UUID transactionId,
            long amountMinor,
            String currency,
            String reason
    ) {
        String ref = "SIM-RF-" + transactionId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        return new ProviderExecutionResult(
                ProviderExecutionResult.Outcome.SUCCEEDED,
                providerCode(),
                ref,
                "Simulated sandbox refund accepted"
        );
    }
}
