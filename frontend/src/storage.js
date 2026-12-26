// The API has no "list users" or login endpoint, so the browser remembers accounts it has seen.
// Everything is wrapped in try/catch: storage can be blocked (private windows, strict settings).
const CURRENT = 'wallet.current';
const KNOWN = 'wallet.known';

function read(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}
function write(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    /* ignore */
  }
}

export const loadCurrent = () => read(CURRENT, null);
export const saveCurrent = (user) => write(CURRENT, user);
export const loadKnown = () => read(KNOWN, []);
export function remember(user) {
  const rest = loadKnown().filter((u) => u.id !== user.id);
  write(KNOWN, [user, ...rest].slice(0, 6));
}
