// Thin client for the Wallet API. Every error carries the server's {"error": "..."} message.
async function request(path, { method = 'GET', body, headers = {} } = {}) {
  let res;
  try {
    res = await fetch(path, {
      method,
      headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...headers },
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
  if (!res.ok) {
    const err = new Error(data?.error || `Request failed (${res.status})`);
    err.status = res.status;
    throw err;
  }
  return data;
}

export const api = {
  register: (name, email) => request('/api/users', { method: 'POST', body: { name, email } }),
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
