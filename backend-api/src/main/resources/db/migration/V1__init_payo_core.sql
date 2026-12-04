-- Payo Phase 1 Core Schema (PostgreSQL 18 / SQL-standard compatible)
-- Monetary values are stored strictly in integer minor units (e.g., INR paise) with explicit CHAR(3) currency.

CREATE TABLE users (
    id UUID PRIMARY KEY,
    public_id VARCHAR(40) NOT NULL UNIQUE,
    full_name VARCHAR(150) NOT NULL,
    email_normalized VARCHAR(254) NOT NULL UNIQUE,
    phone VARCHAR(30) UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    pin_hash VARCHAR(255),
    role VARCHAR(30) NOT NULL CHECK (role IN ('CUSTOMER', 'MERCHANT', 'ADMIN')),
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    country_code VARCHAR(2) NOT NULL DEFAULT 'IN',
    kyc_status VARCHAR(30) NOT NULL DEFAULT 'SANDBOX_UNVERIFIED',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE merchants (
    id UUID PRIMARY KEY,
    public_id VARCHAR(40) NOT NULL UNIQUE,
    owner_user_id UUID NOT NULL REFERENCES users(id),
    business_name VARCHAR(200) NOT NULL,
    legal_name VARCHAR(200),
    category_code VARCHAR(50) NOT NULL DEFAULT 'RETAIL',
    kyb_status VARCHAR(30) NOT NULL DEFAULT 'SANDBOX_PENDING',
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE kiosks (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    device_label VARCHAR(120) NOT NULL,
    device_code VARCHAR(60) NOT NULL UNIQUE,
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    last_seen_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    owner_type VARCHAR(30) NOT NULL CHECK (owner_type IN ('CUSTOMER', 'MERCHANT', 'SYSTEM')),
    owner_id UUID NOT NULL,
    account_kind VARCHAR(30) NOT NULL CHECK (account_kind IN ('AVAILABLE', 'SETTLEMENT', 'SANDBOX_FAUCET')),
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    balance_minor BIGINT NOT NULL,
    allow_negative BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'FROZEN')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_accounts_non_negative CHECK (allow_negative = TRUE OR balance_minor >= 0),
    CONSTRAINT uq_account_owner_kind_currency UNIQUE (owner_type, owner_id, account_kind, currency)
);

CREATE TABLE ledger_transactions (
    id UUID PRIMARY KEY,
    reference_code VARCHAR(60) NOT NULL UNIQUE,
    transaction_type VARCHAR(30) NOT NULL CHECK (transaction_type IN ('PAYMENT', 'REFUND', 'SANDBOX_TOPUP', 'REVERSAL')),
    reference_type VARCHAR(40) NOT NULL,
    reference_id UUID NOT NULL,
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    description VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    ledger_transaction_id UUID NOT NULL REFERENCES ledger_transactions(id),
    account_id UUID NOT NULL REFERENCES accounts(id),
    entry_type VARCHAR(10) NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_ledger_entries_tx ON ledger_entries(ledger_transaction_id);
CREATE INDEX idx_ledger_entries_account ON ledger_entries(account_id, created_at DESC);

CREATE TABLE payment_requests (
    id UUID PRIMARY KEY,
    public_id VARCHAR(40) NOT NULL UNIQUE,
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    kiosk_id UUID REFERENCES kiosks(id),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    description VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN (
        'CREATED',
        'VERIFYING',
        'AWAITING_APPROVAL',
        'PROCESSING',
        'SUCCEEDED',
        'FAILED',
        'DECLINED',
        'CANCELLED',
        'EXPIRED',
        'PENDING_RECONCILIATION'
    )),
    verification_mode VARCHAR(30) NOT NULL DEFAULT 'NON_FACE_FALLBACK',
    candidate_customer_user_id UUID REFERENCES users(id),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_payment_requests_merchant ON payment_requests(merchant_id, created_at DESC);
CREATE INDEX idx_payment_requests_status_expiry ON payment_requests(status, expires_at);

CREATE TABLE payment_approvals (
    id UUID PRIMARY KEY,
    payment_request_id UUID NOT NULL REFERENCES payment_requests(id),
    customer_user_id UUID NOT NULL REFERENCES users(id),
    decision VARCHAR(20) NOT NULL CHECK (decision IN ('APPROVED', 'DECLINED')),
    approval_method VARCHAR(30) NOT NULL CHECK (approval_method IN ('APP_SESSION', 'PIN_FALLBACK', 'PASSKEY_FALLBACK', 'FACE_PLUS_APP')),
    idempotency_key VARCHAR(120) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_approval_idempotency UNIQUE (customer_user_id, idempotency_key)
);

CREATE TABLE transactions (
    id UUID PRIMARY KEY,
    reference_code VARCHAR(60) NOT NULL UNIQUE,
    payment_request_id UUID NOT NULL UNIQUE REFERENCES payment_requests(id),
    customer_user_id UUID NOT NULL REFERENCES users(id),
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    provider_code VARCHAR(50) NOT NULL,
    provider_reference VARCHAR(120),
    idempotency_key VARCHAR(120) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('SUCCEEDED', 'FAILED', 'PENDING_RECONCILIATION', 'REFUNDED', 'PARTIALLY_REFUNDED')),
    refunded_minor BIGINT NOT NULL DEFAULT 0 CHECK (refunded_minor >= 0 AND refunded_minor <= amount_minor),
    ledger_transaction_id UUID REFERENCES ledger_transactions(id),
    failure_reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_tx_customer_idempotency UNIQUE (customer_user_id, idempotency_key)
);

CREATE INDEX idx_transactions_customer ON transactions(customer_user_id, created_at DESC);
CREATE INDEX idx_transactions_merchant ON transactions(merchant_id, created_at DESC);

CREATE TABLE refunds (
    id UUID PRIMARY KEY,
    reference_code VARCHAR(60) NOT NULL UNIQUE,
    transaction_id UUID NOT NULL REFERENCES transactions(id),
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL CHECK (LENGTH(currency) = 3),
    reason VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('SUCCEEDED', 'FAILED')),
    ledger_transaction_id UUID REFERENCES ledger_transactions(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_refund_merchant_idempotency UNIQUE (merchant_id, idempotency_key)
);

CREATE TABLE webhook_endpoints (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    target_url VARCHAR(500) NOT NULL,
    signing_secret VARCHAR(120) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE webhook_deliveries (
    id UUID PRIMARY KEY,
    webhook_endpoint_id UUID NOT NULL REFERENCES webhook_endpoints(id),
    event_type VARCHAR(60) NOT NULL,
    payload_json TEXT NOT NULL,
    signature_header VARCHAR(128) NOT NULL,
    delivery_status VARCHAR(30) NOT NULL CHECK (delivery_status IN ('SIMULATED_DELIVERED', 'PENDING', 'FAILED')),
    attempt_count INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE audit_events (
    id UUID PRIMARY KEY,
    actor_user_id UUID,
    actor_role VARCHAR(30),
    event_type VARCHAR(80) NOT NULL,
    target_type VARCHAR(50) NOT NULL,
    target_id VARCHAR(80),
    outcome VARCHAR(30) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_audit_events_created ON audit_events(created_at DESC);
