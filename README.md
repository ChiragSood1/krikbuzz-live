# Krikbuzz Live

India AI Open 2026 · Full Stack Developer · Build

[Vercel deployment decision and local rehearsal](VERCEL.md) · Public launch pending quota and hosted checks.

Krikbuzz opens directly into a [live-paced RCB–MI replay](http://127.0.0.1:8080/). Watch as a guest, inspect player figures and explore the latest deliveries. The scoreboard recovers from disconnects over native WebSockets. Predict the next over and follow the game leaderboard. Read fan chat or sign in to post with moderation enabled. [Configure AI](#chat-and-model-setup) for commentary and Ask the Match. [Architecture and restart behavior](ARCHITECTURE.md)

## Release status · 27 December 2026

**Local release candidate.** No public service is running. See the [release runbook](RELEASE.md) for hosted model sizing, HTTPS, credentials and cost. Without a model the feed, predictions, reactions and statistics work. Moderation fails closed, questions are unavailable and AI work remains queued.

Team crests are from the [IPL team directory](https://www.iplt20.com/teams) ([RCB](https://www.iplt20.com/api/team-assets?pathname=static%2Fteams%2F2138%2Ficon-dark.svg), [MI](https://www.iplt20.com/api/team-assets?pathname=static%2Fteams%2F1854%2Ficon-dark.svg)). This independent demo has no affiliation with the IPL or either team. Logo reuse rights have not been verified for public release.

![Live match and play-by-play from the local simulator](docs/live.png)

[Phone screenshot](docs/mobile.png) · [Personal recap](docs/recap.png) · [Concept D navigation and design](docs/concept-d.md)

### Product and stack

Java 21, Spring Boot, Spring Security, PostgreSQL and Flyway serve one React and TypeScript application. A native WebSocket carries committed deliveries. IndexedDB and a versioned service worker keep the scorecard available offline. [Architecture, data model and scaling](ARCHITECTURE.md)

- Tap a ball, filter wickets or boundaries, explore milestones and inspect each over. Use Live to return to the scoreboard. On phones, Box opens the scorecard and Ranks opens the leaderboard. Switch views without reloading. Open Live chat on any view, minimize it to track unread messages or close it to a small icon.
- Predict an over to join the leaderboard. Beat the Crowd needs at least five picks, a unique incorrect favourite and your exact pick. Crowd wins add no points. A tie has no winner.
- Tap the signed-in name for seven achievement badges. Recognition occurs on profile sync. Match King needs five fans with settled entries. Support locks on the first choice each game. Fan Battle compares exact picks divided by all settled picks of each supporting group.
- React once per delivery, up to 30 times per minute. Totals are shared and motion can be disabled. Commentary uses shared model-selected phrasing when enabled. Four optional labelled styles reformat facts locally and consume no extra inference.
- Try voice input, edit the transcript and inspect the answer evidence. Three selections per completed innings require a working provider and budget. Push requires separate [VAPID configuration](RELEASE.md).

### Concept D verification · 27 December 2026

Docker Compose with PostgreSQL, 82 Maven tests and 31 Playwright tests in Chrome passed locally. The browser suite checks both navigation controls, a single connection, responsive geometry at 11 widths, offline reopening, authentication, predictions and game rollover. AI interaction fixtures exercise the browser without sending data to a hosted model.

[Local WebSocket measurements](docs/concept-d-ws.json) cover one 50-client score run followed by two concurrent groups of 50, one plain and one with score frames. All 7,500 expected deliveries arrived once and in order. These local results do not measure deployment latency.

### Previous release verification by Codex

On a disposable database, Maven clean verify passed 80 tests. A clean local clone of dfbb07c ran 13 migrations, Docker Compose, npm ci, the production client build and 27 Chrome tests. A cold offline tab resumed 5 → 11. After correcting duplicate React keys on game rollover, the packaged suite passed all 28 checks, including a second offline resume from 2004 → 2010. A separate disconnect crossed games 18 and 19 and split 1077–1083 into two recaps. Chrome viewport checks covered 320, 390, 430, 768, 1024, 1440 and 1920px. No real phone, public URL or distributed failover tested.

| Local 50 × 50 | p50 ms | p95 | p99 | Max | Clock uncertainty | Max generation gap |
|---|---:|---:|---:|---:|---:|---:|
| [Mixed activity 1020–1069](docs/mixed.json) | 15.76 | 28.50 | 305.07 | 310.82 | ±7.17 | 2574 ms |
| [Repeat 1081–1130](docs/repeat.json) | 14.00 | 19.72 | 20.78 | 21.17 | ±3.94 | 2521 ms |

The [plain native WebSocket contract](docs/plain.json) on the fresh local Docker instance delivered 2,500/2,500 over 131–180. p50/95/99/max were 15.96/30.77/34.88/35.30 ms with uncertainty ±4.20 ms and maximum generation gap 2524 ms. No extra frame types, missing deliveries, duplicates, ordering failures or disconnects.

Both native Mac runs used the score protocol with Apple inference, chat, questions, predictions, team selections and reactions. All 5,000 expected receipts arrived with zero gaps, duplicates, inversions, disconnects or receipts at or over one second. First run overlapped local builds and browser work. The repeat isolated those tasks. The first tail spike did not reproduce. Cause unproven. Server timestamps to Node receipt include commit and transport, excluding browser paint. Test accounts in screenshots were created by local automation.

Reproduce on an isolated native instance on port 18080 with the local Apple adapter. Start these commands together from the repository root in three terminals. They create real disposable fans and traffic. Never run companion scripts on a public instance.

```sh
LOCAL_INFERENCE=1 node scripts/ai-load.mjs
node scripts/predict-load.mjs
BASE_URL=http://127.0.0.1:18080 SCORE_PROTOCOL=1 node scripts/verify-feed.mjs
```

## Group 2 · Earlier local verification

Implemented locally, live verification pending. Production builds include a manifest, icons and a generated service worker. Serve at the root on HTTPS or loopback. Browser installation is available from the browser menu where supported. A first visit requires connectivity. Wait for **Offline scorecard ready**. After a release, close old tabs to let the waiting worker activate. Storage eviction or private browser settings may remove the saved state. Voice uses browser speech recognition after a tap and may transmit audio to the browser vendor. Review the transcript, then press Ask. Typing works independently.

### One-minute judge demo

Open the match and note the saved sequence. Switch to airplane mode, close the tab, reopen the same URL and expand Full scorecard. Compare the timestamp and score. After 20 seconds restore connectivity. Wait for Live, inspect the missed range and expand a key moment. Return to live and compare with a connected viewer. Explore the over chart and wicket timeline. With a configured model, inspect the three highlights from a completed innings.

### Checks run by Codex

- 72 Java tests and 22 packaged Chrome tests passed locally with PostgreSQL. On http://127.0.0.1:18081 a cold offline navigation resumed from 1375 through 1381. Also checked rejected storage and old shell cache cleanup. Separate native Chrome permission denial preserved typing. Transcript success used simulated recognition.
- The local Apple model selected three facts each for both innings of game 14 and the opener of game 15. Public `GET /api/matches/demo/summaries` returns the latest two completed innings with status and evidence. The normal Docker app requires hosted configuration for inference.
- A separate local run used 50 score-protocol sockets, concurrent predictions, chat and Ask. Sequences 796–845 delivered 2,500/2,500, no duplicates, missing balls, ordering failures or disconnects. p50/95/99/max were 15.70/26.36/125.36/126.52 ms with clock uncertainty ±6.89 ms. This run overlapped other local builds. No public latency claim.
- Repeated sequences 859–908 with the same workloads. All 2,500 arrived with no ordering, duplicate or disconnect failures. p50/95/99/max were 14.88/25.34/37.57/39.21 ms, uncertainty ±4.53 ms.

## Run the production build locally

Use Docker with BuildKit, a recent Docker Compose supporting `--wait`, OpenSSL and a POSIX shell. Run from the repository root. The first build needs network access.

```sh
test -f .env || (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env)
grep -q '^JWT_SECRET=' .env || printf 'JWT_SECRET=%s\n' "$(openssl rand -base64 32)" >> .env
docker compose up --build -d --wait
curl -i http://127.0.0.1:8080/api/health
```

Open [the app](http://127.0.0.1:8080/). Expect **Live** after synchronization, **API connected** in the footer and HTTP 200 with exactly `{"status":"ok"}`. Follow logs with `docker compose logs -f app`. Stop with `docker compose down`. The named database volume persists, so keep the generated password. Avoid `down -v` on any data you need.

### Two-minute live demo

1. Open two tabs on `/`. Match the score, tap a recent ball, then open **Full scorecard**. In the second innings, switch to the previous innings. Use **Back to live** for current figures.
2. In Chrome DevTools, open Network → WS and inspect the JSON messages. Each ball has an integer sequence. The UI also requests score frames for authoritative batting and bowling figures.
3. Take one tab offline with DevTools for ten seconds. Watch the other tab advance. Restore the connection. Look for the reconnect request with the saved `since`. Missed frames must arrive in order before the next fresh ball. Catching up can be very brief on loopback.
4. Compare the updated tabs and [the server snapshot](http://127.0.0.1:8080/api/matches/demo) at the same sequence. Refresh. The page reads a fresh score and resumes automatically. Network changes on an already-open page are supported. After offline readiness, close and reopen the scorecard offline.

### Cricket API demo

The demo replays [RCB vs Mumbai Indians, Wankhede, 7 April 2025](https://www.iplt20.com/news/article/tata-ipl-2025-match-21-mi-vs-rcb-match-report). The source is [Cricsheet IPL JSON](https://cricsheet.org/downloads/), match 1473458, converted to roster slots and scoring events in `1473458.csv`. All 253 attempts play at approximately 2.5 seconds each. This is a historical replay with live fan interactions. The result is knowable, so predictions are for fun. Old local databases finish the current short match before switching. A new game starts on the next tick after a result. Open [the match list](http://127.0.0.1:8080/api/matches) and expand the active innings for batting, bowling and partnerships.

Capture the snapshot sequence, wait eight seconds and print only newer deliveries with Python 3.

```sh
base=http://127.0.0.1:8080/api/matches/demo
since=$(curl -fsS "$base" | python3 -c 'import json,sys; m=json.load(sys.stdin); print(m["game"]["gameId"],m["innings"],m["score"],file=sys.stderr); print(m["seq"])')
echo "Starting at sequence $since"
sleep 8
curl -fsS "$base/balls?since=$since" | python3 -c '
import sys,json
for b in json.load(sys.stdin)["balls"]:
    print(b["seq"], b["outcome"], b["score"]["overs"], b["score"]["runs"])'
```

The first number should be one greater than the saved sequence. Wides and no-balls can repeat the overs display. Run `docker compose restart app` then `docker compose up -d --wait app`. Repeat the final curl command with the original `since`. The earlier rows should be unchanged and newly committed deliveries should follow them. Preserve the database volume.

### Two-minute account demo

1. Open the home page as a guest. Select **Sign in**, then press Escape to return to the same button.
2. Choose **Create account** with a test email, display name and unique password. Verify the signed-in name and fan role.
3. Sign out. Try the same signup with a different email casing. The app should offer sign-in. Switch to sign-in, enter an incorrect password and then the correct one.
4. Reload to restore the fan session until its one-hour expiry. Sign out to clear this browser. The account persists in PostgreSQL.

### Restart demo

1. Keep the page open. Use the Network tab to inspect the JSON response to **Check again**.
2. Run `docker compose stop app`. Press **Check again** on that open page. It should show **API unavailable**. The status reflects the last request.
3. Run `docker compose start --wait app`. Press **Retry**. Expect **API connected**.
4. Run `docker compose exec db psql -U krikbuzz -d krikbuzz -c 'SELECT version, success FROM public.flyway_schema_history;'`. V1 through V13 should each appear once.

### Example environment

The command above generates a local password and JWT signing key in an ignored `.env`. For manual setup, copy [`.env.example`](.env.example) to `.env` before first startup and fill in both required blanks. Generate the signing key with `openssl rand -base64 32`. Never reuse a sample credential or overwrite an existing volume's password.

Compose publishes PostgreSQL only on loopback. Change `DB_PORT` if needed. Inside Compose the app uses `db:5432`. To run the JAR independently, export `DB_PASSWORD` and `JWT_SECRET` and optionally override `DB_URL` (JDBC, default `jdbc:postgresql://127.0.0.1:5433/krikbuzz`), `DB_USER` (default `krikbuzz`) and `PORT` (default `8080`). Use the hosting provider's runtime secret storage in production.

## Accounts and test access

Create your own fan account with a display name (1–60 characters), email address and password (8–128 characters). Sign up with `POST /api/auth/signup` (201) and log in with `POST /api/auth/login` (200). Both return a bearer token and the public user fields `id`, `email`, `name`, `role`. Tokens expire after one hour. Invalid input returns 400, a duplicate signup 409 and incorrect credentials 401.

To enable the optional demo admin, set both `DEMO_ADMIN_EMAIL` and `DEMO_ADMIN_PASSWORD` in the private environment and recreate the app with `docker compose up -d --wait app`. Use a dedicated address and a random 16–128 character password. Never use a fan account. Leave both blank to disable admin login. Log in as the configured admin and send the returned bearer token to `POST /api/matches/demo/simulate` with no body. Each successful request adds one delivery immediately and returns it with HTTP 200. Retrying can add another ball. Guests receive 401 and fans receive 403.

### Account limits

The web app requests a path-scoped, HttpOnly, SameSite Strict cookie to restore fan access. The production override requires Secure. Admin access is memory-only. No silent renewal or per-token revocation. Sign-out clears the browser cookie, while copied tokens expire independently. Signup and login share a fixed minute window of 10 attempts per normalized account and 60 per source address. Ask allows 20 per minute per match and address. Limits are process-local. Verify trusted proxy addresses and monitor shared networks before launch.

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

To test the production container instead, start Compose as above and run `npm ci` and `npm test` in `client/` with the browser installed. The default target is port 8080. Use a disposable local target for browser tests. They create random fan accounts and leave them in that database.

### Verify live delivery

With Node 22 and the packaged app running, run `node scripts/verify-feed.mjs` from the repo root. Set `BASE_URL` for another authorized origin. Allow about 130 seconds with no restarts or manual simulation. The probe opens 50 native sockets, starts after every handshake, checks the next 50 live sequences against REST and waits for a subsequent ball to expose late duplicates. It reports nearest-rank latency percentiles from server creation time to receipt in Node. The optional score protocol brackets server time before and after the run. Uncertainty estimates assume stable clocks between probes. This excludes browser rendering.

### Verification record

[GitHub Actions](https://github.com/ChiragSood1/krikbuzz-live/actions/runs/51603550557) passed for Phase 3 at `8fd4185`.

### Group 1 local checks on Dec 25, 2026

- Codex ran 71 Java tests against PostgreSQL, then repeated the four question tests after a wording fix. The production Docker build and 17 Chrome Playwright checks passed. Without a provider key, protected chat and public Ask returned 503 and queued commentary remained unlabeled. The automated tests use deterministic doubles for model success and failure.
- A separate native Java 21 process with Apple Foundation Models, built UI and disposable Docker PostgreSQL ran chat, 15 supported question examples, four refusal cases and automatic commentary. Real model performance may vary. The package with Groq and the public deployment have no live inference evidence yet.
- To reproduce the combined probe, use an isolated on-device app at 127.0.0.1:18080. Start `node scripts/predict-load.mjs`, `LOCAL_INFERENCE=1 node scripts/ai-load.mjs` and `BASE_URL=http://127.0.0.1:18080 SCORE_PROTOCOL=1 node scripts/verify-feed.mjs` together. The first two create test accounts and activity. Never run them on shared or public data.
- The first combined attempt expired during host clock jumps with only 22 of 50 balls generated. The uninterrupted rerun covered sequences 637–686. All 50 subscribers received all 50 balls, zero missing, duplicates, ordering faults or disconnects. Local generation-to-receipt p50 14.78 ms, p95 27.10 ms, p99 68.48 ms, max 82.11 ms, estimated clock uncertainty ±6.10 ms. Maximum generation gap 2.527 s. Across the sockets there were also 2,600 score, 1,250 leaderboard, 750 chat and 2,500 commentary frames. The companion scripts recorded 33 accepted predictions and 15 successful chat/question pairs.
- PostgreSQL restart at seq 696 retained chat ID 27, board version 307 and all 50 benchmark lines. Replay resumed with 697 and 698. A separate JAR restart retained the same proof. Real browser reconnect recovered chat and commentary. No page overflow at widths 320, 390, 768 and 1440. All test activity was isolated from the main match.
- The earlier ball-only benchmark ran in Docker. This comparison includes a change of runtime and workload and does not measure public network or rendering latency.

Phase 3 local scoreboard checks by Codex on Dec 24, 2026

- `./mvnw -B -ntp clean verify` passed 40 tests on PostgreSQL. `npm ci`, `npm run build`, Compose build and `BASE_URL=http://127.0.0.1:18080 CHROME_CHANNEL=chrome npm test` passed. All 14 Playwright checks passed. Tested two Chrome tabs, offline recovery, a controlled interrupted replay, refresh, player tables, keyboard controls and the previous account and simulation flows.
- In a separate Chrome run on the isolated packaged app, disconnected at sequence 187. Reconnected across the innings change and received 188–218. Repeated across game 4 to 5 and received 219–249. Both intervals agreed with REST. Stopped and restarted the app container with the page open. Recovered at 250 and reloaded at 250.
- Inspected real Chrome screenshots at 320, 390, 768 and 1440 CSS pixels. No horizontal page overflow. Tested both Vite proxy and packaged origin. Local only, no physical device or public WebSocket verification.

Phase 3 local transport check by Codex on Dec 24, 2026, server source at `d48f39e`

- Docker Compose on loopback port 18080, sequences 18–67. Received 2,500 of 2,500. Zero missing, duplicate, out of order, disconnected or at least 1 s late.
- Generation to receipt in ms, p50 62.9, p95 106.7, p99 111.3, maximum 112.2 (client 1, sequence 40). Estimated server clock offset −1.38 ms with ±3.74 ms uncertainty. Maximum receipt interval 2.597 s rounded up, maximum generation interval 2.518 s. Live host verification pending.


[GitHub Actions run 4](https://github.com/ChiragSood1/krikbuzz-live/actions/runs/51595916293) passed for Phase 2 at `d292009`.

Phase 2 local checks by Codex on Dec 24, 2026

- `./mvnw -B -ntp clean verify` passed 35 tests with PostgreSQL, including 10,000 seeded deliveries, rollback, a cold restart with a pending free hit, 260-event HTTP replay and concurrent admin and simulator calls.
- `npm ci`, `npm run build`, Docker build and `BASE_URL=http://127.0.0.1:18080 CHROME_CHANNEL=chrome npm test` passed on an isolated Compose project. All 10 Playwright checks passed, including automatic delivery generation. The original local volume upgraded to V3 and served health, snapshots and replay.
- Observed 66 consecutive deliveries on the isolated demo including a game change. Mean generation interval was 2.512 s, maximum 2.531 s, zero of 65 intervals above 3 s. Measured server timestamps locally, excluding deliberate downtime and admin traffic.
- Restarted the app at 66 and resumed at 67. Then 24 admin calls and two automatic deliveries all persisted. Restarted after game two ended at 119. Game three began at 120. Checked replay order and scoring totals. Public hosting and client delivery latency are unverified.

#### Phase 1 baseline

Local checks by Codex on Dec 23, 2026

- `./mvnw -B -ntp clean verify` passed 14 tests on an isolated Compose database. Eight cover accounts and authorization, six cover health and migrations.
- The packaged Java application rejected a short signing key and incomplete admin configuration. An enabled admin reached 404 on the reserved simulator route. After removal and restart, admin login returned 401 and the previous token received 403.
- `npm ci`, `npm run build`, the Docker build and `CHROME_CHANNEL=chrome npm test` passed. All 9 browser checks passed against the packaged app on a separate Compose database. The network failure was injected. Expiry used the browser test clock. Signup, duplicate detection and login used the real API.
- Recreating both containers with the same volume preserved the fan UUID and login. The old fan token returned 403 on the simulator path. Both account dialogs fit at 320, 390, 768 and 1440 px and returned focus on Escape.
- [GitHub Actions run 2](https://github.com/ChiragSood1/krikbuzz-live/actions/runs/51392363673) passed for the environment template before Phase 1. [GitHub Actions run 3](https://github.com/ChiragSood1/krikbuzz-live/actions/runs/51592403063) passed for Phase 1 at `4d0a960`.

#### Phase 0 baseline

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
| M1 | `POST /api/auth/signup` and `/api/auth/login` | [Auth](server/src/main/java/in/krikbuzz/auth) | [8 Java tests](server/src/test/java/in/krikbuzz/auth/AuthContractTest.java) and [4 browser tests](client/tests/auth.spec.ts) passed | Pending | Verify Secure cookies and real proxy addresses |
| M2 | `GET /api/matches`, `GET /api/matches/:id/balls?since=<seq>`, admin `POST /api/matches/:id/simulate` | [Engine, API and scheduler](server/src/main/java/in/krikbuzz/match) and [scoreboard](client/src/live/Match.tsx) | [Java tests](server/src/test/java/in/krikbuzz/match), [admin race](server/src/test/java/in/krikbuzz/auth/AuthContractTest.java) and [packaged replay](client/tests/matches.spec.ts) passed | Pending | Verify cadence on the deployed host |
| M3 | `/ws?matchId=<id>&since=<seq>` | [WebSocket hub](server/src/main/java/in/krikbuzz/feed) | [Replay and isolation](server/src/test/java/in/krikbuzz/feed), [browser](client/tests/live.spec.ts) and [50 sockets](scripts/verify-feed.mjs) passed | Pending | Verify delivery and reconnect on the deployed host |
| M4 | `POST /api/matches/:id/predictions`, `GET /api/matches/:id/leaderboard` | [Predictions](server/src/main/java/in/krikbuzz/prediction) and [React](client/src/prediction) | [Race and scoring](server/src/test/java/in/krikbuzz/prediction) and [two fans](client/tests/prediction.spec.ts) passed | Pending | Verify on deployed host |
| M5 | `POST /api/matches/:id/chat` | [Chat](server/src/main/java/in/krikbuzz/chat) | [HTTP and WebSocket](server/src/test/java/in/krikbuzz/chat) and [browser](client/tests/chat.spec.ts) | Pending | Check hosted moderation |
| M6 | Per-ball commentary and `POST /api/matches/:id/ask` | [Commentary](server/src/main/java/in/krikbuzz/ai) and [Ask](server/src/main/java/in/krikbuzz/ask) | [Queue](server/src/test/java/in/krikbuzz/ai) and [answers](server/src/test/java/in/krikbuzz/ask), local on-device inference | Pending | Hosted throughput and live guardrails |
| M7 | Responsive and accessible UI | [Live view](client/src/live) and [account dialog](client/src/auth/Account.tsx) | Retry, keyboard, timeout, widths passed | Pending | Remaining features and assistive technology checks |
| G1 | Redis fan-out across two instances | — | — | Pending | Optional scaling |
| G2 | Innings summary and three highlights | [Digest](server/src/main/java/in/krikbuzz/ai/Digest.java) | Three facts per completed innings on Mac | Pending | Verify hosted inference |
| Bonus | Offline scorecard PWA | [Worker](client/src/worker.js) | [Offline reopen](client/tests/offline.spec.ts) | Pending | Check public HTTPS and phone |
| Bonus | Wicket push notifications | [VAPID](server/src/main/java/in/krikbuzz/push) | Signed request preparation and deep link | Pending | Verify actual background delivery |
| Bonus | Voice Ask | [Voice](client/src/ai/Voice.tsx) | [Browser tests](client/tests/voice.spec.ts) | Pending | Real dictation on device |

### Wire format to preserve

- Signup takes `{email,password,name}`, login takes `{email,password}`. Both return `{token,user}`. Protected HTTP requests use `Authorization: Bearer <token>`. Match reads stay public.
- `GET /api/matches` returns an array. `GET /api/matches/demo` returns one snapshot with `simulated: true`, its exact `seq`, active game and `nextPrediction`. Game, innings and over numbers start at 1. Each delivery identifies the next legal slot (`ballInOver`) and the actual attempt (`attemptInOver`).
- `GET /api/matches/demo/balls?since=0` returns all history through the sequence at request start. Omitted `since` defaults to zero. Negative or nonnumeric cursors return 400 and an unknown match returns 404.
- Balls return `{"balls":[...]}` with ascending integer sequences strictly greater than `since`. WebSocket delivery messages have `"type":"ball"` and integer `seq`. Other event types never advance this cursor.
- Open a native WebSocket at `ws://127.0.0.1:8080/ws?matchId=demo&since=45` to receive all available balls after 45, followed by live deliveries. Choose an existing cursor. A normal HTTP GET without Upgrade receives 400. A future cursor closes with 1008. The optional `krikbuzz.score.v1` subprotocol also returns `{"type":"score","snapshot":{...},"serverTime":"..."}` after replay and each live batch.
- Predictions take `{innings,over,bucket}` with strings `0-5`, `6-10` or `11+`. Chat takes `{text}`. Ask takes `{question}` and returns `{"answer":"..."}`.

### Ask the match

Public `POST /api/matches/demo/ask` accepts `{"question":"Which over was the most expensive?"}` (one line up to 240 characters). HTTP 200 includes answer, gameId, asOfSeq and evidence. Open **Inspect deliveries** to check the actual attempts, extras and totals. A refusal or missing statistic returns an explanation. Expect 400 for invalid input, 404 for an unknown match and 503 for failed inference. Question text is sent to the selected model. Do not include private information.

Ask about the top scorer, individual runs or sixes by player name, most wickets, best economy, boundaries, recent one to five overs or the most expensive over across this game. Started partial overs count, including extras. Score, wickets lost, partnership and chase questions concern the current innings. Ask who won the previous match for the archived result. The assistant supports a limited English vocabulary. Use a single question and one unambiguous name.

### Commentary and quota

`GET /api/matches/demo/commentary` returns enabled state and the newest 100 jobs. Use `?since=<seq>` to page older ranges in ascending order. The score protocol sends `commentary` with data containing matchId, seq, status and line. The UI labels only persisted model-selected phrasing as AI. Disabled or exhausted budgets leave work pending. The operator recovery procedure is in ARCHITECTURE.md.

See [capacity and workload budgets](RELEASE.md). Default caps protect development traffic and cannot cover continuous generation. The fallback is always labelled as recorded play.

### Chat and model setup

Public `GET /api/matches/demo/chat` returns the latest 50 messages in ascending order. Add `?since=<messageId>` to page forward by 100. Authenticated `POST` to the same path takes `{"text":"What a brilliant shot!"}` (one line, 1–280 characters). Reuse the optional UUID `Idempotency-Key` header on uncertain retries. Expect 201, 400 for validation, 401 without a token, 409 for key conflict, 422 for a block, 429 with Retry-After on the sixth attempt in ten seconds or 503 when moderation fails. Only approved messages enter history.

For Cloudflare select `AI_PROVIDER=cloudflare` with server-only `CF_ACCOUNT_ID` and `CF_AI_TOKEN`. Verify spend limits before use. No automatic provider fallback occurs. Both hosted paths require staging verification. The default Groq configuration uses a server-only `GROQ_API_KEY` in ignored `.env`. Without it the Docker app keeps scoring but AI is unavailable. When enabled, chat text is sent to the configured model for moderation. Never paste a key into chat or the client. As an alternative for local testing with Apple Intelligence available on macOS 27, compile the optional adapter and run the native JAR with the database running and the Compose app stopped. From the repository root, build the client and server, then run

```sh
docker compose stop app
docker compose up -d --wait db
(cd client && npm ci && npm run build)
(cd server && ./mvnw -DskipTests package)
swiftc -parse-as-library scripts/AppleModel.swift -o server/target/apple-model
set -a; . ./.env; set +a
SERVER_ADDRESS=127.0.0.1 APPLE_MODEL_EXECUTABLE="$PWD/server/target/apple-model" SPRING_WEB_RESOURCES_STATIC_LOCATIONS="file:$PWD/client/dist/" java -jar server/target/krikbuzz.jar
```

### Prediction API

Submit `{"innings":1,"over":3,"bucket":"6-10"}` to `POST /api/matches/demo/predictions` with the fan bearer token. Use the current nextPrediction coordinates. Our UI also sends `?gameId=...` to reject a stale game. Expect 201 with target, bucket and PENDING status, 400 for malformed input, 401 for guests, 403 for non-fans and 409 for duplicate or closed targets. The first attempt locks the over, even a wide. Team runs including extras yield 10 for exact, 3 adjacent or 0 opposite. Started partial overs count, unstarted targets are void.

`GET /api/matches/demo/leaderboard` returns version, gameId, nextPrediction, community counts and percentages, participants and top 50 rankings. A bearer token also returns personal rank and up to 12 private history entries. Inspect the deliveries at `GET /api/matches/demo/overs/{game}/{innings}/{over}`. The UI never sends stale picks on reconnect.

## AI usage log

| Task | Tool and decision | Agent verification | Limit |
| --- | --- | --- | --- |
| API foundation | Codex generated Spring MVC, Flyway and Compose setup. Used real HTTP and PostgreSQL tests over mocked controllers. | Java 21, clean PostgreSQL 17.12, Maven verify passed 5 tests. | Local only. Health reports HTTP reachability. No entrant-run checks recorded. |
| Restart bug | Codex reproduced a failed second boot and pinned Flyway history to `public`. | 6 Java tests passed, including a second migration pass. Relaunching the JAR returned 200. One V1 entry remained. | Local Compose volume. |
| Connectivity screen | Codex generated the React client and Playwright checks. Used a manual retry and bounded fetch. | Strict typecheck, Vite build and 5 checks passed in Chrome against Vite and Spring. | Failure, HTML and timeout responses injected in browser tests. Success and retry use the actual API. |
| Production and CI | Codex wrote the multi-stage build, CI workflow and docs. Added unzip to keep Maven ZIP checksum validation after a build failure. | Docker build, clean start, Playwright, restart and actionlint passed locally. | No remote CI, deployment, physical device or entrant-run test claimed. |
| Environment template | Codex added an example with a blank required password and narrowed the Git exception to the root template. | Gitleaks history scan, ignore rules and Compose validation with and without a generated password. | Scans cannot rule out every sensitive value. |
| Phase 1 API | Codex implemented signup, login, PostgreSQL uniqueness and JWT role checks. Added a check for the currently enabled admin UUID. | 14 Java tests and temporary-admin restart checks passed. | Local only. No simulator action or remote CI claim. |
| Phase 1 UI | Codex built the account dialog and in-memory session. Corrected lost keyboard focus by waiting for the native close event. | The focused regression passed three times, then all 9 browser tests passed. | Chrome on macOS, no physical phone or screen-reader review. |
| Phase 2 scoring | Codex separated weighted selection from pure cricket transitions, tracking attempted and legal deliveries independently. | 12 engine tests passed, including invariants across 10,000 seeded deliveries. | Fictional five-over format with the scoring limits in ARCHITECTURE.md. |
| Phase 2 storage | Codex implemented row-locked appends, indexed delivery history and bounded game snapshots. | Four PostgreSQL integration tests passed, including replay of 310 balls, rollback, concurrent reader isolation and game archival. | One database and local processes only. |
| Phase 2 simulation | Codex connected scheduled and authorized writes to one transaction, streamed ordered REST history and added restart and concurrency checks. | 35 Java tests and 10 Playwright checks passed. Verified two real container restarts and measured a full game locally. | One scheduler, local PostgreSQL, no WebSocket latency or deployed performance claim. |
| Phase 3 transport | Codex built native WebSocket replay and fan-out from committed PostgreSQL rows with a bounded queue and a single writer per connection. | 40 Java tests passed locally. Paused a test writer at 46, committed 53 and verified ordered delivery through 54. Tested separate matches, rollback, cleanup, duplicate suppression and overflow. | The blocked writer and queue limit use test doubles. Replay, transactions and native network clients also ran against real PostgreSQL and Spring Boot. |
| Phase 3 load check | Codex wrote a Node 22 socket probe with REST reconciliation and clock bracketing. | 50 clients × 50 deliveries passed locally. | Same-machine Docker traffic, plain ball protocol, no public proxy or rendering time. |
| Phase 3 scoreboard | Codex wrote the React match view, original team crests and stadium, IndexedDB checkpoint, replay validation and browser tests. Used authoritative snapshots to avoid reimplementing scoring in React. | 14 Playwright checks passed. Inspected four Chrome widths and observed real local restart and boundary recovery. | Browser offline mode and one controlled socket interruption. No physical phone, public hosting or offline shell claim. |
| Phase 4 predictions | Codex added V4 and serialized submissions with scoring. Corrected the race test to inspect the actual lock-owning connection. | Six scoring cases, ten prediction and four storage tests passed locally. | Real PostgreSQL and isolated fixtures. |
| Phase 4 board | Codex separated the ranking query from the simulator, corrected an empty JDBC result handler and added replaceable React controls. | 58 Java tests and 15 Playwright checks passed, including cold starts and separate accounts. | Local database, automated test fans in a disposable environment. |
| Phase 5 | Codex implemented the public history, client, server limits and model adapters. Clarified a false positive for Hinglish praise and handled provider safety refusals. | Seven chat/feed Java checks, browser recovery and a real local Apple model HTTP check. English and Hinglish praise returned 201, two abusive messages and an injection returned 422. | Automated tests substitute the model. Small manual sample, no hosted verification. |
| Feed latency | Codex added a coalesced after-commit wake-up for the shared poller after measuring prediction traffic. | Local 50 × 50 before the change, 0 missing, duplicate or unordered, p50/95/99 of 72.55/105.59/138.02 ms and 138.68 ms maximum. | More events than the Phase 3 baseline. Local measurements only. |
| Phase 6 commentary | Codex implemented a leased work queue and allowed the model to choose phrasing with trusted fact slots. | Eight Java queue and storage tests passed. The local Apple model produced five successive lines matching WebSocket and REST, sequences 352–356. | Local only. No cloud key or production quota verified. |
| Phase 6 questions | Codex implemented allowlisted operations and evidence. Narrowed candidate groups after the on-device model misclassified leader questions. | 70 backend tests passed including ties, a pinned rollover and invalid output. Tested the narrow layout with a simulated outage, then 15 supported examples with real local inference. | Finite English vocabulary. Hosted inference, cost controls for public questions and public deployment remain unverified. |
| Commentary scheduling | Codex switched the worker to a fixed delay after observing a local clock jump. A paused machine should not cause a burst of overdue hosted requests. | Five Java queue tests passed, including a six-delivery batch cap and budget exhaustion. | Retries still consume provider quota. A suspended laptop cannot meet the live delivery cadence. |
| Ask regressions | Codex corrected singular units in recaps and separated the answer announcement from API health after six ambiguous browser checks. | Four question integration tests and all 17 packaged browser tests passed. Independently recomputed the leaders, six, 21-run over and chase equation from REST history. | Automated Chrome on macOS, no screen reader verification. |
| Group 1 verification | Codex added an isolated chat and question companion for the feed benchmark. Kept the uninterrupted run separate from a host pause. | 2,500/2,500 in order, database and process restart checks, real on-device model, separate packaged no-key check. | Local runtime and isolated test activity only. |
| Group 2 | Codex · Offline shell uses hashed release assets and normal worker activation. IndexedDB stores the confirmed public state and timestamp atomically. Chrome reopened offline and replayed 132–138. Storage denial preserved live scoring. | Local verification | Public checks pending |
| Group 2 | Codex · Voice uses tap-only browser recognition and editable input. Simulated denial and retry passed in Chrome. Speech may be processed by the browser provider. | Local verification | Public checks pending |
| Group 2 | Codex · Innings summaries use unique jobs per game and innings. Three leased attempts select verified IDs in three groups. The hosted budget defaults to ten calls per UTC day. Six queue tests passed including one-ball chase and invalid response retry. | Local verification | Public checks pending |
| Group 2 | Codex · While away uses a separate visible cursor and groups the captured range by game and innings. Momentum compares successive blocks of six attempts. Added wicket evidence, navigation and last-pick feedback. The packaged suite passed 22 tests after separating voice and answer announcements. A signed-in fan returned across innings at 865–871 and inspected the wicket-free key play. | Local verification | Public checks pending |
| Hosted audit | Codex sampled request content with an external local tokenizer and compared official pricing. | See ARCHITECTURE.md for assumptions and measured prompt lengths. | No hosted usage or accuracy claim. |
| Group 2 | Codex · Corrected offline standings, disabled disconnected sign-in prompts for actions and fixed singular units in the recap. Chrome reported zero installation errors in a persistent profile. Cold scorecard replay 1451–1457 and all 22 UI tests passed. | Local verification | Public checks pending |
| Group 3 | Codex · Added opt-in Cloudflare inference, durable interactive quotas and TLS deployment configuration. Verified 75 server tests and local Caddy validation. Hosted quality and costs need staging. | Local verification | Public checks pending |
| Group 3 | Codex · Restored fan JWTs via a scoped HttpOnly Strict cookie and same-origin custom header. Protected actions still require Bearer. Added account and IP throttling and isolated questions per match after a 429 regression. Verified 76 backend tests and browser refresh and logout. | Local verification | Public checks pending |
| Group 3 | Codex · Applied UI UX Pro Max sports typography and accessibility guidance to an original editorial match layout. Checked seven Chrome widths, 22 browser tests and adjusted ball artwork behind narrow scores. | Local verification | Public checks pending |
| Group 3 | Codex · The stream lock freezes entries on the first attempt. Settlement stores the tally and one crowd result per immutable pick. Five voters and a unique wrong plurality are required. Prediction and restart suites passed. | Local verification | Public checks pending |
| Group 3 | Codex · Batched persisted reactions by game every 750 ms and kept their totals separate from delivery cursors. Two Chrome sessions verified fan-out and duplicate rejection. Scoped a previously ambiguous filter test. | Local verification | Public checks pending |
| Group 3 | Codex · Reconciled seven badges from persisted game results on profile sync. Unlock time records first reconciliation. Prediction tests verified repeat sync, points isolation and a completed title. | Local verification | Public checks pending |
| Group 3 | Codex · Derived interactive innings moments from sealed delivery history. Tested a sixth-ball extra, milestone and wicket before over completion. | Local verification | Public checks pending |
| Group 3 | Codex · Added team selection under the game lock. Shared leaderboard snapshots aggregate supporter accuracy across all their game picks. Verified first choice, private selection, rollover and 14 prediction tests. | Local verification | Public checks pending |
| Group 3 | Codex · Preserved shared professional AI lines. Offered four labelled fact templates and a local preference while optional hosted style generation remains disabled for capacity. Tested wide versus boundary wording. | Local verification | Public checks pending |
| Group 3 | Codex · Implemented opt-in encrypted VAPID push with endpoint allowlisting and at-most-once delivery. Verified request preparation and Chrome deep links. Fixed a prediction test selecting team support. Device receipt unverified. | Local verification | Public checks pending |
| Group 3 | Codex · Inspected seven live widths again, protected narrow scores from the artwork and moved social controls below player statistics on phones. | Local verification | Public checks pending |
| Group 3 | Codex · Documented the tested single-instance release, rollout limits and proposed scaling. Verified local links, both benchmark files, clean clone and passing GitHub Actions for dfbb07c. | Local verification | Public checks pending |
| Group 3 | Codex · Chrome exposed duplicate sections on game rollover. Reproduced two player sections in the controlled test, gave siblings distinct React keys and passed all 28 packaged checks. | Local verification | Public checks pending |
| Vercel prep | Codex · Split Spring into a web profile and a private worker. A PostgreSQL tick claim rolls back with its delivery. Tested six contenders, two Docker workers, two web replicas and 50 simultaneous score sockets. Side updates use committed versions for demo. | Local verification | Public checks pending |
| Vercel prep | Codex · Added opt-in Workers AI Granite with model allowlisting and request tests. The default model is unchanged. Live provider quality, usage and compatibility still require a private trial. | Local verification | Public checks pending |
| Vercel prep | Codex · Prepared the root Container configuration and private worker Compose file. Rehearsed worker and web shutdown separately. No hosted deployment or provider calls were made. | Local verification | Public checks pending |
| Concept D | Codex · Integrated the two approved Concept D references with existing live data and one socket. Used UI UX Pro Max for focus and shared navigation. Verified 82 Java tests, 28 updated browser regressions and responsive checks. No hosted AI trial. | Local verification | Public checks pending |
| Concept D | Codex · Compared Chrome captures against the approved references and refined spacing, mobile history and chart evidence. AI Key shares the summary query. The final packaged suite passed 31 browser tests. Local socket tests delivered 7500 of 7500 receipts. | Local verification | Public checks pending |
| SPA | Codex · Hash navigation switches between Live, Scorecard, Predictions, Leaderboard and Profile. The match subscription and floating chat stay mounted across views so navigation preserves the socket and unsent messages. All 32 packaged Chrome tests passed, including history, draft retention and keyboard controls. | Local verification | Public checks pending |
| RCB–MI replay | Codex · Adapted the Cricsheet fixture and validated all 253 attempts through serialized scorecards. The Maven suite passed 83 tests on the legacy test database. | Local verification | Public checks pending |
| RCB–MI replay | Codex · Integrated the IPL team crests, replay date and T20 charts. All 33 packaged Chrome tests passed. Checked late first innings, chase and final layouts with recorded scorecards at seven widths. | Local verification | Public checks pending |
