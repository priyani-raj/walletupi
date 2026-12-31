import { useCallback, useEffect, useRef, useState } from 'react';
import { api, setToken, setUnauthorizedHandler, SESSION_EXPIRED } from './api';
import { formatMoney } from './format';
import { loadSession, saveSession } from './storage';
import AuthPanel from './components/AuthPanel.jsx';
import SendMoney from './components/SendMoney.jsx';
import AddFunds from './components/AddFunds.jsx';
import History from './components/History.jsx';
import Notice from './components/Notice.jsx';

export default function App() {
  const [session, setSession] = useState(() => {
    const saved = loadSession(); // null when missing or already expired
    setToken(saved?.token ?? null);
    return saved;
  });
  const user = session?.user ?? null;
  const [balance, setBalance] = useState(null);
  const [version, setVersion] = useState(0); // bump to refresh balance + history
  const [notice, setNotice] = useState(null);
  const balanceRef = useRef(null);
  useEffect(() => {
    balanceRef.current = balance;
  }, [balance]);

  const signIn = (s) => {
    setToken(s.token);
    saveSession(s);
    setNotice(null);
    setSession(s);
  };
  const signOut = useCallback((message) => {
    setToken(null);
    saveSession(null);
    setSession(null);
    setBalance(null);
    setNotice(typeof message === 'string' ? { kind: 'info', text: message } : null);
  }, []);

  // If the API ever answers 401 (token expired), return to the sign-in screen.
  useEffect(() => {
    setUnauthorizedHandler(() => signOut(SESSION_EXPIRED));
  }, [signOut]);

  const refresh = useCallback(() => setVersion((v) => v + 1), []);
  // Forms report errors through this. An expired session is already announced by signOut, so don't repeat it as a red error.
  const notify = useCallback((n) => {
    if (n?.text !== SESSION_EXPIRED) setNotice(n);
  }, []);

  useEffect(() => {
    if (!user) return undefined;
    let cancelled = false;
    api
      .wallet(user.id)
      .then((w) => !cancelled && setBalance(w.balance))
      .catch((e) => {
        if (cancelled) return;
        if (e.status === 404 || e.status === 403) signOut(); // account gone (e.g. in-memory DB restarted)
        else if (e.status !== 401) setNotice({ kind: 'error', text: e.message });
      });
    return () => {
      cancelled = true;
    };
  }, [user, version]);

  // Keep the balance live when it changes elsewhere (another tab, another device, a payment someone sent you):
  // check every 5 seconds while the tab is visible, and immediately when you return to it.
  // If the server's balance differs from what is shown, refresh balance and history together.
  useEffect(() => {
    if (!user) return undefined;
    const check = () => {
      if (document.visibilityState !== 'visible') return;
      api
        .wallet(user.id)
        .then((w) => {
          if (balanceRef.current !== null && w.balance !== balanceRef.current) setVersion((v) => v + 1);
        })
        .catch(() => {});
    };
    const timer = setInterval(check, 5000);
    document.addEventListener('visibilitychange', check);
    window.addEventListener('focus', check);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', check);
      window.removeEventListener('focus', check);
    };
  }, [user]);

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
            <button className="link" onClick={() => signOut()}>
              Sign out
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
              <AddFunds user={user} onDone={refresh} setNotice={notify} />
              <SendMoney user={user} onDone={refresh} setNotice={notify} />
            </div>

            <History userId={user.id} version={version} />
          </>
        )}
      </main>

      {user && <footer className="foot">Signed in with a JWT that expires after an hour. You can only view and move money from your own wallet.</footer>}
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
