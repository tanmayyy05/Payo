import { useEffect, useState } from 'react';
import { PayoLogo, ShieldCheckIcon } from './components/Icons';
import { AdminPortalPage } from './pages/AdminPortalPage';
import { AuthPage } from './pages/AuthPage';
import { CustomerPortalPage } from './pages/CustomerPortalPage';
import { MerchantKioskPage } from './pages/MerchantKioskPage';
import { payoApi } from './services/api';
import { AuthResponse, UserSummary } from './types/payo';

const STORAGE_KEY = 'payo_sandbox_token';

export function App() {
  const [token, setToken] = useState<string | null>(() => sessionStorage.getItem(STORAGE_KEY));
  const [user, setUser] = useState<UserSummary | null>(null);
  const [checking, setChecking] = useState(Boolean(token));

  useEffect(() => {
    if (!token) {
      setChecking(false);
      return;
    }
    payoApi
      .me(token)
      .then(setUser)
      .catch(() => {
        sessionStorage.removeItem(STORAGE_KEY);
        setToken(null);
        setUser(null);
      })
      .finally(() => setChecking(false));
  }, [token]);

  function handleAuth(auth: AuthResponse) {
    sessionStorage.setItem(STORAGE_KEY, auth.accessToken);
    setToken(auth.accessToken);
    setUser(auth.user);
  }

  function handleLogout() {
    sessionStorage.removeItem(STORAGE_KEY);
    setToken(null);
    setUser(null);
  }

  if (checking) {
    return <div className="center-note">Restoring Payo Sandbox session...</div>;
  }

  if (!token || !user) {
    return <AuthPage onAuthenticated={handleAuth} />;
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="row">
            <div className="brand-lockup">
              <PayoLogo size={30} />
              <strong className="brand-name">PAYO</strong>
            </div>
            <span className="pill pill-warn">
              <ShieldCheckIcon />
              SANDBOX MODE · NOT LIVE MONEY
            </span>
          </div>
          <div className="row wrap">
            <div className="user-chip">
              <span>{user.fullName}</span>
              <span className="pill pill-brand">{user.role}</span>
              <span className="mono small">{user.publicId}</span>
            </div>
            <button type="button" className="btn btn-ghost-light" onClick={handleLogout}>
              Sign Out
            </button>
          </div>
        </div>
      </header>

      <main className="main-content">
        {user.role === 'MERCHANT' && <MerchantKioskPage token={token} />}
        {user.role === 'CUSTOMER' && <CustomerPortalPage token={token} />}
        {user.role === 'ADMIN' && <AdminPortalPage token={token} />}
      </main>
    </div>
  );
}

export default App;
