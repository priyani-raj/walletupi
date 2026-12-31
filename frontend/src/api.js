// Thin client for the Wallet API. Every error carries the server's {"error": "..."} message.
export const SESSION_EXPIRED = 'Your session expired. Please sign in again.';
let token = null;
let onUnauthorized = () => {};

export const setToken = (t) => {
  token = t;
};
export const setUnauthorizedHandler = (fn) => {
  onUnauthorized = fn;
};

async function request(path, { method = 'GET', body, headers = {}, auth = true } = {}) {
  let res;
  try {
    res = await fetch(path, {
      method,
      headers: {
        ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(auth && token ? { Authorization: `Bearer ${token}` } : {}),
        ...headers,
      },
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    const err = new Error('Cannot reach the server. Is the API running?');
    err.network = true;
    throw err;
  }
  let data = null;
  try {
    data = await res.json();
  } catch {
    /* empty or non-JSON body */
  }
  if (res.status === 401 && auth && token) {
    // The token expired or was rejected: drop the session and send the user back to sign-in.
    onUnauthorized();
    const err = new Error(SESSION_EXPIRED);
    err.status = 401;
    throw err;
  }
  if (!res.ok) {
    const err = new Error(data?.error || `Request failed (${res.status})`);
    err.status = res.status;
    throw err;
  }
  return data;
}

export const api = {
  register: (name, email, password) =>
    request('/api/users', { method: 'POST', body: { name, email, password }, auth: false }),
  login: (email, password) =>
    request('/api/auth/login', { method: 'POST', body: { email, password }, auth: false }),
  wallet: (id) => request(`/api/users/${id}/wallet`),
  deposit: (id, amount) => request(`/api/users/${id}/deposit`, { method: 'POST', body: { amount } }),
  transfer: (fromUserId, toUserId, amount, idempotencyKey) =>
    request('/api/transfers', {
      method: 'POST',
      body: { fromUserId, toUserId, amount },
      headers: { 'Idempotency-Key': idempotencyKey },
    }),
  history: (id, page = 0, size = 10) => request(`/api/users/${id}/transactions?page=${page}&size=${size}`),
};
