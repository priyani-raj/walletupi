import { useEffect, useState } from 'react';
import { api } from '../api';
import { formatMoney, formatTime } from '../format';

const PAGE_SIZE = 10;

function describe(tx, me) {
  if (tx.type === 'DEPOSIT') return { label: 'Deposit', detail: 'Added funds', sign: 1 };
  if (tx.fromUserId === me) return { label: 'Sent', detail: `To user #${tx.toUserId}`, sign: -1 };
  return { label: 'Received', detail: `From user #${tx.fromUserId}`, sign: 1 };
}

export default function History({ userId, version }) {
  const [page, setPage] = useState(0);
  const [data, setData] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => setPage(0), [version, userId]);

  useEffect(() => {
    let cancelled = false;
    setError('');
    api
      .history(userId, page, PAGE_SIZE)
      .then((d) => !cancelled && setData(d))
      .catch((e) => !cancelled && setError(e.message));
    return () => {
      cancelled = true;
    };
  }, [userId, page, version]);

  return (
    <section className="card" aria-label="Transaction history">
      <h2>Transactions</h2>
      {error && <p className="field-error" role="alert">{error}</p>}
      {!data && !error && <p className="muted">Loading…</p>}
      {data && data.items.length === 0 && <p className="muted empty">No transactions yet. Add funds to get started.</p>}
      {data && data.items.length > 0 && (
        <>
          <ul className="tx">
            {data.items.map((tx) => {
              const d = describe(tx, userId);
              return (
                <li key={tx.id}>
                  <span className={`badge ${d.label.toLowerCase()}`}>{d.label}</span>
                  <span className="what">
                    {d.detail}
                    <span className="muted"> · {formatTime(tx.createdAt)}</span>
                  </span>
                  <span className={`amt ${d.sign > 0 ? 'in' : 'out'}`}>
                    {d.sign > 0 ? '+' : '−'}
                    {formatMoney(tx.amount)}
                  </span>
                </li>
              );
            })}
          </ul>
          <div className="pager">
            <button className="ghost" onClick={() => setPage((p) => p - 1)} disabled={page === 0}>
              Previous
            </button>
            <span className="muted">
              Page {data.page + 1} of {Math.max(data.totalPages, 1)} · {data.totalElements} total
            </span>
            <button className="ghost" onClick={() => setPage((p) => p + 1)} disabled={page + 1 >= data.totalPages}>
              Next
            </button>
          </div>
        </>
      )}
    </section>
  );
}
