import { useEffect, useState } from 'react';
import { api } from '../api';
import { formatMoney, newKey, parseAmount } from '../format';

export default function SendMoney({ user, onDone, setNotice }) {
  const [to, setTo] = useState('');
  const [amount, setAmount] = useState('');
  const [busy, setBusy] = useState(false);
  const [key, setKey] = useState(newKey);
  const [last, setLast] = useState(null); // the last successful transfer, for the replay demo

  // A key identifies ONE intended payment. If the form changes, it is a different payment, so mint a new key.
  // If a request fails (e.g. timeout) and the user presses Send again unchanged, the same key makes the retry safe.
  useEffect(() => setKey(newKey()), [to, amount]);

  const submit = async (e) => {
    e.preventDefault();
    const toId = Number(to);
    const value = parseAmount(amount);
    if (!Number.isInteger(toId) || toId < 1) return setNotice({ kind: 'error', text: 'Enter the recipient’s user ID.' });
    if (toId === user.id) return setNotice({ kind: 'error', text: 'You cannot send money to yourself.' });
    if (value === null) return setNotice({ kind: 'error', text: 'Enter an amount of at least 0.01 with up to 2 decimals.' });

    setBusy(true);
    try {
      const tx = await api.transfer(user.id, toId, value, key);
      setLast({ key, toId, value, txId: tx.id });
      setTo('');
      setAmount('');
      setNotice({ kind: 'success', text: `Sent ${formatMoney(value)} to user #${toId}.` });
      onDone();
    } catch (err) {
      setNotice({ kind: 'error', text: err.message });
      if (err.status === 422) onDone(); // e.g. insufficient balance: the number on screen may be stale, so refresh it
    } finally {
      setBusy(false);
    }
  };

  const replay = async () => {
    setBusy(true);
    try {
      const tx = await api.transfer(user.id, last.toId, last.value, last.key);
      setNotice({
        kind: 'info',
        text:
          tx.id === last.txId
            ? `Same Idempotency-Key, same result: the server returned transaction #${tx.id} again and did not charge you twice.`
            : `Unexpected: the server created a new transaction #${tx.id}.`,
      });
      onDone();
    } catch (err) {
      setNotice({ kind: 'error', text: err.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className="card" onSubmit={submit} aria-label="Send money">
      <h2>Send money</h2>
      <label>
        Recipient user ID
        <input inputMode="numeric" value={to} onChange={(e) => setTo(e.target.value)} disabled={busy} placeholder="e.g. 2" />
      </label>
      <label>
        Amount
        <input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} disabled={busy} placeholder="25.00" />
      </label>
      <button className="primary" disabled={busy}>{busy ? 'Sending…' : 'Send'}</button>
      <div className="key" title="Sent as the Idempotency-Key header so retries never charge twice">
        Idempotency-Key <code>{key.slice(0, 8)}…</code>
      </div>
      {last && (
        <button type="button" className="ghost" onClick={replay} disabled={busy}>
          Replay last transfer (same key)
        </button>
      )}
    </form>
  );
}
