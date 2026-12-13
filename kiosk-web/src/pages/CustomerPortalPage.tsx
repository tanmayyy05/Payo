import { useEffect, useMemo, useRef, useState } from 'react';
import { CameraIcon, RefreshIcon, ShieldCheckIcon, WalletIcon } from '../components/Icons';
import { CameraStatusSnapshot, captureFrameSequence, WebRtcCameraAdapter } from '../features/camera/CameraAdapter';
import { ApiClientError, payoApi } from '../services/api';
import {
  ApprovalMethod,
  BiometricEnrollmentStatus,
  Dispute,
  formatMoney,
  KycStatusResponse,
  PaymentRequestView,
  TransactionView,
  WalletSummary
} from '../types/payo';

interface CustomerPortalPageProps {
  token: string;
}

type CustomerTab = 'approvals' | 'face' | 'activity' | 'kyc';

export function CustomerPortalPage({ token }: CustomerPortalPageProps) {
  const [activeTab, setActiveTab] = useState<CustomerTab>('approvals');
  const cameraAdapter = useMemo(() => new WebRtcCameraAdapter(), []);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [cameraStatus, setCameraStatus] = useState<CameraStatusSnapshot>({
    state: 'IDLE',
    adapterName: cameraAdapter.name,
    message: 'Camera idle. Start webcam when ready to enroll.'
  });
  const [wallet, setWallet] = useState<WalletSummary | null>(null);
  const [pending, setPending] = useState<PaymentRequestView[]>([]);
  const [transactions, setTransactions] = useState<TransactionView[]>([]);
  const [bioStatus, setBioStatus] = useState<BiometricEnrollmentStatus | null>(null);
  const [consentAccepted, setConsentAccepted] = useState(false);
  const [kycStatus, setKycStatus] = useState<KycStatusResponse | null>(null);
  const [kycDocInput, setKycDocInput] = useState('123456789012');
  const [kycOtp, setKycOtp] = useState('123456');
  const [disputes, setDisputes] = useState<Dispute[]>([]);
  const [pin, setPin] = useState('1234');
  const [approvalMethod, setApprovalMethod] = useState<ApprovalMethod>('PIN_FALLBACK');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  async function refreshAll() {
    try {
      const [w, p, txs, bio, kyc, dsps] = await Promise.all([
        payoApi.getWallet(token),
        payoApi.listPendingRequests(token),
        payoApi.getCustomerTransactions(token),
        payoApi.getBiometricStatus(token).catch(() => ({
          enrolled: false,
          status: 'NOT_ENROLLED' as const,
          faceAutoApprovalEnabled: false,
          faceAutoApprovalLimitMinor: 500_000
        })),
        payoApi.getKycStatus(token).catch(() => null),
        payoApi.listDisputes(token).catch(() => [])
      ]);
      setError(null);
      setWallet(w);
      setPending(p);
      setTransactions(txs.content);
      setBioStatus(bio);
      setKycStatus(kyc);
      setDisputes(dsps);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Failed to load customer wallet');
    }
  }

  useEffect(() => {
    void refreshAll();
    return () => {
      void cameraAdapter.stop();
    };
  }, [token]);

  async function startEnrollmentCamera() {
    const status = await cameraAdapter.init(videoRef.current);
    setCameraStatus(status);
  }

  async function stopEnrollmentCamera() {
    setCameraStatus(await cameraAdapter.stop());
  }

  async function handleTopup() {
    setError(null);
    setInfo(null);
    try {
      const updated = await payoApi.sandboxTopup(token, 50_000);
      setWallet(updated);
      setInfo('Added INR 500.00 simulated sandbox test funds.');
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Top-up failed');
    }
  }

  async function handleApprove(pr: PaymentRequestView) {
    setError(null);
    setInfo(null);
    try {
      const tx = await payoApi.approveRequest(
        token,
        pr.id,
        crypto.randomUUID(),
        approvalMethod,
        approvalMethod === 'PIN_FALLBACK' ? pin : undefined
      );
      if (tx.status === 'PENDING_RECONCILIATION') {
        setInfo(`Request ${pr.publicId} is PENDING_RECONCILIATION. Do not treat as success until reconciled.`);
      } else {
        setInfo(`Approved ${pr.publicId} -> ${tx.referenceCode} (${tx.status})`);
      }
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Approval failed');
    }
  }

  async function handleDecline(pr: PaymentRequestView) {
    setError(null);
    try {
      await payoApi.declineRequest(token, pr.id, 'Declined by customer');
      setInfo(`Declined request ${pr.publicId}`);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Decline failed');
    }
  }

  async function handleEnrollFace() {
    setError(null);
    setInfo(null);
    if (!consentAccepted) {
      setError('Accept explicit biometric consent v1.0-sandbox before enrolling.');
      return;
    }
    if (cameraStatus.state !== 'READY') {
      setError('Start the webcam and wait for the live preview before enrolling your face.');
      return;
    }
    try {
      setCameraStatus((prev) => ({
        ...prev,
        state: 'CAPTURING',
        message: 'Capturing two transient frames. Keep your face centered and move slightly between captures.'
      }));
      const sampleFrames = await captureFrameSequence(cameraAdapter);
      const res = await payoApi.enrollBiometric(token, {
        consentAccepted: true,
        consentVersion: 'v1.0-sandbox',
        sampleFrames
      });
      setBioStatus(res);
      setInfo('Enrolled protected face template from live webcam (raw frames were discarded).');
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : err instanceof Error ? err.message : 'Face enrollment failed');
    } finally {
      setCameraStatus(await cameraAdapter.stop());
    }
  }

  async function handleRevokeFace() {
    setError(null);
    setInfo(null);
    try {
      const res = await payoApi.revokeBiometric(token);
      setBioStatus(res);
      setConsentAccepted(false);
      setInfo('Biometric consent revoked, protected template purged, and face auto-approval disabled.');
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Revocation failed');
    }
  }

  async function handleFaceAutoApprovalChange(enabled: boolean) {
    setError(null);
    setInfo(null);
    try {
      const status = await payoApi.setFaceAutoApproval(token, enabled);
      setBioStatus(status);
      setInfo(
        enabled
          ? `Face auto-approval enabled for matched INR payments up to ${formatMoney(status.faceAutoApprovalLimitMinor)}.`
          : 'Face auto-approval disabled. Payments require explicit approval.'
      );
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Could not update face auto-approval');
    }
  }

  async function handleSandboxKyc() {
    setError(null);
    setInfo(null);
    try {
      const res = await payoApi.verifySandboxKyc(token, {
        verificationType: 'AADHAAR_OTP_SANDBOX',
        documentInput: kycDocInput,
        otpCode: kycOtp
      });
      setKycStatus(res);
      setInfo(`Sandbox KYC updated: ${res.currentKycStatus} (masked reference retained only).`);
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Sandbox KYC failed');
    }
  }

  async function handleRaiseDispute(tx: TransactionView) {
    setError(null);
    setInfo(null);
    try {
      const detail = await payoApi.openDispute(token, {
        transactionId: tx.id,
        reasonCode: 'CUSTOMER_DISPUTE',
        description: `Dispute raised from Customer Portal for ${tx.referenceCode}`
      });
      setInfo(`Opened dispute ${detail.dispute.referenceCode} (${detail.dispute.status})`);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Could not open dispute');
    }
  }

  return (
    <div className="stack-lg">
      {/* Hero Wallet Banner */}
      <section className="hero-wallet-card">
        <div>
          <div className="row wrap">
            <span className="pill pill-brand">
              <WalletIcon />
              SANDBOX WALLET
            </span>
            <span className="pill">Face Pay: {bioStatus?.status ?? 'NOT_ENROLLED'}</span>
            <span className="pill">KYC: {kycStatus?.currentKycStatus ?? 'SANDBOX_UNVERIFIED'}</span>
          </div>
          <div className="hero-balance num" style={{ marginTop: 10 }}>
            {formatMoney(wallet?.balanceMinor ?? 0, wallet?.currency ?? 'INR')}
          </div>
          <p className="muted small">Simulated test funds · Double-entry ACID ledger</p>
        </div>

        <div className="row wrap">
          <button type="button" className="btn btn-primary" onClick={() => void handleTopup()}>
            + Add INR 500.00 Test Funds
          </button>
          <button type="button" className="btn btn-ghost-light" onClick={() => void refreshAll()}>
            <RefreshIcon />
            Refresh
          </button>
        </div>
      </section>

      {/* Workspace Tabs */}
      <div className="nav-tabs" role="tablist">
        <button
          type="button"
          className={activeTab === 'approvals' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('approvals')}
        >
          Pay &amp; Approvals ({pending.length})
        </button>
        <button
          type="button"
          className={activeTab === 'face' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('face')}
        >
          Face Pay &amp; Consent
        </button>
        <button
          type="button"
          className={activeTab === 'activity' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('activity')}
        >
          Activity &amp; Disputes ({transactions.length})
        </button>
        <button
          type="button"
          className={activeTab === 'kyc' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('kyc')}
        >
          Sandbox KYC
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {info && <div className="alert alert-success">{info}</div>}

      {activeTab === 'approvals' && (
        <div className="grid-two">
          <section className="card stack">
            <div>
              <h3>Authorization Method</h3>
              <p className="muted small">Always available even if face verification is disabled or fails</p>
            </div>
            <label>
              Approval Factor
              <select value={approvalMethod} onChange={(e) => setApprovalMethod(e.target.value as ApprovalMethod)}>
                <option value="PIN_FALLBACK">Fallback PIN + Authenticated Session</option>
                <option value="APP_SESSION">Authenticated App Session</option>
              </select>
            </label>
            {approvalMethod === 'PIN_FALLBACK' && (
              <label>
                Wallet PIN (Demo: 1234)
                <input value={pin} onChange={(e) => setPin(e.target.value)} type="password" placeholder="1234" />
              </label>
            )}
          </section>

          <section className="card stack">
            <div>
              <h3>Pending Merchant Requests</h3>
              <p className="muted small">Verify canonical merchant and exact INR amount before approving</p>
            </div>
            {pending.length === 0 ? (
              <p className="muted small">No active payment requests awaiting your approval.</p>
            ) : (
              <div className="list">
                {pending.map((pr) => (
                  <div key={pr.id} className="approval-card">
                    <div>
                      <div className="row">
                        <strong>{pr.merchantName}</strong>
                        <span className="pill mono">{pr.publicId}</span>
                      </div>
                      <div className="num" style={{ fontSize: '1.35rem', fontWeight: 800, margin: '4px 0' }}>
                        {formatMoney(pr.amountMinor, pr.currency)}
                      </div>
                      <div className="muted small">
                        {pr.description} · Expires {new Date(pr.expiresAt).toLocaleTimeString()}
                      </div>
                    </div>
                    <div className="row">
                      <button type="button" className="btn btn-primary" onClick={() => void handleApprove(pr)}>
                        Approve Payment
                      </button>
                      <button type="button" className="btn btn-secondary" onClick={() => void handleDecline(pr)}>
                        Decline
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {activeTab === 'face' && (
        <div className="grid-two">
          <section className="card stack">
            <div className="section-head" style={{ marginBottom: 0 }}>
              <div>
                <h3>Opt-In Biometric Consent (v1.0-sandbox)</h3>
                <p className="muted small">DPDP-aligned minimization: no raw images persisted</p>
              </div>
              <span className={`pill status-${bioStatus?.status ?? 'IDLE'}`}>
                {bioStatus?.status ?? 'NOT_ENROLLED'}
              </span>
            </div>

            <label className="check-card">
              <input
                type="checkbox"
                checked={consentAccepted}
                onChange={(e) => setConsentAccepted(e.target.checked)}
              />
              <span>
                I give explicit opt-in consent (<span className="mono">v1.0-sandbox</span>) to store an encrypted
                mathematical face template for kiosk lookup. I can revoke and purge it anytime.
              </span>
            </label>

            <label className="check-card">
              <input
                type="checkbox"
                checked={bioStatus?.faceAutoApprovalEnabled ?? false}
                disabled={!bioStatus?.enrolled}
                onChange={(e) => void handleFaceAutoApprovalChange(e.target.checked)}
              />
              <span>
                Optional Sandbox Setting: auto-approve matched INR payments up to{' '}
                <strong>{formatMoney(bioStatus?.faceAutoApprovalLimitMinor ?? 500_000)}</strong>.
              </span>
            </label>

            <div className="row wrap">
              <button type="button" className="btn btn-primary" onClick={() => void handleEnrollFace()}>
                <CameraIcon />
                Capture &amp; Enroll Face
              </button>
              {bioStatus?.enrolled && (
                <button type="button" className="btn btn-warn" onClick={() => void handleRevokeFace()}>
                  Revoke &amp; Delete Template
                </button>
              )}
            </div>
          </section>

          <section className="card stack">
            <div className="section-head" style={{ marginBottom: 0 }}>
              <div>
                <h3>Enrollment Webcam</h3>
                <p className="muted small">{cameraStatus.message}</p>
              </div>
            </div>
            <div className="viewfinder">
              <video ref={videoRef} muted playsInline />
              <div className="viewfinder-overlay" />
              <div className="viewfinder-hud">
                <span className="pill" style={{ background: 'rgba(15,23,42,0.8)', color: '#f8fafc' }}>
                  <span className={`status-dot ${cameraStatus.state === 'READY' ? 'ready' : ''}`} />
                  {cameraStatus.state}
                </span>
              </div>
            </div>
            <div className="row wrap">
              <button type="button" className="btn btn-secondary" onClick={() => void startEnrollmentCamera()}>
                Start Enrollment Webcam
              </button>
              <button type="button" className="btn btn-secondary" onClick={() => void stopEnrollmentCamera()}>
                Stop Webcam
              </button>
            </div>
          </section>
        </div>
      )}

      {activeTab === 'activity' && (
        <div className="grid-two">
          <section className="card">
            <h3>Transaction History &amp; Receipts</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Immutable double-entry ledger records</p>
            {transactions.length === 0 ? (
              <p className="muted small">No transactions yet.</p>
            ) : (
              <div className="list">
                {transactions.map((tx) => (
                  <div key={tx.id} className="list-item">
                    <div>
                      <strong>{tx.merchantName}</strong> ·{' '}
                      <span className="num">{formatMoney(tx.amountMinor, tx.currency)}</span>
                      <div className="muted small">
                        <span className="mono">{tx.referenceCode}</span> · {new Date(tx.createdAt).toLocaleString()}
                      </div>
                    </div>
                    <div className="row">
                      <span className={`pill status-${tx.status}`}>{tx.status}</span>
                      {(tx.status === 'SUCCEEDED' || tx.status === 'PARTIALLY_REFUNDED') && (
                        <button type="button" className="btn btn-secondary" onClick={() => void handleRaiseDispute(tx)}>
                          Dispute
                        </button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>

          <section className="card">
            <h3>My Disputes ({disputes.length})</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Track resolution &amp; reversal status</p>
            {disputes.length === 0 ? (
              <p className="muted small">No disputes raised.</p>
            ) : (
              <div className="list">
                {disputes.map((d) => (
                  <div key={d.id} className="list-item">
                    <div>
                      <strong className="mono">{d.referenceCode}</strong> ·{' '}
                      <span className="num">{formatMoney(d.amountMinor, d.currency)}</span>
                      <div className="muted small">{d.description}</div>
                    </div>
                    <span className={`pill status-${d.status}`}>{d.status}</span>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {activeTab === 'kyc' && (
        <section className="card stack" style={{ maxWidth: 640 }}>
          <div className="section-head" style={{ marginBottom: 0 }}>
            <div>
              <h3>Sandbox KYC Verification (Masked Only)</h3>
              <p className="muted small">
                Simulates Aadhaar OTP (<span className="mono">123456</span>). Raw national IDs are never stored.
              </p>
            </div>
            <span className="pill pill-brand">
              <ShieldCheckIcon />
              {kycStatus?.currentKycStatus ?? 'SANDBOX_UNVERIFIED'}
            </span>
          </div>
          <div className="row wrap">
            <label className="grow">
              Sandbox Document Number
              <input
                value={kycDocInput}
                onChange={(e) => setKycDocInput(e.target.value)}
                placeholder="123456789012"
              />
            </label>
            <label style={{ width: 150 }}>
              Sandbox OTP
              <input value={kycOtp} onChange={(e) => setKycOtp(e.target.value)} placeholder="123456" />
            </label>
          </div>
          <div>
            <button type="button" className="btn btn-primary" onClick={() => void handleSandboxKyc()}>
              Verify Sandbox KYC
            </button>
          </div>
        </section>
      )}
    </div>
  );
}
