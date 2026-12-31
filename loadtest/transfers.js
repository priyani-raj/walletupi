// k6 load test: concurrent transfers between two accounts.
// Run:  k6 run -e BASE=http://localhost:8080 loadtest/transfers.js
// Checks that the API stays fast under load AND that money is conserved
// (no overdrafts, total balance unchanged) once the run ends.
import http from 'k6/http';
import { check, fail } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://localhost:8080';
const accepted = new Counter('transfers_accepted');
const rejected = new Counter('transfers_rejected_insufficient');

export const options = {
  scenarios: {
    transfers: { executor: 'constant-arrival-rate', rate: 50, timeUnit: '1s',
                 duration: '30s', preAllocatedVUs: 50, maxVUs: 200 },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{name:transfer}': ['p(95)<500'],
  },
};

const json = { headers: { 'Content-Type': 'application/json' } };

function signup(name) {
  const email = `${name}-${Date.now()}-${Math.floor(Math.random() * 1e6)}@load.test`;
  const pw = 'LoadTest#12345';
  const u = http.post(`${BASE}/api/users`, JSON.stringify({ name, email, password: pw }), json);
  if (u.status !== 201 && u.status !== 200) fail(`register failed: ${u.status} ${u.body}`);
  const l = http.post(`${BASE}/api/auth/login`, JSON.stringify({ email, password: pw }), json);
  if (l.status !== 200) fail(`login failed: ${l.status} ${l.body}`);
  const body = l.json();
  return { id: body.user.id, token: body.token };
}

function auth(t, extra = {}) {
  return { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${t}`, ...extra } };
}

export function setup() {
  const a = signup('alice');
  const b = signup('bob');
  const d = http.post(`${BASE}/api/users/${a.id}/deposit`, JSON.stringify({ amount: 1000 }), auth(a.token));
  if (d.status !== 201) fail(`deposit failed: ${d.status} ${d.body}`);
  return { a, b };
}

export default function (data) {
  const key = `k6-${__VU}-${__ITER}-${Date.now()}`;
  const r = http.post(
    `${BASE}/api/transfers`,
    JSON.stringify({ fromUserId: data.a.id, toUserId: data.b.id, amount: 1 }),
    { ...auth(data.a.token, { 'Idempotency-Key': key }), tags: { name: 'transfer' } },
  );
  if (r.status === 201) accepted.add(1);
  else if (r.status === 422) rejected.add(1);
  check(r, { 'status is 2xx or 422': (x) => x.status === 201 || x.status === 422 });
}

export function teardown(data) {
  const a = http.get(`${BASE}/api/users/${data.a.id}/wallet`, auth(data.a.token)).json();
  const b = http.get(`${BASE}/api/users/${data.b.id}/wallet`, auth(data.b.token)).json();
  const total = Number(a.balance) + Number(b.balance);
  console.log(`alice=${a.balance} bob=${b.balance} total=${total}`);
  if (total !== 1000 || Number(a.balance) < 0) fail(`MONEY NOT CONSERVED: total=${total}`);
  console.log('OK: total is 1000.00 and no overdraft');
}
