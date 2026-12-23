# Krikbuzz Live

India AI Open 2026 · Full Stack Developer · Build

**Phase 0** serves a connection check and a public health endpoint from one Spring Boot application. No match, authentication or AI features are available yet. [Architecture and restart behavior](ARCHITECTURE.md)

## Run the production build locally

Use Docker with BuildKit, a recent Docker Compose supporting `--wait`, OpenSSL and a POSIX shell. Run from the repository root. The first build needs network access.

```sh
test -f .env || (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env)
docker compose up --build -d --wait
curl -i http://127.0.0.1:8080/api/health
```

Open [the app](http://127.0.0.1:8080/). Expect **API connected** and HTTP 200 with exactly `{"status":"ok"}`. Follow logs with `docker compose logs -f app`. Stop with `docker compose down`. The named database volume persists, so keep the generated password. Avoid `down -v` on any data you need.

### Two-minute restart demo

1. Keep the page open. Use the Network tab to inspect the JSON response to **Check again**.
2. Run `docker compose stop app`. Press **Check again** on that open page. It should show **API unavailable**. The status reflects the last request.
3. Run `docker compose start --wait app`. Press **Retry**. Expect **API connected**.
4. Run `docker compose exec db psql -U krikbuzz -d krikbuzz -c 'SELECT version, success FROM public.flyway_schema_history;'`. V1 should appear once.

### Example environment

The command above generates a local password in an ignored `.env`. For manual setup, copy [`.env.example`](.env.example) to `.env` before first startup and fill in the blank password. Never reuse a sample credential or overwrite an existing volume's password.

Compose publishes PostgreSQL only on loopback. Change `DB_PORT` if needed. Inside Compose the app uses `db:5432`. To run the JAR independently, export `DB_PASSWORD` and optionally override `DB_URL` (JDBC, default `jdbc:postgresql://127.0.0.1:5433/krikbuzz`), `DB_USER` (default `krikbuzz`) and `PORT` (default `8080`). Use the hosting provider's runtime secret storage in production.

## Development and tests

To run the API separately, start from the root with the local `.env` above, Java 21 and `unzip`. Use a dedicated local database. The tests run migrations and open a random HTTP port.

```sh
docker compose stop app
docker compose up -d --wait db
set -a; . ./.env; set +a
cd server
./mvnw clean verify
./mvnw spring-boot:run
```

With the API on port 8080, use Node 22.12+ and npm in a second terminal from the root.

```sh
cd client
npm ci
npm run build
npm run dev -- --host 127.0.0.1 --strictPort
```

Open http://127.0.0.1:5173. In another terminal from `client/`, run `npx playwright install chromium` once, then `BASE_URL=http://127.0.0.1:5173 npm test`. With Chrome installed you can skip the browser download and set `CHROME_CHANNEL=chrome` for the test command.

To test the production container instead, start Compose as above and run `npm ci` and `npm test` in `client/` with the browser installed. The default target is port 8080.

### Verification record

Local checks by Codex on Dec 23, 2026, macOS arm64, Java 21, PostgreSQL 17.12, Node 22 and Chrome 159.

- `./mvnw clean verify` passed 6 tests. Exact body, content type, no-store, three absent routes, schema creation and migration on restart covered.
- `npm ci` and `npm run build` passed, including strict TypeScript. Playwright passed 5 checks each through the development proxy and production image. The browser used a 360 × 800 viewport.
- Fresh Docker volume, packaged UI, real container stop/start and retry passed. A separate browser width check found no horizontal overflow at 320, 390, 768 and 1440 px.
- [CI](.github/workflows/ci.yml) runs on pushes and pull requests. Workflow lint and [GitHub Actions run 1](https://github.com/ChiragSood1/krikbuzz-live/actions/runs/51391403776) passed for Phase 0.

## Competition contract and evidence

**Public app URL** pending deployment. No live checks have run. A dash means no implementation or test exists. The planned checks describe acceptance criteria.

| Requirement | Contract or target | Implementation | Local test / evidence | Live evidence | Remaining work |
| --- | --- | --- | --- | --- | --- |
| Foundation | `GET /api/health` | [HealthController](server/src/main/java/in/krikbuzz/health/HealthController.java) | [Java](server/src/test/java/in/krikbuzz/health/HealthContractTest.java) and [browser](client/tests/connection.spec.ts) passed | Pending | HTTP liveness only |
| M1 | `POST /api/auth/signup` and `/api/auth/login` | — | — | Pending | Bearer auth, fan/admin enforcement |
| M2 | `GET /api/matches`, `GET /api/matches/:id/balls?since=<seq>`, admin `POST /api/matches/:id/simulate` | — | — | Pending | Persistent score, exclusive ordered replay, looping `demo` every ≤3 s |
| M3 | `/ws?matchId=<id>&since=<seq>` | — | — | Pending | Native WS, replay before live, 50 clients within 1 s |
| M4 | `POST /api/matches/:id/predictions`, `GET /api/matches/:id/leaderboard` | — | — | Pending | Locking, uniqueness, scoring, live ranks |
| M5 | `POST /api/matches/:id/chat` | — | — | Pending | Live chat, 5 per 10 s, AI blocks with 422 |
| M6 | Per-ball commentary and `POST /api/matches/:id/ask` | — | — | Pending | Asynchronous commentary, grounded answers and refusals |
| M7 | Responsive and accessible UI | [Connection only](client/src/App.tsx) | Retry, keyboard, timeout, widths passed | Pending | Match UI, all product states and assistive technology checks |
| G1 | Redis fan-out across two instances | — | — | Pending | Optional scaling |
| G2 | Innings summary and three highlights | — | — | Pending | Optional AI summary |
| Bonus | Offline scorecard PWA | — | — | Pending | Selected bonus, offline reopen and recovery |
| Bonus | Wicket push notifications | — | — | Pending | Optional push |
| Bonus | Voice Ask | — | — | Pending | Optional voice input |

### Wire format to preserve

- Signup takes `{email,password,name}`, login takes `{email,password}`. Both return `{token,user}`. Protected HTTP requests use `Authorization: Bearer <token>`. Match reads stay public.
- Balls return `{"balls":[...]}` with ascending integer sequences strictly greater than `since`. WebSocket delivery messages have `"type":"ball"` and integer `seq`. Other event types never advance this cursor.
- Predictions take `{innings,over,bucket}` with strings `0-5`, `6-10` or `11+`. Chat takes `{text}`. Ask takes `{question}` and returns `{"answer":"..."}`.

## AI usage log

| Task | Tool and decision | Agent verification | Limit |
| --- | --- | --- | --- |
| API foundation | Codex generated Spring MVC, Flyway and Compose setup. Used real HTTP and PostgreSQL tests over mocked controllers. | Java 21, clean PostgreSQL 17.12, Maven verify passed 5 tests. | Local only. Health reports HTTP reachability. No entrant-run checks recorded. |
| Restart bug | Codex reproduced a failed second boot and pinned Flyway history to `public`. | 6 Java tests passed, including a second migration pass. Relaunching the JAR returned 200. One V1 entry remained. | Local Compose volume. |
| Connectivity screen | Codex generated the React client and Playwright checks. Used a manual retry and bounded fetch. | Strict typecheck, Vite build and 5 checks passed in Chrome against Vite and Spring. | Failure, HTML and timeout responses injected in browser tests. Success and retry use the actual API. |
| Production and CI | Codex wrote the multi-stage build, CI workflow and docs. Added unzip to keep Maven ZIP checksum validation after a build failure. | Docker build, clean start, Playwright, restart and actionlint passed locally. | No remote CI, deployment, physical device or entrant-run test claimed. |
| Environment template | Codex added an example with a blank required password and narrowed the Git exception to the root template. | Gitleaks history scan, ignore rules and Compose validation with and without a generated password. | Scans cannot rule out every sensitive value. |
