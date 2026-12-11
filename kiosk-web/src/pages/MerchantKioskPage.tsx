import { FormEvent, useEffect, useMemo, useRef, useState } from 'react';
import {
  CameraAdapter,
  CameraStatusSnapshot,
  FakeCameraAdapter,
  WebRtcCameraAdapter
} from '../features/camera/CameraAdapter';
import { ApiClientError, payoApi } from '../services/api';
import {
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

export function MerchantKioskPage({ token }: MerchantKioskPageProps) {
  const [adapterMode, setAdapterMode] = useState<'fake' | 'webcam'>('fake');
  const fakeAdapter = useMemo(() => new FakeCameraAdapter(), []);
  const webcamAdapter = useMemo(() => new WebRtcCameraAdapter(), []);
  const cameraAdapter: CameraAdapter = adapterMode === 'webcam' ? webcamAdapter : fakeAdapter;
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [cameraStatus, setCameraStatus] = useState<CameraStatusSnapshot>({
    state: 'IDLE',
    adapterName: fakeAdapter.name,
    message: 'Camera not started.'
  });
  const [verificationBanner, setVerificationBanner] = useState<string | null>(null);
  const [profile, setProfile] = useState<MerchantProfileResponse | null>(null);
  const [requests, setRequests] = useState<PaymentRequestView[]>([]);
  const [transactions, setTransactions] = useState<TransactionView[]>([]);
  const [webhooks, setWebhooks] = useState<WebhookEndpointView[]>([]);
  const [deliveries, setDeliveries] = useState<WebhookDelivery[]>([]);

  const [amountRupees, setAmountRupees] = useState('180.00');
  const [description, setDescription] = useState('Filter Coffee & Snacks');
  const [selectedKioskId, setSelectedKioskId] = useState('');
  const [webhookUrl, setWebhookUrl] = useState('https://merchant.example.invalid/webhooks/payo');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  async function refreshAll() {
    try {
      const [p, reqs, txs, eps, dels] = await Promise.all([
        payoApi.getMerchantProfile(token),
        payoApi.listMerchantRequests(token),
        payoApi.listMerchantTransactions(token),
        payoApi.listWebhooks(token),
        payoApi.listWebhookDeliveries(token)
      ]);
      setProfile(p);
      if (!selectedKioskId && p.kiosks.length > 0) {
        setSelectedKioskId(p.kiosks[0].id);
      }
      setRequests(reqs);
      setTransactions(txs.content);
      setWebhooks(eps);
      setDeliveries(dels);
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
        kioskId: selectedKioskId || undefined
      });
      setInfo(`Created request ${created.publicId} for ${formatMoney(created.amountMinor, created.currency)}`);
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
      const frame = await cameraAdapter.captureTestFrame();
      const frames = frame.frameDataUrl ? [frame.frameDataUrl] : ['SIM_FRAME:SANDBOX_DEMO:FRAME1'];
      const res = await payoApi.verifyPaymentRequestFace(token, requestId, frames);
      setVerificationBanner(`${res.result} (liveness=${res.livenessResult}): ${res.message}`);
      await refreshAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Face verification failed; use non-face fallback.');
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

  return (
    <div className="grid-two">
      <section className="card">
        <div className="section-head">
          <div>
            <h2>{profile?.businessName ?? 'Merchant Kiosk'}</h2>
            <p className="muted">
              {profile?.publicId} · KYB: {profile?.kybStatus} · Settlement (Simulated):{' '}
              <strong>{formatMoney(profile?.settlementBalanceMinor ?? 0, profile?.currency ?? 'INR')}</strong>
            </p>
          </div>
          <button type="button" className="btn btn-secondary" onClick={() => void refreshAll()}>
            Refresh
          </button>
        </div>

        {error && <div className="alert alert-error">{error}</div>}
        {info && <div className="alert alert-success">{info}</div>}

        <form onSubmit={handleCreateRequest} className="stack">
          <h3>Create Expiring Payment Request</h3>
          <div className="row">
            <label className="grow">
              Amount (INR)
              <input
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
            Bill Description
            <input
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              required
              placeholder="Order #102 (use [SIMULATE_TIMEOUT] to test pending reconciliation)"
            />
          </label>
          <button type="submit" className="btn btn-primary">
            Create Canonical Bill
          </button>
        </form>

        <div className="divider" />

        <div className="camera-box">
          <div className="section-head">
            <h3>Kiosk Camera Adapter ({cameraStatus.state})</h3>
            <select
              aria-label="Camera Adapter Mode"
              value={adapterMode}
              onChange={(e) => void switchAdapter(e.target.value as 'fake' | 'webcam')}
            >
              <option value="fake">FakeCameraAdapter (Sandbox Tests)</option>
              <option value="webcam">Browser Webcam (getUserMedia)</option>
            </select>
          </div>
          {adapterMode === 'webcam' && (
            <video
              ref={videoRef}
              muted
              playsInline
              style={{ width: '100%', maxHeight: 220, borderRadius: 8, background: '#0f172a', marginBottom: 8 }}
            />
          )}
          <p className="muted">{cameraStatus.message}</p>
          {verificationBanner && <div className="alert alert-success">{verificationBanner}</div>}
          <div className="row wrap">
            <button type="button" className="btn btn-secondary" onClick={() => void startCamera()}>
              Start / Recover Camera
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => void testCapture()}>
              Capture Test Frame
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => void cameraAdapter.stop().then(setCameraStatus)}>
              Stop Camera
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
        </div>
      </section>

      <section className="card">
        <h3>Payment Requests (Authoritative Backend State)</h3>
        {requests.length === 0 ? (
          <p className="muted">No payment requests yet.</p>
        ) : (
          <div className="list">
            {requests.slice(0, 6).map((pr) => (
              <div key={pr.id} className="list-item">
                <div>
                  <strong>{pr.publicId}</strong> · {formatMoney(pr.amountMinor, pr.currency)}
                  <div className="muted small">
                    {pr.description} · Expires {new Date(pr.expiresAt).toLocaleTimeString()}
                  </div>
                </div>
                <div className="row">
                  <span className={`pill status-${pr.status}`}>{pr.status}</span>
                  {(pr.status === 'CREATED' || pr.status === 'AWAITING_APPROVAL') && (
                    <>
                      <button type="button" className="btn btn-secondary" onClick={() => void handleVerifyFace(pr.id)}>
                        Verify Face
                      </button>
                      <button type="button" className="btn btn-secondary" onClick={() => void handleCancel(pr.id)}>
                        Cancel
                      </button>
                    </>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}

        <div className="divider" />

        <h3>Received Transactions &amp; Refunds</h3>
        {transactions.length === 0 ? (
          <p className="muted">No transactions recorded yet.</p>
        ) : (
          <div className="list">
            {transactions.slice(0, 6).map((tx) => (
              <div key={tx.id} className="list-item">
                <div>
                  <strong>{tx.referenceCode}</strong> · {formatMoney(tx.amountMinor, tx.currency)}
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

        <div className="divider" />

        <h3>Signed Webhooks (Sandbox Log)</h3>
        <form onSubmit={handleRegisterWebhook} className="row">
          <input
            className="grow"
            type="url"
            value={webhookUrl}
            onChange={(e) => setWebhookUrl(e.target.value)}
            required
          />
          <button type="submit" className="btn btn-secondary">
            Add Endpoint
          </button>
        </form>
        <div className="muted small">
          Active endpoints: {webhooks.length} · Recorded signed deliveries: {deliveries.length}
        </div>
      </section>
    </div>
  );
}
