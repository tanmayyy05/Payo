# Payo — Security, Privacy & Compliance Boundaries

##Implemented Controls (Phase 1 Sandbox MVP)
- **Authentication & RBAC**: BCrypt password hashing, stateless HS256 JWT with expiration, strict `@PreAuthorize` / route-level role separation (`CUSTOMER`, `MERCHANT`, `ADMIN`), and server-side ownership checks on every merchant/customer resource.
- **Payment Integrity**:
  - Server owns `amount_minor`, `currency`, `merchant_id`, and `expires_at`.
  - Unique `idempotency_key` and unique `payment_request_id` on `transactions` prevent duplicate debits.
  - Row-level pessimistic locks (`FOR UPDATE`) + database `CHECK (balance_minor >= 0)` prevent concurrent overspend.
  - Double-entry ledger ensures every `PAYMENT`, `TOPUP`, and `REFUND` balances to zero (`DEBIT == CREDIT`).
- **Signed Webhooks**: Merchant webhook payloads are signed with HMAC-SHA256 (`X-Payo-Signature`, `X-Payo-Timestamp`) to allow verification and replay prevention.
- **Audit Hygiene**: Sensitive credentials, tokens, passwords, and future biometric templates are never written to `audit_events` or application logs.
- **Live-Mode Guardrail**: `PAYO_LIVE_MODE_ENABLED` defaults to `false`; startup fails or refuses live rails unless explicitly configured with approved provider adapters.

## Planned Controls (Phases 2–4)
- **Biometric Privacy (Phase 3 / DPDP Rules 2025 alignment)**: Explicit versioned consent before enrollment, no raw camera frame/video retention by default, encrypted biometric template storage isolated from merchant/admin UIs, instant revocation & deletion workflow, liveness checks, and non-face fallback.
- **Mobile Secure Storage (Phase 2)**: Platform Keychain/Keystore token storage (never plain AsyncStorage).
- **HTTPS, Rate Limiting & KMS**: TLS termination, distributed rate limiting on auth/approval endpoints, and KMS-managed keys for production deployments.
