import { FormEvent, useState } from 'react';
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
    <div className="auth-shell">
      <div className="card auth-card">
        <div className="badge-row">
          <span className="pill pill-warn">SANDBOX MVP · SIMULATED FUNDS ONLY</span>
        </div>
        <h1>Payo Platform</h1>
        <p className="muted">
          Sign in to access the Merchant Kiosk, Customer Sandbox Wallet &amp; Approval Console, or Ops Admin Portal.
        </p>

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
                  <option value="CUSTOMER">Customer</option>
                  <option value="MERCHANT">Merchant</option>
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
            Email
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

          <button type="submit" className="btn btn-primary" disabled={loading}>
            {loading ? 'Working...' : mode === 'login' ? 'Sign In' : 'Create Sandbox Account'}
          </button>
        </form>

        <div className="demo-box">
          <div className="demo-title">Seeded Sandbox Accounts (Local Dev)</div>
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
    </div>
  );
}
