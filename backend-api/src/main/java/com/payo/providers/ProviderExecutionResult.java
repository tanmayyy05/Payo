package com.payo.providers;

import java.util.UUID;

public record ProviderExecutionResult(
        Outcome outcome,
        String providerCode,
        String providerReference,
        String message
) {
    public enum Outcome {
        SUCCEEDED,
        FAILED,
        PENDING_RECONCILIATION
    }
}
