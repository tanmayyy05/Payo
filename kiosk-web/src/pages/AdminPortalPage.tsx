import { useEffect, useState } from 'react';
import { RefreshIcon, ShieldCheckIcon } from '../components/Icons';
import { ApiClientError, payoApi } from '../services/api';
import {
  AdminOverviewResponse,
  AuditEvent,
  Dispute,
  formatMoney,
  ProviderReconciliationRun
} from '../types/payo';

interface AdminPortalPageProps {
  token: string;
}

type AdminTab = 'operations' | 'accounts' | 'audit';

export function AdminPortalPage({ token }: AdminPortalPageProps) {
  const [activeTab, setActiveTab] = useState<AdminTab>('operations');
  const [overview, setOverview] = useState<AdminOverviewResponse | null>(null);
  const [audits, setAudits] = useState<AuditEvent[]>([]);
  const [disputes, setDisputes] = useState<Dispute[]>([]);
  const [reconRuns, setReconRuns] = useState<ProviderReconciliationRun[]>([]);
  const [info, setInfo] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function refreshAll() {
    setError(null);
    try {
      const [ov, au, dsps, runs] = await Promise.all([
        payoApi.getAdminOverview(token),
        payoApi.getAuditEvents(token),
        payoApi.listDisputes(token),
        payoApi.listReconciliationRuns(token)
      ]);
      setOverview(ov);
      setAudits(au.content);
      setDisputes(dsps);
      setReconRuns(runs);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Failed to load admin overview');
    }
  }

  useEffect(() => {
    void refreshAll();
  }, [token]);

  async function toggleStatus(userId: string, current: 'ACTIVE' | 'SUSPENDED') {
    try {
      await payoApi.updateUserStatus(token, userId, current === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE');
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Status update failed');
    }
  }

  async function reconcile(txId: string, succeeded: boolean) {
    try {
      await payoApi.reconcileTransaction(token, txId, succeeded, succeeded ? 'Admin sandbox confirm' : 'Admin sandbox fail');
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Reconciliation failed');
    }
  }

  async function handleRunReconciliation() {
    setError(null);
    setInfo(null);
    try {
      const run = await payoApi.runReconciliation(token);
      setInfo(run.summary);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Reconciliation job failed');
    }
  }

  async function handleResolveDispute(disputeId: string, refundCustomer: boolean) {
    setError(null);
    setInfo(null);
    try {
      const detail = await payoApi.resolveDispute(
        token,
        disputeId,
        refundCustomer,
        refundCustomer ? 'Resolved with compensating refund' : 'Upheld merchant transaction'
      );
      setInfo(`Dispute ${detail.dispute.referenceCode} -> ${detail.dispute.status}`);
      await refreshAll();
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Dispute resolution failed');
    }
  }

  return (
    <div className="stack-lg">
      <section className="card">
        <div className="section-head">
          <div>
            <h2>Operations &amp; Audit Console</h2>
            <p className="muted small">
              Admin access excludes raw biometric templates &amp; images by design.
            </p>
          </div>
          <div className="row wrap">
            <button type="button" className="btn btn-primary" onClick={() => void handleRunReconciliation()}>
              <ShieldCheckIcon />
              Run Reconciliation Job
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => void refreshAll()}>
              <RefreshIcon />
              Refresh
            </button>
          </div>
        </div>

        {error && <div className="alert alert-error">{error}</div>}
        {info && <div className="alert alert-success">{info}</div>}

        {overview && (
          <div className="kpi-grid">
            <div className="kpi">
              <div className="kpi-label">Live Payment Mode</div>
              <div className="kpi-value">{overview.liveModeEnabled ? 'ENABLED' : 'DISABLED'}</div>
            </div>
            <div className="kpi">
              <div className="kpi-label">Ledger Zero-Sum</div>
              <div className="kpi-value" style={{ color: overview.ledgerBalanced ? 'var(--ok-text)' : 'var(--err-text)' }}>
                {overview.ledgerBalanced ? 'BALANCED' : 'MISMATCH'}
              </div>
            </div>
            <div className="kpi">
              <div className="kpi-label">Users / Merchants</div>
              <div className="kpi-value num">
                {overview.totalUsers} / {overview.totalMerchants}
              </div>
            </div>
            <div className="kpi">
              <div className="kpi-label">Transactions</div>
              <div className="kpi-value num">{overview.totalTransactions}</div>
            </div>
          </div>
        )}
      </section>

      <div className="nav-tabs" role="tablist">
        <button
          type="button"
          className={activeTab === 'operations' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('operations')}
        >
          Disputes &amp; Reconciliation ({disputes.length})
        </button>
        <button
          type="button"
          className={activeTab === 'accounts' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('accounts')}
        >
          Accounts &amp; Transactions
        </button>
        <button
          type="button"
          className={activeTab === 'audit' ? 'nav-tab active' : 'nav-tab'}
          onClick={() => setActiveTab('audit')}
        >
          Audit Trail ({audits.length})
        </button>
      </div>

      {activeTab === 'operations' && (
        <div className="grid-two">
          <section className="card">
            <h3>Disputes Queue</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Resolve with compensating ledger reversal or uphold</p>
            {disputes.length === 0 ? (
              <p className="muted small">No disputes recorded.</p>
            ) : (
              <div className="list">
                {disputes.map((d) => (
                  <div key={d.id} className="list-item">
                    <div>
                      <strong className="mono">{d.referenceCode}</strong> ·{' '}
                      <span className="num">{formatMoney(d.amountMinor, d.currency)}</span> ({d.reasonCode})
                      <div className="muted small">{d.description}</div>
                    </div>
                    <div className="row wrap">
                      <span className={`pill status-${d.status}`}>{d.status}</span>
                      {(d.status === 'OPEN' || d.status === 'MERCHANT_RESPONDED' || d.status === 'UNDER_REVIEW') && (
                        <>
                          <button type="button" className="btn btn-primary" onClick={() => void handleResolveDispute(d.id, true)}>
                            Refund Customer
                          </button>
                          <button type="button" className="btn btn-secondary" onClick={() => void handleResolveDispute(d.id, false)}>
                            Uphold Merchant
                          </button>
                        </>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>

          <section className="card">
            <h3>Reconciliation Run History</h3>
            <p className="muted small" style={{ marginBottom: 12 }}>Automated checks on PENDING_RECONCILIATION items</p>
            {reconRuns.length === 0 ? (
              <p className="muted small">No reconciliation runs executed yet.</p>
            ) : (
              <div className="list">
                {reconRuns.map((r) => (
                  <div key={r.id} className="list-item">
                    <div>
                      <strong>{r.providerCode}</strong> · Checked {r.checkedCount} / Reconciled {r.reconciledCount}
                      <div className="muted small">{r.summary}</div>
                    </div>
                    <span className={`pill ${r.ledgerBalanced ? 'status-SUCCEEDED' : 'status-FAILED'}`}>
                      {r.ledgerBalanced ? 'BALANCED' : 'ALERT'}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {activeTab === 'accounts' && (
        <div className="grid-two">
          <section className="card">
            <h3>Platform Accounts</h3>
            <div className="list" style={{ marginTop: 12 }}>
              {overview?.users.map((u) => (
                <div key={u.id} className="list-item">
                  <div>
                    <strong>{u.fullName}</strong> <span className="pill">{u.role}</span>
                    <div className="muted small">
                      <span className="mono">{u.publicId}</span> · {u.email}
                    </div>
                  </div>
                  <div className="row">
                    <span className={`pill status-${u.status}`}>{u.status}</span>
                    {u.role !== 'ADMIN' && (
                      <button type="button" className="btn btn-secondary" onClick={() => void toggleStatus(u.id, u.status)}>
                        {u.status === 'ACTIVE' ? 'Suspend' : 'Activate'}
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </section>

          <section className="card">
            <h3>Recent Transactions</h3>
            <div className="list" style={{ marginTop: 12 }}>
              {overview?.recentTransactions.slice(0, 12).map((tx) => (
                <div key={tx.id} className="list-item">
                  <div>
                    <strong className="mono">{tx.referenceCode}</strong> ·{' '}
                    <span className="num">{formatMoney(tx.amountMinor, tx.currency)}</span>
                    <div className="muted small">{tx.merchantName}</div>
                  </div>
                  <div className="row">
                    <span className={`pill status-${tx.status}`}>{tx.status}</span>
                    {tx.status === 'PENDING_RECONCILIATION' && (
                      <>
                        <button type="button" className="btn btn-primary" onClick={() => void reconcile(tx.id, true)}>
                          Confirm
                        </button>
                        <button type="button" className="btn btn-warn" onClick={() => void reconcile(tx.id, false)}>
                          Fail
                        </button>
                      </>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </section>
        </div>
      )}

      {activeTab === 'audit' && (
        <section className="card">
          <h3>Immutable Security &amp; Operational Audit Trail</h3>
          <div className="list" style={{ marginTop: 12 }}>
            {audits.map((a) => (
              <div key={a.id} className="list-item">
                <div>
                  <strong>{a.eventType}</strong> · <span className="pill">{a.outcome}</span>
                  <div className="muted small">
                    {a.summary} · {a.actorRole ?? 'SYSTEM'} · {new Date(a.createdAt).toLocaleString()}
                  </div>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
