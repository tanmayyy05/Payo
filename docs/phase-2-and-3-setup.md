# Payo — Phase 2 & Phase 3 Setup, Security & Verification Record

## 1. Phase 2: Customer Mobile App (`customer-mobile/`, React Native `0.87.0` + TypeScript)
- **Key Features**:
  - Customer registration/sign-in (`LoginScreen.tsx`) with platform Keychain/Keystore token persistence (`src/services/secureTokenStore.ts` via `react-native-keychain` — never plain `AsyncStorage`).
  - Simulated Wallet Home (`WalletHomeScreen.tsx`), Sandbox Test Faucet Top-Up, Pending Payment Requests list, and Transaction History (`TransactionHistoryScreen.tsx`).
  - Explicit Canonical Payment Approval (`PaymentApprovalScreen.tsx`): displays canonical merchant name, INR amount formatted from minor units (`paise`), and expiry, requiring explicit Approve (`PIN_FALLBACK` / `APP_SESSION` / `FACE_PLUS_APP`) or Decline.
  - Biometric Consent & Enrollment (`FaceEnrollmentScreen.tsx`): requires explicit opt-in consent (`v1.0-sandbox`) before enrollment and provides instant revocation + deletion.
- **Commands**:
  ```powershell
  cd customer-mobile
  npm install
  npm run typecheck
  npm test
  ```
- **Known Gap**: Native Android/iOS runner folders (`android/`, `ios/`) and Android SDK (`ANDROID_HOME`) are not present on this Windows machine; native device/emulator runs require installing Android Studio/SDK (or Xcode on macOS) and running `npx react-native init` / linking native modules.

## 2. Phase 3: Face Verification Service (`face-service/`, Python `3.14.6` + FastAPI + OpenCV `4.14`)
- **Database Migration**: `backend-api/src/main/resources/db/migration/V2__biometric_consent_and_verification.sql` adds `biometric_enrollments` and `verification_sessions`.
- **Consent, Retention & Security Controls**:
  - `POST /api/v1/biometric/enrollment` rejects enrollment unless `consentAccepted=true`.
  - `TemplateCipher.java` encrypts biometric embeddings at rest using AES-256-GCM with per-enrollment random 96-bit IVs.
  - `DELETE /api/v1/biometric/enrollment` revokes consent, **nullifies `protected_template`**, and records an audit event.
  - `POST /api/v1/payment-requests/{id}/verification` binds a matched, consenting customer (`candidate_customer_user_id`) to that exact expiring request without returning embeddings or customer PII to the merchant kiosk, and **never** debits the wallet until explicit customer approval.
  - `kiosk-web/src/features/camera/CameraAdapter.ts` now implements both `FakeCameraAdapter` and `WebRtcCameraAdapter` (`navigator.mediaDevices.getUserMedia`) with permission-denied, unplugged, busy, and recovery states.
- **Environment Variables** (`.env.example`):
  - `PAYO_FACE_SERVICE_URL=http://localhost:8090`
  - `PAYO_FACE_SERVICE_TOKEN` (shared internal header `X-Payo-Service-Token`)
  - `PAYO_BIOMETRIC_ENCRYPTION_SECRET` (minimum 32 bytes for AES-256-GCM)
  - `PAYO_FACE_MATCH_THRESHOLD=0.85`
  - `PAYO_FACE_SHARPNESS_MIN=15.0`
- **Run Face Service Locally**:
  ```powershell
  cd face-service
  .\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8090
  ```

## 3. Implemented vs. Simulated Matrix (Phases 2–3)
| Capability | Status | Notes |
| :--- | :--- | :--- |
| Mobile Auth, Secure Token Store, Approval & Consent UI | **Implemented (JS/TS + Jest Verified)** | Native Android/iOS builds deferred until Android SDK/Xcode setup. |
| Biometric Consent, AES-256-GCM Storage & Revocation | **Implemented** | `V2` migration + `BiometricController` + `TemplateCipher`. |
| Stateless Python Face Detection & Replay Checks | **Implemented (Sandbox OpenCV)** | Haar detection, sharpness, static-frame replay check, cosine matching. |
| Certified Anti-Spoofing (ISO/IEC 30107-3 PAD) | **Simulated / Heuristic Only** | Not certified against replay/3D mask attacks; non-face approval stays mandatory. |
| Live Payment Rails, Real Money Custody, Production KYC | **Disabled / Simulated** | `PAYO_LIVE_MODE_ENABLED=false` enforced on startup. |
