# Payo — Phase 1 Sandbox MVP Setup & Verification Record

## 1. Setup Instructions
1. **Configure Environment**:
   Copy `.env.example` to `.env` (`.env` is gitignored; never commit real secrets).
2. **Start PostgreSQL 18**:
   ```powershell
   docker compose --env-file .env -f infra/docker-compose.yml up -d
   ```
3. **Run Backend API (`backend-api`)**:
   ```powershell
   cd backend-api
   mvn spring-boot:run
   ```
   - Flyway automatically applies `src/main/resources/db/migration/V1__init_payo_core.sql` on startup.
   - Swagger UI / OpenAPI: `http://localhost:8080/swagger-ui.html` (OpenAPI JSON: `/v3/api-docs`).
   - Seeded sandbox demo accounts (when `PAYO_SEED_ENABLED=true`):
     - Customer: `customer@payo.sandbox` / `PayoDemo@123` (fallback PIN `1234`, seeded simulated balance `INR 2,500.00`)
     - Merchant: `merchant@payo.sandbox` / `PayoDemo@123` (`Cafe Demo`, kiosk `KSK-CAFE01`)
     - Admin: `admin@payo.sandbox` / `PayoAdmin@123`
4. **Run Kiosk & Sandbox Portal (`kiosk-web`)**:
   ```powershell
   cd kiosk-web
   npm install
   npm run dev
   ```
   - Open `http://localhost:5173`.

## 2. Environment Variables (`.env.example`)
- `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`
- `SERVER_PORT`, `SPRING_PROFILES_ACTIVE`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
- `PAYO_JWT_SECRET` (must be >= 32 bytes), `PAYO_JWT_EXPIRATION_SECONDS`
- `PAYO_LIVE_MODE_ENABLED=false` (startup fails if set to `true` in Phase 1)
- `PAYO_COUNTRY=IN`, `PAYO_DEFAULT_CURRENCY=INR`, `PAYO_PAYMENT_REQUEST_TTL_SECONDS=180`
- `VITE_API_BASE_URL=http://localhost:8080`

## 3. Verification Executed After Final Code Edits
- **Backend (`mvn -o -f backend-api/pom.xml test`)**:
  - `ConcurrencyAndLedgerTest`: `1` passed, `0` failed — verified two concurrent payment approvals exceeding balance allow only 1 success, prevent negative balance, and keep ledger zero-sum balanced.
  - `PaymentFlowIntegrationTest`: `2` passed, `0` failed — verified registration/login, sandbox top-up, expiring request creation, wrong-PIN rejection, explicit PIN fallback approval, idempotency replay, double-entry balances, HMAC-signed webhook delivery log, partial refund, insufficient funds, customer decline, expired request rejection, `[SIMULATE_TIMEOUT]` `PENDING_RECONCILIATION` + admin reconciliation, cross-merchant access denial, and role enforcement.
  - *Scope Note*: Backend tests ran against Flyway + H2 (`MODE=PostgreSQL`) in the `test` profile; live PostgreSQL 18 container execution via Docker Compose should be run in the local environment when Docker Desktop is active.
- **Frontend (`kiosk-web`)**:
  - `npm --prefix kiosk-web run build`: `tsc -b && vite build` passed cleanly (`vite v8.4.1`).
  - `npm --prefix kiosk-web run test`: `3 passed (3)` in `src/tests/CameraAdapterAndAuth.test.tsx` (`FakeCameraAdapter` state transitions/fault recovery, `formatMoney` paise formatting, `AuthPage` render).

## 4. Implemented vs. Simulated & Known Gaps
- **Implemented**: Auth/JWT/RBAC, Flyway schema, double-entry ledger with row locks + atomic conditional debit/credit, expiring payment requests, idempotency keys, compensating refunds, HMAC-SHA256 webhook signing, audit events, admin account status & reconciliation controls, `FakeCameraAdapter` boundary.
- **Simulated**: Wallet funds (`SANDBOX_FAUCET`), payment rail execution (`SimulatedSandboxProvider`), webhook HTTP delivery (stored locally in `webhook_deliveries`), camera frame capture, KYC/KYB status fields.
- **Next Phases**: Phase 2 (`customer-mobile` React Native `0.87.x`), Phase 3 (`face-service` Python + OpenCV + evaluated face/liveness model after consent & retention lock-in), Phase 4 (external sandbox provider adapters & formal compliance reviews).
