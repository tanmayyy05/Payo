# Payo — Phase 4 Operations, Provider SPI, Disputes, KYC & Hardening

> **Compliance & Operating Boundary**: Live payment rails (`PAYO_LIVE_MODE_ENABLED=false`), real bank settlement, and live UIDAI/CKYC connectivity remain **disabled by default**. External provider adapters (`UPI_SANDBOX_ADAPTER`, `RAZORPAY_SANDBOX_ADAPTER`) operate strictly as offline sandbox simulations until user-supplied sandbox credentials and legal/security sign-offs are completed.

## 1. Database Migration (`V3__disputes_kyc_and_reconciliation.sql`)
- `disputes` & `dispute_messages`: Tracks customer-initiated disputes, merchant responses, and ops resolutions (`RESOLVED_REFUNDED` triggers balanced `REVERSAL` double-entry ledger postings).
- `kyc_verifications`: Stores masked document references (`XXXX-XXXX-9012`) and provider verification tokens—**never** raw Aadhaar or PAN numbers.
- `provider_reconciliation_runs`: Records reconciliation checks across `PENDING_RECONCILIATION` transactions and verifies the global zero-sum ledger invariant.
- `payment_requests.preferred_provider_code`: Binds each bill to a registered sandbox provider adapter.

## 2. New APIs & Security Controls
- **Provider Registry**:
  - `GET /api/v1/providers` — Lists registered sandbox provider adapters (`SIMULATED_SANDBOX_WALLET`, `UPI_SANDBOX_ADAPTER`, `RAZORPAY_SANDBOX_ADAPTER`).
  - `ProviderRegistry` blocks any adapter where `isLive() == true` when `PAYO_LIVE_MODE_ENABLED=false`.
- **Dispute Workflow**:
  - `POST /api/v1/disputes` (`CUSTOMER`) — Raise dispute against settled own transaction.
  - `GET /api/v1/disputes`, `GET /api/v1/disputes/{id}`, `POST /api/v1/disputes/{id}/messages` — Scoped strictly to involved customer, merchant, or admin.
  - `POST /api/v1/admin/disputes/{id}/resolve` (`ADMIN`) — Uphold merchant or resolve with compensating double-entry refund reversal.
- **Reconciliation**:
  - `POST /api/v1/admin/reconciliation/run` & `GET /api/v1/admin/reconciliation/runs` (`ADMIN`) — Queries originating adapter `queryStatus`, settles `PENDING_RECONCILIATION` transactions, and verifies zero-sum ledger balance.
- **Masked Sandbox KYC**:
  - `GET /api/v1/kyc/status`, `POST /api/v1/kyc/sandbox-verify` — Simulates Aadhaar OTP (`123456`) or PAN check without retaining raw national IDs.
- **Rate Limiting**:
  - `RateLimitFilter` enforces per-IP sliding-window limits (`payo.rate-limit.max-requests-per-minute`, default `120`) on `/api/v1/auth/*`, `/approve`, and `/verification`, returning `429 RATE_LIMIT_EXCEEDED`.

## 3. Implemented vs. Simulated Matrix (Phase 4)
| Capability | Status | Notes |
| :--- | :--- | :--- |
| Multi-provider SPI & live-mode guardrail | **Implemented** | `ProviderRegistry` + `SIMULATED_SANDBOX_WALLET`, `UPI_SANDBOX_ADAPTER`, `RAZORPAY_SANDBOX_ADAPTER`. |
| External Provider Network Calls | **Simulated** | Offline sandbox behavior until user supplies sandbox API keys/merchant secrets. |
| Disputes, Threading & Ledger Reversal | **Implemented** | Balanced `REVERSAL` ledger entries + role-scoped messaging. |
| Reconciliation Engine & Audit Runs | **Implemented** | Resolves `PENDING_RECONCILIATION` and records `provider_reconciliation_runs`. |
| Masked KYC Verification | **Simulated** | Never stores raw Aadhaar/PAN; requires licensed KUA/ASA/KYC provider for production. |
| Per-IP Rate Limiter | **Implemented (In-Memory)** | Replace with Redis/API-gateway rate limiting for multi-instance production clusters. |
