import { useEffect, useState } from 'react';
import { ApiClientError, payoApi } from '../services/api';
import { AdminOverviewResponse, AuditEvent, formatMoney } from '../types/payo';

interface AdminPortalPageProps {
  token: string;
}

export function AdminPortalPage({ token }: AdminPortalPageProps) {
  const [overview, setOverview] = useState<AdminOverviewResponse | null>(null);
  const [audits, setAudits] = useState<AuditEvent[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function refreshAll() {
    setError(null);
    try {
      const [ov, au] = await Promise.all([payoApi.getAdminOverview(token), payoApi.getAuditEvents(token)]);
      setOverview(ov);
      setAudits(au.content);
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

  return (
    <div className="stack">
      <section className="card">
        <div className="section-head">
          <div>
            <h2>Operations &amp; Audit Console</h2>
            <p className="muted">Admin access excludes raw biometric templates/images by design.</p>
          </div>
          <button type="button" className="btn btn-secondary" onClick={() => void refreshAll()}>
            Refresh
          </button>
        </div>

        {error && <div className="alert alert-error">{error}</div>}

        {overview && (
          <div className="kpi-grid">
            <div className="kpi">
              <div className="muted small">Live Payment Mode</div>
              <strong>{overview.liveModeEnabled ? 'ENABLED' : 'DISABLED (Sandbox)'}</strong>
            </div>
            <div className="kpi">
              <div className="muted small">Double-Entry Reconciliation</div>
              <strong>{overview.ledgerBalanced ? 'BALANCED (Zero-Sum)' : 'MISMATCH'}</strong>
            </div>
            <div className="kpi">
              <div className="muted small">Users / Merchants</div>
              <strong>
                {overview.totalUsers} / {overview.totalMerchants}
              </strong>
            </div>
            <div className="kpi">
              <div className="muted small">Transactions</div>
              <strong>{overview.totalTransactions}</strong>
            </div>
          </div>
        )}
      </section>

      <div className="grid-two">
        <section className="card">
          <h3>Accounts &amp; Pending Reconciliation</h3>
          <div className="list">
            {overview?.users.map((u) => (
              <div key={u.id} className="list-item">
                <div>
                  <strong>{u.fullName}</strong> ({u.role})
                  <div className="muted small">
                    {u.publicId} · {u.email}
                  </div>
                </div>
                <div className="row">
                  <span className="pill">{u.status}</span>
                  {u.role !== 'ADMIN' && (
                    <button type="button" className="btn btn-secondary" onClick={() => void toggleStatus(u.id, u.status)}>
                      {u.status === 'ACTIVE' ? 'Suspend' : 'Activate'}
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>

          <div className="divider" />
          <h3>Recent Transactions</h3>
          <div className="list">
            {overview?.recentTransactions.slice(0, 8).map((tx) => (
              <div key={tx.id} className="list-item">
                <div>
                  <strong>{tx.referenceCode}</strong> · {formatMoney(tx.amountMinor, tx.currency)}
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

        <section className="card">
          <h3>Audit Events</h3>
          <div className="list">
            {audits.map((a) => (
              <div key={a.id} className="list-item">
                <div>
                  <strong>{a.eventType}</strong> · {a.outcome}
                  <div className="muted small">
                    {a.summary} · {a.actorRole ?? 'SYSTEM'} · {new Date(a.createdAt).toLocaleTimeString()}
                  </div>
                </div>
              </div>
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}
