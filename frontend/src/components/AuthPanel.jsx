import { useState } from 'react';
import { api } from '../api';
import { loadKnown } from '../storage';

export default function AuthPanel({ onSignedIn }) {
  const [mode, setMode] = useState('create');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [id, setId] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const known = loadKnown();

  const create = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const u = await api.register(name.trim(), email.trim());
      onSignedIn({ id: u.id, name: u.name, email: u.email });
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  };

  const open = async (e, forcedId) => {
    e?.preventDefault();
    const target = Number(forcedId ?? id);
    if (!Number.isInteger(target) || target < 1) return setError('Enter a valid user ID.');
    setBusy(true);
    setError('');
    try {
      await api.wallet(target); // 404 if the user does not exist
      const saved = known.find((u) => u.id === target);
      onSignedIn(saved ?? { id: target, name: 'Account', email: '' });
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="card auth">
      <h1>Your wallet, in one place</h1>
      <p className="muted">Add funds, send money to anyone with an ID, and see every transaction.</p>

      <div className="tabs" role="tablist">
        <button role="tab" aria-selected={mode === 'create'} onClick={() => { setMode('create'); setError(''); }}>
          Create account
        </button>
        <button role="tab" aria-selected={mode === 'open'} onClick={() => { setMode('open'); setError(''); }}>
          Open existing
        </button>
      </div>

      {mode === 'create' ? (
        <form onSubmit={create}>
          <label>
            Name
            <input value={name} onChange={(e) => setName(e.target.value)} required autoComplete="name" />
          </label>
          <label>
            Email
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" />
          </label>
          <button className="primary" disabled={busy}>{busy ? 'Creating…' : 'Create account'}</button>
        </form>
      ) : (
        <form onSubmit={open}>
          <label>
            User ID
            <input inputMode="numeric" value={id} onChange={(e) => setId(e.target.value)} placeholder="e.g. 1" required />
          </label>
          <button className="primary" disabled={busy}>{busy ? 'Opening…' : 'Open wallet'}</button>
          {known.length > 0 && (
            <div className="recent">
              <span className="muted">Recent on this device</span>
              {known.map((u) => (
                <button type="button" key={u.id} className="chip" onClick={() => open(null, u.id)}>
                  {u.name} <span className="muted">#{u.id}</span>
                </button>
              ))}
            </div>
          )}
        </form>
      )}
      {error && <p className="field-error" role="alert">{error}</p>}
    </section>
  );
}
