import { useCallback, useEffect, useState } from 'react';
import { api } from './api';
import { formatMoney } from './format';
import { loadCurrent, saveCurrent, remember } from './storage';
import AuthPanel from './components/AuthPanel.jsx';
import SendMoney from './components/SendMoney.jsx';
import AddFunds from './components/AddFunds.jsx';
import History from './components/History.jsx';
import Notice from './components/Notice.jsx';

export default function App() {
  const [user, setUser] = useState(loadCurrent);
  const [balance, setBalance] = useState(null);
  const [version, setVersion] = useState(0); // bump to refresh balance + history
  const [notice, setNotice] = useState(null);

  const signIn = (u) => {
    remember(u);
    saveCurrent(u);
    setNotice(null);
    setUser(u);
  };
  const signOut = () => {
    saveCurrent(null);
    setUser(null);
    setBalance(null);
    setNotice(null);
  };
  const refresh = useCallback(() => setVersion((v) => v + 1), []);

  useEffect(() => {
    if (!user) return undefined;
    let cancelled = false;
    api
      .wallet(user.id)
      .then((w) => !cancelled && setBalance(w.balance))
      .catch((e) => {
        if (cancelled) return;
        if (e.status === 404) signOut(); // the saved account no longer exists (e.g. in-memory DB restarted)
        else setNotice({ kind: 'error', text: e.message });
      });
    return () => {
      cancelled = true;
    };
  }, [user, version]);

  return (
    <div className="shell">
      <header className="topbar">
        <div className="brand">
          <span className="logo" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round">
              <path d="M4 9h16v10H4z M4 9l3-3h10l3 3" />
            </svg>
          </span>
          Wallet
        </div>
        {user && (
          <div className="who">
            <span>
              {user.name} <span className="muted">#{user.id}</span>
            </span>
            <button className="link" onClick={signOut}>
              Switch account
            </button>
          </div>
        )}
      </header>

      <main>
        <Notice notice={notice} onClose={() => setNotice(null)} />

        {!user ? (
          <AuthPanel onSignedIn={signIn} />
        ) : (
          <>
            <section className="card balance" aria-label="Balance">
              <div className="label">Available balance</div>
              <div className="amount" data-testid="balance">
                {balance === null ? '—' : formatMoney(balance)}
              </div>
              <CopyId id={user.id} />
            </section>

            <div className="grid">
              <AddFunds user={user} onDone={refresh} setNotice={setNotice} />
              <SendMoney user={user} onDone={refresh} setNotice={setNotice} />
            </div>

            <History userId={user.id} version={version} />
          </>
        )}
      </main>

      <footer className="foot">Demo app: no sign-in is enforced by the API, so anyone with an ID can act as that user.</footer>
    </div>
  );
}

function CopyId({ id }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(String(id));
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      /* clipboard unavailable */
    }
  };
  return (
    <div className="hint">
      Your user ID is <strong>{id}</strong>. Share it so others can send you money.{' '}
      <button className="link" onClick={copy}>
        {copied ? 'Copied' : 'Copy ID'}
      </button>
    </div>
  );
}
