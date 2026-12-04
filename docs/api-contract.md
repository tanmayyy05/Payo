# Payo — API Contract (Phase 1 Sandbox MVP)

Base path: `/api/v1` · Interactive OpenAPI / Swagger UI: `/swagger-ui/index.html`

## Authentication & Identity
- `POST /api/v1/auth/register` — Register `CUSTOMER` or `MERCHANT` account (creates initial simulated wallet / merchant clearing account).
- `POST /api/v1/auth/login` — Authenticate and receive JWT access token + user/role summary.
- `GET /api/v1/auth/me` — Retrieve authenticated profile.

## Customer Wallet & Approvals
- `GET /api/v1/wallet` — Read authenticated customer's simulated account balance and currency.
- `POST /api/v1/wallet/sandbox-topup` — Credit simulated sandbox test funds (non-production only; recorded via double-entry `SYSTEM_FAUCET -> CUSTOMER` ledger entries).
- `GET /api/v1/wallet/transactions` — Paginated customer transaction history.
- `GET /api/v1/payment-requests/pending` — List active expiring payment requests targeted to or discoverable by the customer in sandbox mode.
- `POST /api/v1/payment-requests/{id}/approve` — Explicitly approve canonical request (requires `Idempotency-Key` header and `approvalMethod`).
- `POST /api/v1/payment-requests/{id}/decline` — Explicitly decline a request.

## Merchant & Kiosk
- `GET /api/v1/merchant/profile` — Read merchant profile, kiosks, and simulated settlement balance.
- `POST /api/v1/merchant/kiosks` — Register a kiosk terminal for the merchant.
- `POST /api/v1/merchant/payment-requests` — Create an expiring, amount-bound payment request (`amountMinor`, `currency`, `description`, optional `kioskId`).
- `GET /api/v1/merchant/payment-requests` — List merchant's own payment requests.
- `GET /api/v1/merchant/transactions` — List merchant's own transactions.
- `POST /api/v1/merchant/transactions/{id}/refund` — Issue full or partial compensating refund (requires `Idempotency-Key`).
- `POST /api/v1/merchant/webhooks` / `GET /api/v1/merchant/webhooks` — Register/list webhook endpoints and inspect signed delivery logs.

## Shared Canonical Read & Admin
- `GET /api/v1/payment-requests/{id}` — Read canonical request state (authorized merchant owner or customer).
- `GET /api/v1/transactions/{id}` — Read authoritative receipt & ledger reference (authorized customer/merchant/admin).
- `GET /api/v1/admin/overview` — Platform stats, merchant/user status, ledger zero-sum reconciliation check.
- `GET /api/v1/admin/audit-events` — Paginated audit event log.
- `PATCH /api/v1/admin/users/{id}/status` — Suspend/activate test accounts (logged to `audit_events`).
