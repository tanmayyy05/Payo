package com.payo.disputes;

public enum DisputeStatus {
    OPEN,
    MERCHANT_RESPONDED,
    UNDER_REVIEW,
    RESOLVED_REFUNDED,
    RESOLVED_UPHELD,
    CLOSED;

    public boolean isTerminal() {
        return this == RESOLVED_REFUNDED || this == RESOLVED_UPHELD || this == CLOSED;
    }
}
