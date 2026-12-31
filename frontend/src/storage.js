// The session ({ token, user }) lives in localStorage so a reload keeps you signed in.
// Trade-off: any script on the page could read it, which is why the app ships no third-party scripts.
// Every access is wrapped in try/catch: storage can be blocked (private windows, strict settings).
const KEY = 'wallet.session';

// Reads the "exp" claim of a JWT so an expired token is dropped before it is ever sent.
function expiresAt(token) {
  try {
    const part = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    return JSON.parse(atob(part)).exp * 1000;
  } catch {
    return 0;
  }
}

export function loadSession() {
  try {
    const raw = localStorage.getItem(KEY);
    const session = raw ? JSON.parse(raw) : null;
    if (!session?.token || !session?.user || expiresAt(session.token) <= Date.now()) return null;
    return session;
  } catch {
    return null;
  }
}

export function saveSession(session) {
  try {
    if (session) localStorage.setItem(KEY, JSON.stringify(session));
    else localStorage.removeItem(KEY);
  } catch {
    /* ignore */
  }
}
