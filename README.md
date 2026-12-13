# Payo — India-First Payment Platform (Sandbox MVP)

> **Status**: Phase 1 Sandbox MVP in active development.  
> **Important**: Payo is **not** licensed, certified, PCI-DSS assessed, or approved for live money movement, RBI Payment Aggregator operations, or production biometric processing. All wallet balances, KYC checks, and payment provider outcomes in this repository are **simulated sandbox implementations** (`PAYO_LIVE_MODE_ENABLED=false`).

## Product Direction & Superseded Documents
- **Current Target**: **Payo** — an India-first payment platform with customer, merchant, and operations flows, double-entry ledger accounting, provider adapters, and an **optional, opt-in face-based payment flow** (with mandatory non-face fallback).
- **Superseded Docs**: Older planning notes in `Documentations/Payo.docx` describe a palm-payment flow, MySQL 8, `DECIMAL(19,4)` amounts, and auto-debit on biometric scan. Those conflicting instructions are superseded by the face-payment direction, PostgreSQL 18 + integer minor units (`paise`), and the customer-controlled authorization boundary: face match alone is not authorization; opt-in auto-approval is limited to INR 5,000.

## Repository Structure
- `backend-api/` — Java 25 + Spring Boot 4.1.1 REST API, Flyway migrations, Spring Security (JWT + RBAC), double-entry ledger, payment state machine, simulated provider SPI, refunds, signed webhooks, audit logs.
- `kiosk-web/` — React 19 + TypeScript + Vite 8 web app with Merchant Kiosk (`CameraAdapter` abstraction), Customer Sandbox Wallet/Approval Console, Merchant Portal, and Admin Audit Portal.
- `infra/` — `docker-compose.yml` for local PostgreSQL 18.
- `docs/` — Version compatibility matrix, architecture, DB design, API contract, security/privacy, and compliance gaps.
- `customer-mobile/` — *(Planned Phase 2)* React Native 0.87 + TypeScript customer mobile app.
- `face-service/` — *(Planned Phase 3)* Isolated Python + FastAPI + OpenCV face/liveness service.

## Prerequisites (Verified on Development Machine)
- Java 25 LTS
- Apache Maven 3.9+ (verified `3.9.16`)
- Node.js 24+ (verified `v26.5.0`, npm `12.0.1`)
- Docker (verified `29.7.2`) for PostgreSQL 18

## Quick Start (Local Sandbox)
1. Copy `.env.example` to `.env` and adjust placeholders if needed.
2. Start PostgreSQL 18:
   ```powershell
   docker compose --env-file .env -f infra/docker-compose.yml up -d
   ```
3. Run Backend API:
   ```powershell
   cd backend-api
   mvn spring-boot:run
   ```
   OpenAPI / Swagger UI: `http://localhost:8080/swagger-ui/index.html`
4. Run Kiosk & Sandbox Portal UI:
   ```powershell
   cd kiosk-web
   npm install
   npm run dev
   ```
   Open: `http://localhost:5173`
