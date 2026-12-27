# Krikbuzz Live

[Open the match](https://krikbuzz-live-client-roan.vercel.app/) · [Scorecard](https://krikbuzz-live-client-roan.vercel.app/#card) · [Architecture](ARCHITECTURE.md) · [Verification](#verification) · [AI usage](docs/ai-usage.md)

A mobile cricket match centre for the AccioJob India AI Open 2026, Full Stack Developer, Build track. Follow a live-paced replay of **RCB vs Mumbai Indians** at Wankhede on 7 April 2025. Each of the 253 recorded attempts advances the score through the same Java rules engine. Predictions, rankings and fan interactions happen in real time. It is a historical replay, so the result is knowable.

> **Public demo · 27 December 2026.** The simulator resumed after a DNS outage. Its Docker worker depends on the host Mac. Hosted AI credentials and push keys are absent. Ordinary chat submissions and grounded questions return 503. Match facts remain visible, and pending AI jobs are not presented as generated content. See the measured delivery limits below.

![Production match view with the replay date, team scores, latest over and play-by-play](docs/live.png)

[Phone view](docs/mobile.png) · [Player statistics and over charts](docs/scorecard.png) · [Mobile predictions](docs/predict.png)

## Try it in two minutes

1. Open Live Match as a guest. Select a ball for its exact score and participants. Switch to Scorecard to compare the innings and expand Match Analytics.
2. Create a fan account with a unique test email, a public display name and a fresh password of 8–128 characters. Use a disposable address you control. No shared password or administrator account is published.
3. Choose a next-over bucket under Predictions. The first attempt locks the pick, including a wide. Inspect the settled points and underlying balls in Leaderboard. An exact pick earns 10, the adjacent bucket earns 3 and the opposite earns 0.
4. Wait for **Offline scorecard ready**, disconnect and reopen the same origin in the same browser profile. Reconnect after several balls and open While You Were Away. The recap links directly to the missed attempts.

## Competition coverage

Java paths below are under [in/krikbuzz](server/src/main/java/in/krikbuzz). Tests are in the [Java suite](server/src/test/java/in/krikbuzz) and [Playwright suite](client/tests). Status describes this deployment, including incomplete requirements.

| Requirement | Implementation and test | Production evidence |
| --- | --- | --- |
| M1 · Auth and roles | auth/SecurityConfig, AuthContractTest | Signup 201, login 200, bad password 401. Anonymous simulation 401, fan 403. Successful admin action tested locally only. |
| M2 · Feed | match/CricketEngine, MatchStore, WankhedeReplayTest | Sequences 1–531 matched REST on replay. Games ended at 253 and 506. Continuity was interrupted by worker DNS failure. |
| M3 · Real time | feed/MatchHub, FanConnection, MatchHubTest, live.spec.ts | Native WSS resumed from 49 through live ball 532. See the 50-client results below. |
| M4 · Predictions | prediction/PredictionService, PredictionTest | Three-field pick 201, duplicate and late requests 409. Game 2, innings 1, over 14 totalled 20. The 6–10 pick earned 3 on the board. |
| M5 · Chat | chat/ChatController, ChatStore, ChatTest | History 200. Injection filter 422. Rapid attempts reached 429. Normal posts and AI classification unavailable. |
| M6 · AI | ai/Commentary, ask/Scorebook, CommentaryTest, AskTest | No ready lines in the sampled 100. Top scorer returned 503. A future-result question was refused without inference. |
| M7 · UX | client/src/live, concept.spec.ts, offline.spec.ts | Chrome passed navigation at 11 widths, keyboard checks, detail and offline recovery. No physical phone or screen-reader certification. |
| G1 · Redis | SharedSideUpdates, scripts/verify-split.mjs | PostgreSQL-backed replica coordination. Redis is not implemented. |
| G2 · AI highlights | ai/Digest, CommentaryTest | Both sampled summaries paused. Three verified highlights require inference. |
| Offline PWA | client/shell.mjs, live/checkpoint.ts | Passed a cold offline reopen and ordered recovery from 517 to 523 on the public site. |
| Voice | client/src/ai/Voice.tsx, voice.spec.ts | Chrome denied microphone access and retained typing on production. Editable transcript tested with a browser fixture. Real microphone to hosted answer unverified. |
| Wicket push | push/WicketAlerts, live/Alerts.tsx | Public VAPID key absent. No end-to-end push confirmed. |

Other features include team support, Fan Battle, seven achievements, a wicket timeline and per-ball reactions. Beat the Crowd records a distinction for an exact pick against a unique wrong favourite with at least five picks. It adds no points. A reaction failed on the initial deployment and succeeded on retest with a WebSocket update for the game.

## Verification

Measured on 27 December 2026 with Node 22.19. All timing columns use milliseconds. [Raw reports](docs/verification.json) include clock samples, worst client and sequence, and receipt counts.

| Run | Sequences | Received | Missing / closed | p50 / p95 / p99 | Max ± clock bound | ≥1 s | Max generation gap |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Local baseline · d33afd0 | 49–98 | 2500/2500 | 0 / 0 | 12.5 / 19.2 / 21.0 | 21.2 ± 4.5 | 0 | 2518 |
| Public baseline · d33afd0 | 324–373 | 2100/2500 | 400 / 11 | 861.9 / 1228.5 / 1336.5 | 1354.9 ± 100.1 | 391 | 3256 |
| Local release · 6ac0a75 | 154–203 | 2500/2500 | 0 / 0 | 12.5 / 21.2 / 51.0 | 51.7 ± 3.3 | 0 | 2521 |
| Public release · 6ac0a75 | 514–563 | 50/2500 | 2450 / 50 | 474.9 / 672.6 / 773.6 | 773.6 ± 122.9 | 0 | 3222 |
| Public repeat · 6ac0a75 | 585–634 | 1491/2500 | 1009 / 50 | 533.1 / 861.5 / 2042.6 | 2118.4 ± 133.0 | 56 | 2891 |

**The public 50-client requirement failed.** No received rows were duplicated or out of order in any run. The last public repeat closed all 50 sockets abnormally (1006), nine after sequence 613 and 41 after 614. The slowest measurement was client 46 at sequence 588. The reason for disconnection remains unresolved. Reconnecting a browser restored its history, but missed live deadlines still count as misses.

The [benchmark](scripts/verify-feed.mjs) opens 50 plain native sockets, compares 50 consecutive live balls against the persisted REST interval and brackets server time with five probes before and after. It measures server creation to Node receipt, including commit time. It excludes rendering. Closures count through the end of observation. Percentiles describe received frames only.

**Local release checks.** A fresh checkout at d33afd0 passed 83 Java tests and 33 packaged Chrome tests. After fixes, 85 Java tests and 34 browser tests passed with PostgreSQL, including rollback, replay and missing-provider budgets. The isolated database and app restarted with sequence 225 intact and continued at 226. The production web bundle was checked for loopback addresses. No credentials were detected by the all-history Gitleaks scan. These checks do not establish a hosting lifetime or uninterrupted operation through January.

## Run locally

Docker with Compose v2, BuildKit and OpenSSL are sufficient. The image builds React 19, TypeScript and Vite, then packages the assets into a Java 21 Spring Boot JAR. Spring Security, Spring JDBC and Flyway use PostgreSQL 17 in Compose.

```sh
git clone https://github.com/ChiragSood1/krikbuzz-live.git
cd krikbuzz-live
# Create a new local configuration only if none exists.
if [ ! -e .env ]; then
  (umask 077 && printf 'DB_PASSWORD=%s\nJWT_SECRET=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -base64 32)" > .env)
fi
docker compose up --build -d --wait
curl -fsS http://127.0.0.1:8080/api/health
```

Open [localhost](http://127.0.0.1:8080/). Stop with `docker compose down`. Keep the named volume for persistence. The local service starts the simulator even without provider credentials.

### Configuration

Use [.env.example](.env.example) for the combined app. The [web](deploy/web.env.example) and [worker](deploy/worker.env.example) templates document separate runtime roles. Never commit real values, put them in browser variables or use production credentials for tests.

| Variables | Purpose |
| --- | --- |
| DB_PASSWORD, JWT_SECRET | Database password and Base64 signing key containing at least 32 random bytes. Use a different key per environment. |
| DB_PORT, PORT, DB_URL, DB_USER | Local PostgreSQL host port defaults to 5433. HTTP uses 8080. Hosted Spring needs a JDBC URL with TLS verification, the pooled Neon host for web traffic and direct host for the worker. |
| SPRING_PROFILES_ACTIVE, SESSION_SECURE | Use vercel with secure cookies on HTTPS. The private worker uses worker. Leave profiles unset for combined local Compose. |
| DEMO_ADMIN_EMAIL, DEMO_ADMIN_PASSWORD | Optional pair. For isolated admin testing choose an unused address and a 16–128 character random password. Restart, sign in and use the returned Bearer token. Leave blank on public demos. |
| AI_PROVIDER, GROQ_API_KEY, GROQ_MODEL | Choose groq and supply a fresh server-side key and compatible JSON model on both roles. |
| CF_ACCOUNT_ID, CF_AI_TOKEN, CF_MODEL | Alternative when AI_PROVIDER is cloudflare. Use a supported model from HostedSettings. |
| COMMENTARY_REQUESTS_PER_DAY, SUMMARY_REQUESTS_PER_DAY, MODERATION_REQUESTS_PER_DAY, QUESTION_REQUESTS_PER_DAY | UTC caps default to 50, 10, 30 and 10. These are trial limits. Continuous AI coverage needs a separate quota review. |
| VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY, VAPID_SUBJECT | Optional Web Push identity. Only the public key reaches clients. |

The [split deployment guide](VERCEL.md) covers Vercel, the worker and hosting constraints. On an affected worker host only, append `-f compose.worker-dns.yaml` after `-f compose.worker.yaml` to use the audited DNS override. Verify actual movement with two snapshots. A green health endpoint alone only establishes web liveness.

### Run tests

Use Java 21, Node 22.24 and unzip. In a **separate disposable checkout** with its own database and the generated local .env, keep the app stopped for Maven integration tests. Free ports 5433 and 8080 first. Run the benchmark on a quiet local instance.

```sh
docker compose stop app
docker compose up -d --wait db
set -a
. ./.env
set +a
(cd server && ./mvnw -B -ntp clean verify)
docker compose up --build -d --wait
(cd client && npm ci && npm run build && npx playwright install chromium && npm test)
node scripts/verify-feed.mjs
```

## API contract

Use JSON bodies and `Authorization: Bearer <token>` for protected calls. The permanent match ID is `demo`. In the table, `M` abbreviates `/api/matches/demo`. All delivery and replay cursors are integers.

| Method and path | Input and result |
| --- | --- |
| GET /api/health | `{"status":"ok"}` |
| POST /api/auth/signup | `{"email":"…","password":"…","name":"…"}` → token and user, 201 |
| POST /api/auth/login | `{"email":"…","password":"…"}` → token and user, 200 |
| GET /api/matches · GET M | Match list or snapshot with seq, game, score and nextPrediction |
| GET M/balls?since=49 | `{"balls":[…]}` ordered strictly after 49 through a fixed upper cursor |
| WSS /ws?matchId=demo&since=49 | Replay followed by live `{"type":"ball","seq":50,…}`. Optional krikbuzz.score.v1 adds typed snapshots and fan events. |
| POST M/predictions | Fan. `{"innings":1,"over":2,"bucket":"6-10"}`. Buckets 0-5, 6-10, 11+. Optional gameId query protects against rollover. |
| GET M/leaderboard | Public rankings and vote totals. Fan token adds private history. |
| GET M/chat · POST M/chat | Public history. Signed-in post `{"text":"Great shot!"}` returns 201 after moderation. Optional UUID Idempotency-Key. Five attempts per ten seconds. |
| POST M/ask | `{"question":"Who is the top scorer?"}` → answer with asOfSeq and evidence when available |
| POST M/simulate | Admin only. One serialized delivery. Avoid calling during timing tests. |

Invalid bodies return 400, missing authentication 401, forbidden roles 403, missing matches 404, prediction conflicts 409, moderation blocks 422 and throttling 429. A 503 means AI could not complete the operation.

## AI usage and guardrails

Codex assisted with scaffolding, scoring, SQL, browser UX, deployment checks, tests, documentation and debugging. The [task-by-task AI usage log](docs/ai-usage.md) includes historical results and limits. UI UX Pro Max and supplied Stitch references informed the interface.

Runtime models select constrained labels or evidence. Java computes numbers from stored deliveries through a pinned sequence and validates model output. A model chooses a commentary style per ball, while the renderer inserts the actual outcome. A separate moderation request must approve each chat message before it can be stored or broadcast. Inference outages leave the scorer running.

Match data was derived from [Cricsheet IPL JSON, match 1473458](https://cricsheet.org/downloads/) and checked against the [IPL match report](https://www.iplt20.com/news/article/tata-ipl-2025-match-21-mi-vs-rcb-match-report). [Team crests](https://www.iplt20.com/teams) belong to their owners. This independent project has no official affiliation. Redistribution permissions have not been confirmed.
