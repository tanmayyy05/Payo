# Payo — System Architecture (Phase 1 Sandbox MVP)

## Logical Architecture
Payo uses a **modular monolith** (`backend-api`) for core payments, ledger, and identity/merchant orchestration, paired with a React/Vite web client (`kiosk-web`) and PostgreSQL 18. The React Native mobile client (`customer-mobile`) and isolated Python CV service (`face-service`) plug into well-defined API boundaries in Phases 2 and 3.

```text
+---------------------------+        +---------------------------+
|   kiosk-web (React 19)    |        |  customer-mobile (Phase 2)|
|  - Merchant Kiosk         |        |  - Wallet & History       |
|  - CameraAdapter (Fake/Web)|       |  - Explicit Approval      |
|  - Customer Sandbox UI    |        |  - Non-Face Fallback      |
|  - Admin Audit Portal     |        +-------------+-------------+
+-------------+-------------+                      |
              | HTTPS / REST (JWT + Idempotency)   |
              +------------------+-----------------+
                                 |
                                 v
                +--------------------------------+
                |  backend-api (Spring Boot 4.1) |
                |  - Auth & RBAC                 |
                |  - Merchants & Kiosks          |
                |  - Payment Request State Machine|
                |  - Double-Entry Ledger (ACID)  |
                |  - PaymentProviderAdapter SPI  |
                |  - Refunds & Signed Webhooks   |
                |  - Audit Events                |
                +--------+---------------+-------+
                         |               |
        JDBC / Flyway    |               | (Phase 3 internal HTTP)
                         v               v
                +---------------+   +-----------------------------+
                | PostgreSQL 18 |   | face-service (Phase 3)      |
                | ACID Ledger   |   | Python + FastAPI + OpenCV   |
                +---------------+   | (Detection/Liveness/Match)  |
                                    +-----------------------------+
```

## Core Boundaries
1. **Face Match != Payment Authorization**: Biometric signals (added in Phase 3) only identify a candidate customer for a specific `payment_request_id`. The customer must explicitly approve the canonical `(merchant, amount, currency, expiry)` or use a non-face fallback (PIN/passkey/QR/in-app approval).
2. **Backend is Source of Truth**: Clients never calculate authoritative balances, override amounts, or invent final transaction statuses.
3. **Provider SPI (`PaymentProviderAdapter`)**: Phase 1 ships `SimulatedSandboxProvider` (`PAYO_LIVE_MODE_ENABLED=false`). External RBI-regulated/approved providers plug in only through sandbox adapters first.
4. **Replaceable `CameraAdapter`**: Kiosk camera access sits behind a TypeScript adapter interface (`FakeCameraAdapter` in Phase 1; browser `MediaDevices.getUserMedia` / custom USB hardware adapters later).
