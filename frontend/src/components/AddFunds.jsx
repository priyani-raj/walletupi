import { useState } from 'react';
import { api } from '../api';
import { formatMoney, parseAmount } from '../format';

export default function AddFunds({ user, onDone, setNotice }) {
  const [amount, setAmount] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    const value = parseAmount(amount);
    if (value === null) return setNotice({ kind: 'error', text: 'Enter an amount of at least 0.01 with up to 2 decimals.' });
    setBusy(true);
    try {
      await api.deposit(user.id, value);
      setAmount('');
      setNotice({ kind: 'success', text: `Added ${formatMoney(value)} to your wallet.` });
      onDone();
    } catch (err) {
      setNotice({ kind: 'error', text: err.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className="card" onSubmit={submit} aria-label="Add funds">
      <h2>Add funds</h2>
      <label>
        Amount
        <input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} disabled={busy} placeholder="100.00" />
      </label>
      <button className="primary" disabled={busy}>{busy ? 'Adding…' : 'Add funds'}</button>
    </form>
  );
}
