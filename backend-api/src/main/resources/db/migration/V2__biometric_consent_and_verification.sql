-- Payo Phase 3 Biometric Consent, Protected Templates, and Verification Sessions
-- Raw camera frames/video are NEVER stored in PostgreSQL by default.

CREATE TABLE biometric_enrollments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    consent_version VARCHAR(40) NOT NULL,
    consent_accepted BOOLEAN NOT NULL,
    protected_template TEXT,
    encryption_key_version VARCHAR(30) NOT NULL,
    model_version VARCHAR(60) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    enrolled_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_biometric_enrollments_user_status ON biometric_enrollments(user_id, status);

CREATE TABLE verification_sessions (
    id UUID PRIMARY KEY,
    payment_request_id UUID NOT NULL REFERENCES payment_requests(id),
    matched_user_id UUID REFERENCES users(id),
    result VARCHAR(30) NOT NULL CHECK (result IN ('MATCH', 'NO_MATCH', 'LIVENESS_FAILED', 'UNCERTAIN', 'SERVICE_UNAVAILABLE')),
    liveness_result VARCHAR(30) NOT NULL,
    model_version VARCHAR(60) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_verification_sessions_request ON verification_sessions(payment_request_id, created_at DESC);
