# Payo — Database Design (PostgreSQL 18 + Flyway)

## Design Principles
- **Engine**: PostgreSQL 18 with versioned, repeatable Flyway migrations (`backend-api/src/main/resources/db/migration`).
- **Monetary Precision**: All amounts are stored as **`BIGINT` integer minor units** (e.g., `18000` = `INR 180.00` in paise) paired with an explicit `CHAR(3)` ISO currency code (`INR` default). No floating-point types.
- **Double-Entry Ledger**: Balances are backed by immutable, append-only `ledger_entries` (`DEBIT` / `CREDIT`). Every `ledger_transaction` must sum to zero (`SUM(CREDIT) == SUM(DEBIT)`). Refunds and reversals create compensating transactions; posted history is never mutated.
- **Concurrency & Idempotency**:
  - `accounts` maintains a materialized `balance_minor` guarded by `CHECK (balance_minor >= 0)` (for customer/asset accounts) and pessimistic row-level locking (`SELECT ... FOR UPDATE`) during ledger posting.
  - `transactions` enforces `UNIQUE (payment_request_id)` and `UNIQUE (idempotency_key)` so retries or concurrent approvals can never double-debit.
- **Biometric Isolation (Phase 3)**: Raw images/video are never stored by default. Protected templates and consents live in isolated tables blocked from merchant and admin queries.

## Phase 1 Tables (`V1__init_payo_core.sql`)
1. `users` — Core identity (`id UUID`, normalized `email`, `password_hash`, `role`, `status`, `full_name`, `phone`, `country_code`).
2. `merchants` — Merchant business entity (`id UUID`, `owner_user_id`, `business_name`, `legal_name`, `status`, `kyb_status`).
3. `kiosks` — Registered merchant checkout terminals (`id UUID`, `merchant_id`, `device_label`, `status`, `last_seen_at`).
4. `accounts` — Double-entry ledger accounts (`id UUID`, `owner_type`: `CUSTOMER`/`MERCHANT`/`SYSTEM`, `owner_id`, `account_kind`: `AVAILABLE`/`CLEARING`/`SETTLEMENT`, `currency`, `balance_minor`, `allow_negative`, `status`).
5. `ledger_transactions` — Immutable journal headers (`id UUID`, `transaction_type`: `PAYMENT`/`REFUND`/`TOPUP`/`REVERSAL`, `reference_type`, `reference_id`, `currency`, `created_at`).
6. `ledger_entries` — Append-only debit/credit lines (`id UUID`, `ledger_transaction_id`, `account_id`, `entry_type`: `DEBIT`/`CREDIT`, `amount_minor > 0`, `currency`, `created_at`).
7. `payment_requests` — Canonical expiring bills (`id UUID`, `merchant_id`, `kiosk_id`, `amount_minor > 0`, `currency`, `description`, `status`, `verification_method`, `expires_at`, `created_at`, `updated_at`).
8. `payment_approvals` — Explicit customer approval/decline record bound to `request_id` and `customer_user_id` (`auth_method`: `PASSWORD_SESSION`/`PIN_FALLBACK`/`FACE_PLUS_APP`).
9. `transactions` — Authoritative payment execution record (`id UUID`, `payment_request_id UNIQUE`, `customer_user_id`, `merchant_id`, `amount_minor`, `currency`, `provider_code`, `provider_reference`, `idempotency_key UNIQUE`, `status`, `ledger_transaction_id`, `created_at`).
10. `refunds` — Compensating refund records (`id UUID`, `transaction_id`, `merchant_id`, `amount_minor > 0`, `currency`, `reason`, `idempotency_key UNIQUE`, `status`, `ledger_transaction_id`, `created_at`).
11. `webhook_endpoints` & `webhook_deliveries` — Merchant webhook URLs, HMAC secret hash/key ref, delivery attempts, and signed payloads.
12. `audit_events` — Append-only security & operational audit trail (no passwords, tokens, raw frames, or biometric templates).
