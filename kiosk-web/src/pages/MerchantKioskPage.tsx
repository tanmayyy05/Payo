import { FormEvent, useEffect, useMemo, useRef, useState } from 'react';
import { CameraIcon, RefreshIcon, WalletIcon } from '../components/Icons';
import {
  CameraAdapter,
  CameraStatusSnapshot,
  captureFrameSequence,
  FakeCameraAdapter,
  WebRtcCameraAdapter
} from '../features/camera/CameraAdapter';
import { ApiClientError, payoApi } from '../services/api';
import {
  Dispute,
  formatMoney,
  MerchantProfileResponse,
  PaymentRequestView,
  TransactionView,
  WebhookDelivery,
  WebhookEndpointView
} from '../types/payo';

interface MerchantKioskPageProps {
  token: string;
}

type MerchantTab = 'checkout' | 'ledger' | 'ops';

const AMOUNT_PRESETS = ['50.00', '180.00', '500.00', '1200.00'];

export function MerchantKioskPage({ token }: MerchantKioskPageProps) {
  const [activeTab, setActiveTab] = useState<MerchantTab>('checkout');
  const [adapterMode, setAdapterMode] = useState<'fake' | 'webcam'>('webcam');
  const fakeAdapter = useMemo(() => new FakeCameraAdapter(), []);
  const webcamAdapter = useMemo(() => new WebRtcCameraAdapter(), []);
  const cameraAdapter: CameraAdapter = adapterMode === 'webcam' ? webcamAdapter : fakeAdapter;
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [cameraStatus, setCameraStatus] = useState<CameraStatusSnapshot>({
    state: 'IDLE',
    adapterName: webcamAdapter.name,
    message: 'Start camera when customer is ready for optional face verification.'
  });
  const [verificationBanner, setVerificationBanner] = useState<string | null>(null);
  const [profile, setProfile] = useState<MerchantProfileResponse | null>(null);
  const [requests, setRequests] = useState<PaymentRequestView[]>([]);
  const [transactions, setTransactions] = useState<TransactionView[]>([]);
  const [webhooks, setWebhooks] = useState<WebhookEndpointView[]>([]);
  const [deliveries, setDeliveries] = useState<WebhookDelivery[]>([]);
  const [providers, setProviders] = useState<string[]>(['SIMULATED_SANDBOX_WALLET']);
  const [selectedProvider, setSelectedProvider] = useState('SIMULATED_SANDBOX_WALLET');
  const [disputes, setDisputes] = useState<Dispute[]>([]);

  const [amountRupees, setAmountRupees] = useState('180.00');
  const [description, setDescription] = useState('Filter Coffee & Snacks');
  const [selectedKioskId, setSelectedKioskId] = useState('');
  const [webhookUrl, setWebhookUrl] = useState('https://merchant.example.invalid/webhooks/payo');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  async function refreshAll() {
    try {
      const [p, reqs, txs, eps, dels, provs, dsps] = await Promise.all([
        payoApi.getMerchantProfile(token),
        payoApi.listMerchantRequests(token),
        payoApi.listMerchantTransactions(token),
        payoApi.listWebhooks(token),
        payoApi.listWebhookDeliveries(token),
        payoApi.listProviders(token).catch(() => ['SIMULATED_SANDBOX_WALLET']),
        payoApi.listDisputes(token).catch(() => [])
      ]);
      setProfile(p);
      if (!selectedKioskId && p.kiosks.length > 0) {
        setSelectedKioskId(p.kiosks[0].id);
      }
      setRequests(reqs);
      setTransactions(txs.content);
      setWebhooks(eps);
      setDeliveries(dels);
      setProviders(provs);
      setDisputes(dsps);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Failed to load merchant workspace');
    }
  }

  useEffect(() => {
    void refreshAll();
    return () => {
      void cameraAdapter.stop();
    };
  }, [token]);

  async function handleCreateRequest(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setInfo(null);
    const parsed = Math.round(Number(amountRupees) * 100);
    if (!Number.isFinite(parsed) || parsed < 100) {
      setError('Enter a valid amount of at least INR 1.00');
      return;
    }
    try {
      const created = await payoApi.createPaymentRequest(token, {
        amountMinor: parsed,
        currency: 'INR',
        description,
        kioskId: selectedKioskId || undefined,
        providerCode: selectedProvider
      });
      setInfo(`Bill ${created.publicId} created for ${formatMoney(created.amountMinor, created.currency)}`);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Failed to create request');
    }
  }

  async function handleCancel(id: string) {
    setError(null);
    try {
      await payoApi.cancelPaymentRequest(token, id);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Cancel failed');
    }
  }

  async function handleRefund(tx: TransactionView) {
    const remaining = tx.amountMinor - tx.refundedMinor;
    if (remaining <= 0) return;
    setError(null);
    try {
      await payoApi.issueRefund(token, tx.id, crypto.randomUUID(), remaining, 'Merchant kiosk sandbox refund');
      setInfo(`Refunded ${formatMoney(remaining, tx.currency)} for ${tx.referenceCode}`);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Refund failed');
    }
  }

  async function handleRegisterWebhook(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await payoApi.registerWebhook(token, webhookUrl);
      setInfo('Registered signed webhook endpoint (sandbox delivery log active).');
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Webhook registration failed');
    }
  }

  async function startCamera() {
    setCameraStatus(await cameraAdapter.init(videoRef.current));
  }

  async function switchAdapter(next: 'fake' | 'webcam') {
    await cameraAdapter.stop();
    setAdapterMode(next);
    const target = next === 'webcam' ? webcamAdapter : fakeAdapter;
    setCameraStatus({
      state: 'IDLE',
      adapterName: target.name,
      message: 'Adapter switched. Click Start / Recover Camera to initialize.'
    });
  }

  async function handleVerifyFace(requestId: string) {
    setError(null);
    setVerificationBanner(null);
    try {
      if (cameraStatus.state !== 'READY' || cameraStatus.adapterName !== cameraAdapter.name) {
        const initialized = await cameraAdapter.init(videoRef.current);
        setCameraStatus(initialized);
        if (initialized.state !== 'READY') {
          throw new Error(initialized.message);
        }
      }
      setCameraStatus((prev) => ({
        ...prev,
        state: 'CAPTURING',
        message: 'Capturing two transient frames. Keep customer face centered and move slightly.'
      }));
      const frames = await captureFrameSequence(cameraAdapter);
      setCameraStatus((prev) => ({
        ...prev,
        state: 'READY',
        message: 'Transient capture complete; raw frames discarded after verification.'
      }));
      const res = await payoApi.verifyPaymentRequestFace(token, requestId, frames);
      setVerificationBanner(`${res.result} (liveness=${res.livenessResult}): ${res.message}`);
      await refreshAll();
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Face verification failed; use non-face fallback.';
      setCameraStatus((prev) => (prev.state === 'CAPTURING' ? { ...prev, state: 'READY', message } : prev));
      setError(message);
    }
  }

  async function testCapture() {
    try {
      const frame = await cameraAdapter.captureTestFrame();
      setCameraStatus((prev) => ({
        ...prev,
        lastFrameCapturedAt: frame.capturedAt,
        message: `Test frame captured at ${new Date(frame.capturedAt).toLocaleTimeString()} (not retained).`
      }));
    } catch (err) {
      setCameraStatus((prev) => ({
        ...prev,
        message: err instanceof Error ? err.message : 'Capture failed'
      }));
    }
  }

  const activePendingRequests = requests.filter(
    (r) => r.status === 'CREATED' || r.status === 'AWAITING_APPROVAL' || r.status === 'VERIFYING'
  );

  return (
    <div className="stack-lg">
      {/* Merchant KPI Header */}
      <section className="hero-wallet-card">
        <div>
          <div className="row wrap">
            <span className="pill pill-brand">{profile?.publicId ?? 'MERCHANT'}</span>
            <span className="pill">KYB: {profile?.kybStatus ?? 'SANDBOX'}</span>
          </div>
          <h2 style={{ color: '#fff', marginTop: 8, fontSize: '1.45rem' }}>
            {profile?.businessName ?? 'Merchant POS Kiosk'}
          </h2>
          <div className="hero-balance num">
            {formatMoney(profile?.settlementBalanceMinor ?? 0, profile?.currency ?? 'INR')}
          </div>
          <p className="muted small">Simulated Settlement Ledger · {profile?.kiosks.length ?? 0} Active Terminal(s)</p>
        </div>

        <div className="row wrap">
          <div className="nav-tabs" role="tablist">
            <button
              type="button"
              className={activeTab === 'checkout' ? 'nav-tab active' : 'nav-tab'}
              onClick={() => setActiveTab('checkout')}
            >
              POS &amp; Face Camera ({activePendingRequests.length})
            </button>
            <button
              type="button"
              className={activeTab === 'ledger' ? 'nav-tab active' : 'nav-tab'}
              onClick={() => setActiveTab('ledger')}
            >
              Bills &amp; Refunds ({transactions.length})
            </button>
            <button
              type="button"
              className={activeTab === 'ops' ? 'nav-tab active' : 'nav-tab'}
              onClick={() => setActiveTab('ops')}
            >
              Webhooks &amp; Disputes ({disputes.length})
            </button>
          </div>
          <button type="button" className="btn btn-ghost-light" onClick={() => void refreshAll()}>
            <RefreshIcon />
            Refresh
          </button>
        </div>
      </section>

      {error && <div className="alert alert-error">{error}</div>}
      {info && <div className="alert alert-success">{info}</div>}
      {verificationBanner && <div className="alert alert-info">{verificationBanner}</div>}

      {activeTab === 'checkout' && (
        <div className="grid-two">
          <section className="card stack">
            <div className="section-head" style={{ marginBottom: 0 }}>
              <div>
                <h3>New Checkout Bill</h3>
                <p className="muted small">Server assigns canonical ID, currency, and short expiry</p>
              </div>
              <WalletIcon />
            </div>

            <form onSubmit={handleCreateRequest} className="stack">
              <div>
                <div className="small" style={{ fontWeight: 600, color: 'var(--text-secondary)', marginBottom: 6 }}>
                  Quick Presets (INR)
                </div>
                <div className="preset-row">
                  {AMOUNT_PRESETS.map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      className="preset-chip num"
                      onClick={() => setAmountRupees(preset)}
                    >
                      ₹{preset}
                    </button>
                  ))}
                </div>
              </div>

              <div className="row wrap">
                <label className="grow">
                  Amount (INR)
                  <input
                    className="num"
                    type="number"
                    step="0.01"
                    min="1"
                    value={amountRupees}
                    onChange={(e) => setAmountRupees(e.target.value)}
                    required
                  />
                </label>
                <label className="grow">
                  Kiosk Terminal
                  <select value={selectedKioskId} onChange={(e) => setSelectedKioskId(e.target.value)}>
                    {profile?.kiosks.map((k) => (
                      <option key={k.id} value={k.id}>
                        {k.deviceLabel} ({k.deviceCode})
                      </option>
                    ))}
                  </select>
                </label>
              </div>

              <label>
                Sandbox Payment Rail
                <select value={selectedProvider} onChange={(e) => setSelectedProvider(e.target.value)}>
                  {providers.map((code) => (
                    <option key={code} value={code}>
                      {code}
                    </option>
                  ))}
                </select>
              </label>

              <label>
                Item / Bill Description
                <input
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  required
                  placeholder="Order #102 (tip: add [SIMULATE_TIMEOUT] to test reconciliation)"
                />
              </label>

              <button type="submit" className="btn btn-primary" style={{ padding: '11px 16px' }}>
                Create Expiring Payment Request
              </button>
            </form>

            {activePendingRequests.length > 0 && (
              <>
                <div className="divider" />
                <h3>Active Bills Awaiting Customer</h3>
                <div className="list">
                  {activePendingRequests.map((pr) => (
                    <div key={pr.id} className="approval-card">
                      <div>
                        <div className="row">
                          <strong className="mono">{pr.publicId}</strong>
                          <span className={`pill status-${pr.status}`}>{pr.status}</span>
                        </div>
                        <div className="num" style={{ fontSize: '1.2rem', fontWeight: 800, margin: '4px 0' }}>
                          {formatMoney(pr.amountMinor, pr.currency)}
                        </div>
                        <div className="muted small">
                          {pr.description} · Expires {new Date(pr.expiresAt).toLocaleTimeString()}
                        </div>
                      </div>
                      <div className="row wrap">
                        <button type="button" className="btn btn-primary" onClick={() => void handleVerifyFace(pr.id)}>
                          <CameraIcon />
                          Verify Face
                        </button>
                        <button type="button" className="btn btn-secondary" onClick={() => void handleCancel(pr.id)}>
                          Cancel
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              </>
            )}
          </section>

          <section className="card stack">
            <div className="section-head" style={{ marginBottom: 0 }}>
              <div>
                <h3>Biometric Kiosk Viewfinder</h3>
                <p className="muted small">Replaceable CameraAdapter · Raw frames discarded</p>
              </div>
              <select
                aria-label="Camera Adapter Mode"
                value={adapterMode}
                onChange={(e) => void switchAdapter(e.target.value as 'fake' | 'webcam')}
                style={{ width: 'auto' }}
              >
                <option value="webcam">Browser Webcam (getUserMedia)</option>
                <option value="fake">FakeCameraAdapter (Test)</option>
              </select>
            </div>

            <div className="viewfinder">
              {adapterMode === 'webcam' ? (
                <video ref={videoRef} muted playsInline />
              ) : (
                <div className="muted small" style={{ color: '#94a3b8' }}>
                  FakeCameraAdapter Active ({cameraStatus.state})
                </div>
              )}
              <div className="viewfinder-overlay" />
              <div className="viewfinder-hud">
                <span className="pill" style={{ background: 'rgba(15,23,42,0.8)', color: '#f8fafc' }}>
                  <span className={`status-dot ${cameraStatus.state === 'READY' ? 'ready' : cameraStatus.state === 'IDLE' ? '' : 'warn'}`} />
                  {cameraStatus.state}
                </span>
                <span className="pill" style={{ background: 'rgba(15,23,42,0.8)', color: '#99f6e4' }}>
                  Non-Face PIN Fallback Active
                </span>
              </div>
            </div>

            <p className="muted small">{cameraStatus.message}</p>

            <div className="row wrap">
              <button type="button" className="btn btn-primary" onClick={() => void startCamera()}>
                <CameraIcon />
                Start / Recover Camera
              </button>
              <button type="button" className="btn btn-secondary" onClick={() => void testCapture()}>
                Test Frame
              </button>
              <button type="button" className="btn btn-secondary" onClick={() => void cameraAdapter.stop().then(setCameraStatus)}>
                Stop
              </button>
              {adapterMode === 'fake' && (
                <>
                  <button
                    type="button"
                    className="btn btn-warn"
                    onClick={() => setCameraStatus(fakeAdapter.simulateFault('PERMISSION_DENIED'))}
                  >
                    Simulate Denied
                  </button>
                  <button
                    type="button"
                    className="btn btn-warn"
                    onClick={() => setCameraStatus(fakeAdapter.simulateFault('UNPLUGGED'))}
                  >
                    Simulate Unplugged
                  </button>
                </>
              )}
            </div>
          </section>
        </div>
      )}

      {activeTab === 'ledger' && (
        <div className="grid-two">
          <section className="card">
            <h3>All Payment Requests</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Authoritative backend state history</p>
            {requests.length === 0 ? (
              <p className="muted small">No payment requests created yet.</p>
            ) : (
              <div className="list">
                {requests.slice(0, 12).map((pr) => (
                  <div key={pr.id} className="list-item">
                    <div>
                      <strong className="mono">{pr.publicId}</strong> ·{' '}
                      <span className="num">{formatMoney(pr.amountMinor, pr.currency)}</span>
                      <div className="muted small">
                        {pr.description} · {pr.preferredProviderCode ?? 'SIMULATED_SANDBOX_WALLET'}
                      </div>
                    </div>
                    <div className="row">
                      <span className={`pill status-${pr.status}`}>{pr.status}</span>
                      {(pr.status === 'CREATED' || pr.status === 'AWAITING_APPROVAL') && (
                        <button type="button" className="btn btn-secondary" onClick={() => void handleCancel(pr.id)}>
                          Cancel
                        </button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>

          <section className="card">
            <h3>Settled Transactions &amp; Refunds</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Compensating double-entry refund reversals</p>
            {transactions.length === 0 ? (
              <p className="muted small">No transactions recorded yet.</p>
            ) : (
              <div className="list">
                {transactions.slice(0, 12).map((tx) => (
                  <div key={tx.id} className="list-item">
                    <div>
                      <strong className="mono">{tx.referenceCode}</strong> ·{' '}
                      <span className="num">{formatMoney(tx.amountMinor, tx.currency)}</span>
                      <div className="muted small">
                        Refunded: {formatMoney(tx.refundedMinor, tx.currency)} · {tx.providerCode}
                      </div>
                    </div>
                    <div className="row">
                      <span className={`pill status-${tx.status}`}>{tx.status}</span>
                      {(tx.status === 'SUCCEEDED' || tx.status === 'PARTIALLY_REFUNDED') && (
                        <button type="button" className="btn btn-secondary" onClick={() => void handleRefund(tx)}>
                          Refund Remaining
                        </button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {activeTab === 'ops' && (
        <div className="grid-two">
          <section className="card stack">
            <div>
              <h3>HMAC-Signed Webhooks</h3>
              <p className="muted small">Sandbox delivery log with SHA-256 signature headers</p>
            </div>
            <form onSubmit={handleRegisterWebhook} className="row wrap">
              <input
                className="grow"
                type="url"
                value={webhookUrl}
                onChange={(e) => setWebhookUrl(e.target.value)}
                required
              />
              <button type="submit" className="btn btn-primary">
                Add Endpoint
              </button>
            </form>
            <div className="muted small">
              Active endpoints: <strong>{webhooks.length}</strong> · Signed deliveries:{' '}
              <strong>{deliveries.length}</strong>
            </div>
            <div className="list">
              {deliveries.slice(0, 6).map((d) => (
                <div key={d.id} className="list-item">
                  <div>
                    <strong className="mono">{d.eventType}</strong>
                    <div className="muted small mono">{d.signatureHeader.slice(0, 36)}...</div>
                  </div>
                  <span className="pill status-SUCCEEDED">{d.deliveryStatus}</span>
                </div>
              ))}
            </div>
          </section>

          <section className="card">
            <h3>Customer Disputes ({disputes.length})</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Scoped strictly to your merchant account</p>
            {disputes.length === 0 ? (
              <p className="muted small">No open or historical disputes.</p>
            ) : (
              <div className="list">
                {disputes.map((d) => (
                  <div key={d.id} className="list-item">
                    <div>
                      <strong className="mono">{d.referenceCode}</strong> ·{' '}
                      <span className="num">{formatMoney(d.amountMinor, d.currency)}</span> ({d.reasonCode})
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
    </div>
  );
}
