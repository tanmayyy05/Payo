-- Payo Phase 4 Operations: Disputes, Masked KYC Audit, and Provider Reconciliation Runs

CREATE TABLE disputes (
    id UUID PRIMARY KEY,
    reference_code VARCHAR(60) NOT NULL UNIQUE,
    transaction_id UUID NOT NULL REFERENCES transactions(id),
    customer_user_id UUID NOT NULL REFERENCES users(id),
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    reason_code VARCHAR(50) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    status VARCHAR(30) NOT NULL CHECK (status IN (
        'OPEN',
        'MERCHANT_RESPONDED',
        'UNDER_REVIEW',
        'RESOLVED_REFUNDED',
        'RESOLVED_UPHELD',
        'CLOSED'
    )),
    resolution_notes VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_disputes_customer ON disputes(customer_user_id, created_at DESC);
CREATE INDEX idx_disputes_merchant ON disputes(merchant_id, created_at DESC);
CREATE INDEX idx_disputes_status ON disputes(status, created_at DESC);

CREATE TABLE dispute_messages (
    id UUID PRIMARY KEY,
    dispute_id UUID NOT NULL REFERENCES disputes(id),
    sender_user_id UUID NOT NULL REFERENCES users(id),
    sender_role VARCHAR(30) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_dispute_messages_dispute ON dispute_messages(dispute_id, created_at ASC);

CREATE TABLE kyc_verifications (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    provider_code VARCHAR(50) NOT NULL,
    verification_type VARCHAR(40) NOT NULL,
    masked_reference VARCHAR(40) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('INITIATED', 'VERIFIED', 'REJECTED')),
    provider_reference VARCHAR(120) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_kyc_verifications_user ON kyc_verifications(user_id, created_at DESC);

CREATE TABLE provider_reconciliation_runs (
    id UUID PRIMARY KEY,
    provider_code VARCHAR(50) NOT NULL,
    checked_count INT NOT NULL,
    reconciled_count INT NOT NULL,
    ledger_balanced BOOLEAN NOT NULL,
    summary VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

ALTER TABLE payment_requests
    ADD COLUMN preferred_provider_code VARCHAR(50) NOT NULL DEFAULT 'SIMULATED_SANDBOX_WALLET';
