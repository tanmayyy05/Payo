# Payo — Biometric Consent, Liveness, Retention & Model Evaluation (Phase 3 Gate)

> **Status**: Sandbox evaluation baseline. Do not deploy to production without independent Presentation Attack Detection (PAD / ISO 30107-3) testing, legal review under India's DPDP Rules 2025, and formal security sign-off.

## 1. Explicit Consent & Data Minimization (DPDP Rules 2025 Alignment)
- **Opt-In Only**: Face verification is strictly optional. Registration, wallet access, and payments work without biometric enrollment via `PIN_FALLBACK` or `APP_SESSION`.
- **Versioned Notice (`v1.0-sandbox`)**: Before capturing or storing any biometric representation, the customer must accept consent version `v1.0-sandbox`, stating:
  1. **Purpose**: Assistive identity lookup at participating Payo merchant kiosks.
  2. **No Raw Media Retention**: Raw camera video and face photographs are **not** persisted by default (`PAYO_BIOMETRIC_RETAIN_RAW_MEDIA=false`).
  3. **Protected Template Only**: Only a protected mathematical template/embedding reference (`template_hash` / encrypted descriptor) is stored, isolated from merchant and admin portals.
  4. **Revocation & Deletion**: Calling `DELETE /api/v1/biometric/enrollment` immediately revokes consent, marks the enrollment `REVOKED`, deletes/nullifies the stored template payload, and logs a non-sensitive `audit_events` record.

## 2. Authorization Boundary & Non-Face Fallback
- **Customer-controlled auto-approval**: Face match alone does not authorize payment. Only after a customer separately opts into face auto-approval may a liveness-passed match automatically approve an INR payment request for **₹5,000 (500,000 paise) or less**. The customer can disable this at any time; revoking biometric enrollment also disables it.
- Requests above ₹5,000, non-INR requests, and all requests from customers who have not opted in remain in `AWAITING_APPROVAL` for explicit customer approval. Auto-approval uses the same request expiry, customer binding, balance checks, idempotency, provider state machine, ledger, and audit path as an explicit approval.
- Any uncertain match, failed liveness check, camera permission denial, or hardware disconnect routes cleanly to **non-face fallback** without revealing customer identities to the kiosk.

## 3. Candidate Face & Liveness Model Evaluation (Python `3.14.6` Compatibility)

| Candidate Stack | License | Python `3.14.6` Wheel Support | Liveness / Anti-Spoof | Decision for Phase 3 Sandbox |
| :--- | :--- | :--- | :--- | :--- |
| **OpenCV (`opencv-python-headless >= 4.13.0.92`) + Haar/YuNet + SFace ONNX** | Apache 2.0 / MIT | **Yes** (official Python 3.14 wheels verified at `4.13.0.92+`) | No built-in certified PAD; requires multi-frame/quality/motion checks | **Selected baseline** for sandbox detection + geometric/liveness checks without native build fragility. |
| **InsightFace / ArcFace (`onnxruntime`)** | Mixed (code MIT; some pretrained weights non-commercial) | Conditional (wheel lag on Python 3.14; license varies by weight pack) | Separate silent-face anti-spoof model needed | **Deferred** until commercial licensing and Python 3.14/3.13 containerization are finalized. |
| **Cloud Biometric APIs** | Commercial SaaS | REST | Vendor-managed | **Deferred**; requires DPDP cross-border/processor assessment. |

### Liveness Limitations (Explicitly Documented)
- Phase 3 sandbox liveness combines frame sanity checks (face bounding-box size/centering, Laplacian sharpness, brightness/contrast bounds, and multi-frame motion/pose delta when multiple frames are supplied).
- **Known Gap**: Software-only RGB webcam heuristics can be defeated by high-resolution replays or 3D masks. They are treated strictly as **risk reduction** alongside customer opt-in and the ₹5,000 auto-approval limit; explicit approval remains required when auto-approval is not enabled or the request is outside the limit.

## 4. Service Isolation Boundary
- `face-service` (Python + FastAPI + OpenCV) runs as an internal service authenticated by `X-Payo-Service-Token`.
- Kiosk browsers never call `face-service` directly to debit accounts; `backend-api` orchestrates verification calls, enforces rate limits/request expiry, persists only minimal metadata in `verification_sessions` (no raw frames, no embeddings exposed to merchants/admins), and owns all payment state transitions.
