# Payo — Implemented vs. Simulated Matrix & Compliance Gaps

> **Disclaimer**: Payo is a sandbox engineering prototype/MVP. Running the application locally does **not** make it production-ready, RBI-authorized, DPDP-compliant, or PCI-DSS certified.

## Implemented vs. Simulated Status (Phase 1)

| Capability | Status | Details |
| :--- | :--- | :--- |
| Auth, BCrypt, JWT, RBAC | **Implemented (Local Sandbox)** | Real Spring Security JWT auth and role/ownership enforcement. |
| PostgreSQL 18 + Flyway Migrations | **Implemented** | Repeatable versioned SQL migrations (`V1__init_payo_core.sql`). |
| Double-Entry Ledger & Concurrency | **Implemented** | Atomic ACID postings, row locks, zero-sum reconciliation invariant. |
| Expiring Payment Requests & Idempotency | **Implemented** | Canonical server state machine, expiry, duplicate-request protection. |
| Compensating Refunds & Signed Webhooks | **Implemented (Sandbox)** | Balanced reversal ledger entries + HMAC-signed webhook delivery logs. |
| Payment Rails (UPI / Cards / Bank) | **Simulated** | `SimulatedSandboxProvider` only; no external bank/NPCI/PA calls. |
| Customer Wallet Funds | **Simulated** | Sandbox test faucet (`INR` minor units) only; no real-money custody. |
| Face Enrollment, Matching & Liveness | **Deferred to Phase 3** | Kiosk ships with `CameraAdapter` abstraction (`FakeCameraAdapter`) and non-face fallback first. |
| Customer Mobile App (React Native) | **Deferred to Phase 2** | Phase 1 includes a Customer Sandbox Web Console for end-to-end testing. |
| KYC / Aadhaar / Merchant DD | **Simulated / Deferred** | Placeholders only; requires licensed KYC/KYB provider integration. |

## Known Gaps Requiring Legal, Bank, or Security Sign-Off Before Live Launch
1. **RBI Payment Aggregator / PPI / TPAP Authorization**: Confirm operating model and partner bank/PA contracts before accepting or settling real INR funds.
2. **DPDP Rules 2025 Biometric Assessment**: Legal review of consent notices, retention schedules, breach reporting, and deletion SLAs before enabling Phase 3 face enrollment for real users.
3. **PCI DSS Scope**: Formal QSA/security review if card rails are added; keep cardholder data out of Payo servers via provider tokenization (SAQ A).
4. **Anti-Spoofing & Model Evaluation**: Independent PAD (Presentation Attack Detection) / false-accept / demographic-bias testing before relying on face verification in production.
