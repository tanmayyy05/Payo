package com.payo.payments;

public enum PaymentRequestStatus {
    CREATED,
    VERIFYING,
    AWAITING_APPROVAL,
    PROCESSING,
    SUCCEEDED,
    FAILED,
    DECLINED,
    CANCELLED,
    EXPIRED,
    PENDING_RECONCILIATION;

    public boolean isTerminal() {
        return this == SUCCEEDED || this == FAILED || this == DECLINED || this == CANCELLED || this == EXPIRED;
    }

    public boolean isApprovable() {
        return this == CREATED || this == VERIFYING || this == AWAITING_APPROVAL;
    }
}
