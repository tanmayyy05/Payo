import { FormEvent, useState } from 'react';
import { PayoLogo, ShieldCheckIcon } from '../components/Icons';
import { ApiClientError, payoApi } from '../services/api';
import { AuthResponse } from '../types/payo';

interface AuthPageProps {
  onAuthenticated: (auth: AuthResponse) => void;
}

export function AuthPage({ onAuthenticated }: AuthPageProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [email, setEmail] = useState('merchant@payo.sandbox');
  const [password, setPassword] = useState('PayoDemo@123');
  const [fullName, setFullName] = useState('');
  const [role, setRole] = useState<'CUSTOMER' | 'MERCHANT'>('CUSTOMER');
  const [businessName, setBusinessName] = useState('');
  const [pin, setPin] = useState('1234');
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const auth =
        mode === 'login'
          ? await payoApi.login(email, password)
          : await payoApi.register({
              fullName,
              email,
              password,
              role,
              businessName: role === 'MERCHANT' ? businessName : undefined,
              pin: role === 'CUSTOMER' ? pin : undefined
            });
      onAuthenticated(auth);
    } catch (err) {
      setError(err instanceof ApiClientError ? `${err.code}: ${err.message}` : 'Authentication failed');
    } finally {
      setLoading(false);
    }
  }

  function fillDemo(demoEmail: string, demoPassword: string) {
    setMode('login');
    setEmail(demoEmail);
    setPassword(demoPassword);
    setError(null);
  }

  return (
    <div className="auth-split">
      <section className="auth-hero">
        <div>
          <div className="brand-lockup">
            <PayoLogo size={36} />
            <strong className="brand-name">PAYO PLATFORM</strong>
          </div>
          <h1>India-First Contactless &amp; Face Checkout</h1>
          <p className="auth-hero-sub">
            A safe, phase-driven payment sandbox combining merchant POS kiosks, opt-in webcam verification,
            explicit customer approval, and an immutable double-entry INR ledger.
          </p>

          <div className="feature-grid">
            <div className="feature-tile">
              <strong>Double-Entry Ledger</strong>
              <span>Atomic ACID postings in integer paise with zero-sum reconciliation.</span>
            </div>
            <div className="feature-tile">
              <strong>Protected Face Signals</strong>
              <span>AES-256-GCM templates, liveness checks, instant revocation &amp; PIN fallback.</span>
            </div>
            <div className="feature-tile">
              <strong>Provider &amp; Ops Ready</strong>
              <span>Sandbox UPI/PA adapters, signed HMAC webhooks, and dispute reversals.</span>
            </div>
          </div>
        </div>

        <div className="row wrap">
          <span className="pill pill-warn">
            <ShieldCheckIcon />
            SANDBOX MVP · SIMULATED FUNDS ONLY
          </span>
          <span className="small" style={{ color: '#94a3b8' }}>
            Live payment rails disabled by default
          </span>
        </div>
      </section>

      <section className="auth-form-pane">
        <div className="auth-card">
          <div className="section-head" style={{ marginBottom: 4 }}>
            <div>
              <h2>{mode === 'login' ? 'Welcome back' : 'Create sandbox account'}</h2>
              <p className="muted small">
                Access Merchant Kiosk, Customer Wallet, or Admin Operations
              </p>
            </div>
          </div>

          <div className="tabs">
            <button
              type="button"
              className={mode === 'login' ? 'tab active' : 'tab'}
              onClick={() => setMode('login')}
            >
              Sign In
            </button>
            <button
              type="button"
              className={mode === 'register' ? 'tab active' : 'tab'}
              onClick={() => setMode('register')}
            >
              Register Sandbox Account
            </button>
          </div>

          <form onSubmit={handleSubmit} className="stack">
            {mode === 'register' && (
              <>
                <label>
                  Full Name
                  <input
                    value={fullName}
                    onChange={(e) => setFullName(e.target.value)}
                    required
                    placeholder="Priya Sharma"
                  />
                </label>
                <label>
                  Account Role
                  <select value={role} onChange={(e) => setRole(e.target.value as 'CUSTOMER' | 'MERCHANT')}>
                    <option value="CUSTOMER">Customer Wallet</option>
                    <option value="MERCHANT">Merchant Kiosk</option>
                  </select>
                </label>
                {role === 'MERCHANT' && (
                  <label>
                    Business Name
                    <input
                      value={businessName}
                      onChange={(e) => setBusinessName(e.target.value)}
                      required
                      placeholder="Green Leaf Grocers"
                    />
                  </label>
                )}
                {role === 'CUSTOMER' && (
                  <label>
                    Fallback Approval PIN (4-6 digits)
                    <input
                      value={pin}
                      onChange={(e) => setPin(e.target.value)}
                      pattern="[0-9]{4,6}"
                      placeholder="1234"
                    />
                  </label>
                )}
              </>
            )}

            <label>
              Email Address
              <input
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </label>

            <label>
              Password
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                minLength={8}
              />
            </label>

            {error && <div className="alert alert-error">{error}</div>}

            <button type="submit" className="btn btn-primary" disabled={loading} style={{ width: '100%', padding: '11px 16px' }}>
              {loading ? 'Authenticating...' : mode === 'login' ? 'Sign In to Workspace' : 'Create Sandbox Account'}
            </button>
          </form>

          <div className="demo-box">
            <div className="demo-title">One-Click Seeded Sandbox Accounts</div>
            <div className="demo-actions">
              <button type="button" className="btn btn-secondary" onClick={() => fillDemo('merchant@payo.sandbox', 'PayoDemo@123')}>
                Merchant Demo
              </button>
              <button type="button" className="btn btn-secondary" onClick={() => fillDemo('customer@payo.sandbox', 'PayoDemo@123')}>
                Customer Demo (PIN 1234)
              </button>
              <button type="button" className="btn btn-secondary" onClick={() => fillDemo('admin@payo.sandbox', 'PayoAdmin@123')}>
                Admin Demo
              </button>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}
