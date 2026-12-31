# Deploying Wallet API (Railway + MySQL)

The app is one Docker image (`Dockerfile`) that serves both the API and the React UI.

1. Push the repo to GitHub.
2. On railway.app: **New Project → Deploy from GitHub repo** → pick `wallet-api`. Railway builds the `Dockerfile`.
3. In the same project: **New → Database → MySQL**.
4. On the web service → **Variables**:

| Variable | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `mysql,prod` |
| `JWT_SECRET` | output of `openssl rand -base64 48` (never commit it) |
| `DB_URL` | `jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}` |
| `DB_USER` | `${{MySQL.MYSQLUSER}}` |
| `DB_PASS` | `${{MySQL.MYSQLPASSWORD}}` |

5. **Settings → Networking → Generate Domain**. Open the URL, register, send money.
6. Put that URL in the README and on your resume.

`prod` refuses to start without `JWT_SECRET`, and Flyway creates the tables on first boot.
Free tiers sleep or have limited credit, so open the URL before sending it to a recruiter.

## Load test
Install k6, then against your local or deployed URL:

    k6 run -e BASE=https://your-app.up.railway.app loadtest/transfers.js

It fires 50 transfers/second for 30s from one account with 1000.00. At the end it asserts
the two balances still sum to 1000.00 and nothing went negative.
Note down `http_req_duration p(95)` and `transfers_accepted` for your resume.
