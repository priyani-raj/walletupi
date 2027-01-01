# Wallet API

A mini payments wallet REST API: register users, add funds, transfer money, view history.

**Stack:** Java 17, Spring Boot 3, Spring Data JPA, MySQL (H2 for local/tests), JUnit 5, React 18 + Vite (frontend)

![Wallet UI](docs/screenshot.png)

## Key design points
- **Atomic transfers:** debit, credit, and ledger entry happen in one `@Transactional` unit.
- **Idempotency:** transfers require an `Idempotency-Key` header; retries return the original result and never charge twice (unique constraint in the database).
- **Concurrency safety:** wallet rows are locked with `SELECT ... FOR UPDATE`, in ascending user-id order to avoid deadlocks.
- **Replay protection:** reusing an `Idempotency-Key` with a *different* from/to/amount is rejected (422) instead of silently returning the old result.
- **JWT authentication:** passwords are stored as BCrypt hashes; login returns a signed (HS256), expiring JWT; every `/api` call except register and login needs `Authorization: Bearer <token>`. The API is stateless (no sessions or cookies).
- **Authorization:** the user id comes from the token, never the client. You can only read your own wallet and history, deposit to it, or send money out of it (403 otherwise).
- **Brute-force protection:** 5 failed logins per email or 20 per IP in 15 minutes locks login with `429` and a `Retry-After` header. A correct password clears the account's counter.
- **Per-sender idempotency keys:** the uniqueness constraint is `(from_user_id, idempotency_key)`, so different users can never collide on a key.
- **Money limits:** per-deposit and per-transfer maximums plus a rolling 24-hour transfer cap, enforced while the sender's wallet row is locked so concurrent transfers cannot slip past it.
- **Audit log:** registrations, logins (success, failure, blocked), deposits, transfers and rejected transfers are stored in `audit_events` and logged, never including passwords or tokens.
- **Security headers:** strict Content-Security-Policy (same-origin only, no inline scripts), `X-Content-Type-Options`, `Referrer-Policy`, `Permissions-Policy`, frame blocking, and HSTS over HTTPS.
- **Schema migrations:** Flyway versioned SQL (`db/migration/h2`, `db/migration/mysql`) instead of Hibernate auto-DDL.
- **Supply chain:** Dependabot (Maven, npm, Actions), CodeQL scanning and `npm audit` in CI.
- **Validation and error codes:** 400 invalid input, 401 missing/invalid/expired token or bad login, 403 someone else's wallet, 404 unknown user, 409 duplicate, 422 insufficient balance.
- **Pagination:** transaction history is paged (`page`, `size` up to 100), newest first.
- **Tested:** service tests (atomicity, idempotency, 20-thread concurrency) and MockMvc API tests (auth, ownership, status codes, validation, paging), run in CI.

## Run
```
mvn spring-boot:run                                   # in-memory H2, zero setup
mvn spring-boot:run -Dspring-boot.run.profiles=mysql  # MySQL (create database `wallet` first)
mvn test
docker compose up --build                              # API + MySQL in containers
```

## Frontend
A React single-page app in `frontend/`: create an account or sign in, add funds, send money, and browse paged history. The balance refreshes itself when it changes elsewhere, and an expired session returns you to the sign-in screen.
It sends a fresh `Idempotency-Key` per payment, reuses it when you retry an unchanged form, and has a **Replay last transfer** button that proves a repeat request never charges twice.

```
mvn spring-boot:run          # the built UI is already in src/main/resources/static -> http://localhost:8080
```
Developing the UI (hot reload, proxies `/api` to :8080):
```
cd frontend && npm install && npm run dev      # http://localhost:5173
npm run build                                  # rebuilds into src/main/resources/static
```
**Database changes.** The schema is created by Flyway migrations. To change it, add a new file such as `V3__something.sql` in **both** `db/migration/h2` and `db/migration/mysql`; never edit an applied migration. A MySQL database created by an older version of this project (before Flyway) should be dropped and recreated.

The token is kept in `localStorage` so a reload keeps you signed in. That is simple, but any script on the page could read it, so the app loads no third-party scripts; for a production app, prefer a short-lived token in memory plus an HttpOnly refresh cookie.

## Configuration
| Setting | Default | Notes |
|---|---|---|
| `JWT_SECRET` | random per start | **Set this in any real deployment.** At least 32 characters; the app refuses to start with a shorter one. |
| `app.jwt.expiry-minutes` | 60 | Token lifetime. |
| `app.security.login.*` | 5 per email, 20 per IP, 15 min | Login lockout thresholds and window. |
| `app.limits.max-deposit` | 100000.00 | Largest single deposit. |
| `app.limits.max-transfer` | 10000.00 | Largest single transfer. |
| `app.limits.daily-transfer-limit` | 50000.00 | Most a user can send in any rolling 24 hours. |
| profile `prod` | off | Removes the built-in JWT secret (startup fails unless `JWT_SECRET` is set) and trusts `X-Forwarded-For`. Use `mysql,prod`. Only enable behind a proxy you control. |
| `DB_URL`, `DB_USER`, `DB_PASS` | localhost MySQL | `mysql` profile only. |

## Endpoints
| Method | Path | Auth | Notes |
|---|---|---|---|
| POST | /api/users | public | `{"name","email","password"}` (password 8 to 72 characters) |
| POST | /api/auth/login | public | `{"email","password"}` returns `{token, tokenType, expiresIn, user}` |
| GET | /api/users/{id}/wallet | own id only | balance |
| POST | /api/users/{id}/deposit | own id only | `{"amount"}` |
| POST | /api/transfers | `fromUserId` must be you | header `Idempotency-Key`, body `{"fromUserId","toUserId","amount"}` |
| GET | /api/users/{id}/transactions?page=0&size=20 | own id only | paged history, newest first: `{items, page, size, totalElements, totalPages}` |

## Try it
```
curl -X POST localhost:8080/api/users -H "Content-Type: application/json" -d '{"name":"A","email":"a@x.com","password":"password123"}'
curl -X POST localhost:8080/api/users -H "Content-Type: application/json" -d '{"name":"B","email":"b@x.com","password":"password123"}'

# log in and keep the token
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H "Content-Type: application/json" \
        -d '{"email":"a@x.com","password":"password123"}' | sed 's/.*"token":"\([^"]*\)".*/\1/')

curl -X POST localhost:8080/api/users/1/deposit -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/json" -d '{"amount":100.00}'
curl -X POST localhost:8080/api/transfers -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/json" -H "Idempotency-Key: abc-123" \
     -d '{"fromUserId":1,"toUserId":2,"amount":25.00}'
curl localhost:8080/api/users/1/wallet                                   # 401, no token
curl localhost:8080/api/users/2/wallet -H "Authorization: Bearer $TOKEN"  # 403, not your wallet
```
(On Windows, use the Postman collection below.)

## Postman
Import `postman/wallet-api.postman_collection.json` and run the collection: it registers and logs in two users, then deposits, transfers, and asserts the balances plus the 401 and 403 cases.

## Known limits and next steps
- The login limiter is in memory, so it is per server instance (use Redis or the database to share it across instances).
- Tokens are valid until they expire (no refresh tokens or revocation yet), and live in `localStorage`; the stronger design is a short-lived token plus an HttpOnly refresh cookie.
- Not built yet: password change and reset, email verification, two-factor authentication, transaction notes, history filters and CSV export, multiple currencies.
- "Add funds" is a demo shortcut; a real wallet would fund through a payment provider.
