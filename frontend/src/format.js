const money = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' });
export const formatMoney = (n) => money.format(n);

// Accepts "25", "25.5", "25.50"; rejects zero, negatives and >2 decimals (the API rejects them too).
export function parseAmount(text) {
  const t = String(text).trim();
  if (!/^\d{1,13}(\.\d{1,2})?$/.test(t)) return null;
  const n = Number(t);
  return n >= 0.01 ? n : null;
}

export const formatTime = (iso) =>
  new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });

export const newKey = () =>
  globalThis.crypto?.randomUUID?.() ?? `${Date.now()}-${Math.random().toString(16).slice(2)}`;
