import { useState } from 'react';
import { api } from '../api';

export default function AuthPanel({ onSignedIn }) {
  const [mode, setMode] = useState('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const switchMode = (m) => {
    setMode(m);
    setError('');
    setPassword('');
  };

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      if (mode === 'register') await api.register(name.trim(), email.trim(), password);
      const session = await api.login(email.trim(), password); // registering signs you straight in
      onSignedIn({ token: session.token, user: session.user });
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
        <button role="tab" aria-selected={mode === 'login'} onClick={() => switchMode('login')}>
          Sign in
        </button>
        <button role="tab" aria-selected={mode === 'register'} onClick={() => switchMode('register')}>
          Create account
        </button>
      </div>

      <form onSubmit={submit} aria-label={mode === 'login' ? 'Sign in' : 'Create account'}>
        {mode === 'register' && (
          <label>
            Name
            <input value={name} onChange={(e) => setName(e.target.value)} required autoComplete="name" />
          </label>
        )}
        <label>
          Email
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" />
        </label>
        <label>
          Password
          <input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
            minLength={mode === 'register' ? 8 : undefined}
            autoComplete={mode === 'register' ? 'new-password' : 'current-password'}
          />
        </label>
        {mode === 'register' && <span className="hint">At least 8 characters.</span>}
        <button className="primary" disabled={busy}>
          {busy ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Create account'}
        </button>
      </form>
      {error && <p className="field-error" role="alert">{error}</p>}
    </section>
  );
}
