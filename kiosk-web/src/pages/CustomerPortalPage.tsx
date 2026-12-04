import { useEffect, useState } from 'react';
import { ApiClientError, payoApi } from '../services/api';
import { ApprovalMethod, formatMoney, PaymentRequestView, TransactionView, WalletSummary } from '../types/payo';

interface CustomerPortalPageProps {
  token: string;
}

export function CustomerPortalPage({ token }: CustomerPortalPageProps) {
  const [wallet, setWallet] = useState<WalletSummary | null>(null);
  const [pending, setPending] = useState<PaymentRequestView[]>([]);
  const [transactions, setTransactions] = useState<TransactionView[]>([]);
  const [pin, setPin] = useState('1234');
  const [approvalMethod, setApprovalMethod] = useState<ApprovalMethod>('PIN_FALLBACK');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  async function refreshAll() {
    try {
      const [w, p, txs] = await Promise.all([
        payoApi.getWallet(token),
        payoApi.listPendingRequests(token),
        payoApi.getCustomerTransactions(token)
      ]);
      setWallet(w);
      setPending(p);
      setTransactions(txs.content);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Failed to load customer wallet');
    }
  }

  useEffect(() => {
    void refreshAll();
  }, [token]);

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

  return (
    <div className="grid-two">
      <section className="card">
        <div className="section-head">
          <div>
            <h2>Customer Sandbox Wallet</h2>
            <p className="muted">Simulated test currency only · Double-entry ledger backed</p>
          </div>
          <button type="button" className="btn btn-secondary" onClick={() => void refreshAll()}>
            Refresh
          </button>
        </div>

        <div className="balance-box">
          <div className="muted small">Available Simulated Balance</div>
          <div className="balance-value">{formatMoney(wallet?.balanceMinor ?? 0, wallet?.currency ?? 'INR')}</div>
          <button type="button" className="btn btn-primary" onClick={() => void handleTopup()}>
            + Add INR 500.00 Sandbox Funds
          </button>
        </div>

        {error && <div className="alert alert-error">{error}</div>}
        {info && <div className="alert alert-success">{info}</div>}

        <div className="divider" />

        <h3>Explicit Approval Controls (Non-Face Fallback)</h3>
        <div className="row">
          <label className="grow">
            Approval Method
            <select value={approvalMethod} onChange={(e) => setApprovalMethod(e.target.value as ApprovalMethod)}>
              <option value="PIN_FALLBACK">Fallback PIN + Authenticated Session</option>
              <option value="APP_SESSION">Authenticated App Session</option>
            </select>
          </label>
          {approvalMethod === 'PIN_FALLBACK' && (
            <label className="grow">
              PIN
              <input value={pin} onChange={(e) => setPin(e.target.value)} type="password" placeholder="1234" />
            </label>
          )}
        </div>

        <h3>Pending Merchant Payment Requests</h3>
        {pending.length === 0 ? (
          <p className="muted">No active payment requests waiting for approval.</p>
        ) : (
          <div className="list">
            {pending.map((pr) => (
              <div key={pr.id} className="list-item">
                <div>
                  <strong>{pr.merchantName}</strong> · {formatMoney(pr.amountMinor, pr.currency)}
                  <div className="muted small">
                    {pr.publicId} · {pr.description} · Expires {new Date(pr.expiresAt).toLocaleTimeString()}
                  </div>
                </div>
                <div className="row">
                  <button type="button" className="btn btn-primary" onClick={() => void handleApprove(pr)}>
                    Approve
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

      <section className="card">
        <h3>Transaction History &amp; Receipts</h3>
        {transactions.length === 0 ? (
          <p className="muted">No transactions yet.</p>
        ) : (
          <div className="list">
            {transactions.map((tx) => (
              <div key={tx.id} className="list-item">
                <div>
                  <strong>{tx.merchantName}</strong> · {formatMoney(tx.amountMinor, tx.currency)}
                  <div className="muted small">
                    Ref: {tx.referenceCode} · Ledger: {tx.ledgerTransactionId ? 'Posted' : 'None'} ·{' '}
                    {new Date(tx.createdAt).toLocaleString()}
                  </div>
                </div>
                <span className={`pill status-${tx.status}`}>{tx.status}</span>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
