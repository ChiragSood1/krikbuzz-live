# Krikbuzz Live · Vercel deployment decision

**Deployment update · 27 December 2026.** The [web origin](https://krikbuzz-live-client-roan.vercel.app/) now runs on Vercel with Neon and a private Docker worker on the developer Mac. This document records the original capacity analysis and rollout plan. The [latest verification](README.md#verification) takes precedence over rehearsal results. Hosted inference and push credentials are missing. Service through January is unverified.

### Worker recovery

Check that the delivery cursor advances, even when the liveness check succeeds. If the host resolver refuses the Neon name but the endpoint resolves with the approved public resolver, this project can use a container-only DNS override. It sends the worker’s DNS queries to Google Public DNS. Omit the final Compose file on hosts with working DNS. Keep JDBC certificate and hostname verification enabled.

```sh
docker compose --project-name krikbuzz-worker --env-file "$HOME/krikbuzz-worker.env" \
  -f compose.worker.yaml -f compose.worker-dns.yaml up -d --build --wait
```

Use the existing project name when updating an existing worker. The current host must stay powered and connected. Use the worker template outside version control with owner-only permissions. The web role needs a hosted credential for questions and moderation. The worker separately needs one for commentary and summaries. Apply the same provider choice to both roles, provision separate scoped credentials where possible and recheck daily caps.

## Recommendation

Serve React, Spring MVC and native WebSockets through one Vercel Container Function. Run a single private copy of the same Docker image as a Spring worker near PostgreSQL. PostgreSQL holds the match, tick deadline, queues, daily budgets, sessions and stream cursors. The planned Cloudflare Workers AI integration uses HTTPS. No Node backend, Redis, public worker port, separate API hostname, scheduled HTTP requests or browser keep-alive is required.

**Continuous simulation and continuous public connections have different costs.** Use Hobby only for eligible traffic with intermittent viewers. Even with an external worker, free Vercel cannot guarantee a continuously occupied public scoreboard. Confirm [usage eligibility](https://vercel.com/docs/limits/fair-use-guidelines) for this competition before launch.

| Decision | Official constraint and January arithmetic |
|---|---|
| [Container Runtime](https://vercel.com/docs/functions/runtimes/container) | Beta on all plans. Root Dockerfile builds React and packages it in the Java 21 JAR. Select Container, port 8080 and Mumbai (bom1) near the database. Production scales down after five traffic-free minutes, preview after 30 seconds. Allow for cold starts and a 30-second SIGTERM grace period. |
| [Native sockets](https://vercel.com/kb/guide/docker-on-vercel-vs-render) and [Fluid Compute](https://vercel.com/docs/fluid-compute) | Concurrent connections can share one instance. Each socket stays on its own accepting replica. [Even idle sockets retain memory](https://vercel.com/docs/functions/websockets). The [Hobby duration ceiling](https://vercel.com/docs/functions/limitations) is 300 seconds. Expect about 12 reconnects per continuously connected viewer per hour, possibly more. |
| [Hobby](https://vercel.com/docs/plans/hobby) | Monthly 4 active CPU hours, 360 GB-hours provisioned memory, 1 million invocations and 100 GB fast transfer. At 2 GB, about 180 occupied instance-hours total, or 5.8 hours/day in January before other requests. One always-occupied instance needs 1,488 GB-hours. Replicas add up. React assets, history downloads, upgrades and polling also consume resources. |
| [Daemons](https://vercel.com/docs/daemons) | Continuous, no inbound HTTP, production-only beta. [Hobby limits](https://vercel.com/docs/daemons/limits) are 5 active CPU hours and 420 GB-hours monthly. Minimum 1 GiB × 744 hours exceeds 420. Even idle this stops by 17.5 days, until the next UTC month. No daemon configured. |
| [Neon](https://neon.com/pricing) | 100 CU-hours and 1 GB stored on Free. A continuous 0.25 CU uses 186 CU-hours in January. Free covers about 400 hours at that floor. Worker traffic prevents scale-to-zero. At Launch list prices, 186 × $0.106 = $19.72 compute plus $0.35/GB-month storage, scaling, transfer and applicable extras. Confirm Marketplace terms. |
| Retention | At 2.5 seconds, 34,560 balls/day and 1,071,360 in January. A 57-row sample averaged 833 bytes of PostgreSQL payload alone, about 893 MB/month before indexes, commentary, cards, backups and other data. Keep full history for replay. Monitor actual disk and egress. |

### Choose infrastructure before creating anything

1. **Managed path.** Use Neon for a short isolated rehearsal. Continuous January operation needs extra capacity. A [DigitalOcean Basic VM](https://www.digitalocean.com/pricing/droplets) with 2 GiB and 1 vCPU is a $12/month worker candidate. Together with the Neon compute floor, budget at least $31.72/month before storage, taxes, AI, network and possible Vercel upgrades. This is a sizing estimate, not an approved purchase.
2. **Conditional zero-cash path.** If eligible for the [Google Cloud trial](https://cloud.google.com/free/docs/free-cloud-features), $300 over 90 days can cover a supported VM, storage and network subject to the estimate and remaining balance. Payment verification may be required. Check the actual expiry extends past January 31. Without upgrade the trial stops when credits or time run out. Run the worker and PostgreSQL 17 on that VM with durable disk and tested encrypted backups. This replaces Neon and requires separate database operations. Require a certificate-verified, authenticated pooled endpoint accessible from Vercel. Never expose an unrestricted PostgreSQL listener. Resolve secure ingress first, since Hobby egress addresses cannot be assumed fixed. No such endpoint has been provisioned or tested.
3. **If viewers must stay connected 24/7**, obtain approval for adequate Vercel capacity or revisit the public hosting requirement. A free VM alone does not fix the socket cost. Do not rely on repeated pings, multiple free accounts or resetting quotas.

## Accounts and settings

- GitHub access to ChiragSood1/krikbuzz-live, a Vercel account with project settings access, a Neon account or Vercel Marketplace integration, an always-on Docker VM with SSH key access, and a Cloudflare account with Workers AI. A vercel.app domain is sufficient. No Apple device or paid Workers plan is required for a trial.
- [Vercel Postgres](https://vercel.com/docs/postgres) uses Marketplace providers. The [Neon integration](https://neon.com/docs/guides/vercel-managed-integration) supplies database URLs. Spring expects separate JDBC settings. Never paste a full postgres://user:password@... URL into DB_URL. Use a dedicated database, direct owner for Flyway, and a separate least-privilege web login with schema usage, required table DML and sequence access. Check privileges again after migrations, including feed_versions trigger writes.
- Start from deploy/web.env.example in Vercel runtime settings and deploy/worker.env.example in a mode-0600 file outside the VM checkout. The examples contain no usable credentials. Set environment scopes separately. Never give previews production credentials or a production database. Avoid VITE_ variables, image build arguments, browser code or Git for secrets.

| Variable | Exact role |
|---|---|
| PORT, SPRING_PROFILES_ACTIVE, SESSION_SECURE | Web 8080, vercel, true. PORT must match the Vercel project routing setting. Worker Compose sets the worker profile and binds health to loopback inside the container. Leave simulation, Flyway and background AI flags at profile defaults. |
| DB_URL | Web uses the [pooled hostname](https://neon.com/docs/connect/connection-pooling) containing -pooler. Worker uses the direct hostname for migrations. Replace the host and database in each template. Keep [verify-full and the Java trust store](https://jdbc.postgresql.org/documentation/ssl/). Validate the certificate and hostname in staging. |
| DB_USER, DB_PASSWORD | Corresponding database role and raw password. Use literal quoting in private Compose env files if needed. |
| JWT_SECRET | Generate once per environment with openssl rand -base64 32 and store privately. Identical on all replicas of that environment. Rotation invalidates signed sessions. |
| AI_PROVIDER, CF_MODEL | cloudflare and @cf/ibm-granite/granite-4.0-h-micro on both roles. The application default remains Gemma for current Cloudflare users. The existing default provider is Groq unless explicitly changed. |
| CF_ACCOUNT_ID, CF_AI_TOKEN | 32 hexadecimal account ID and a [Workers AI API token](https://developers.cloudflare.com/workers-ai/get-started/rest-api/) scoped to this account with Workers AI Read and Edit. Prefer separate revocable tokens per service. Revoke any earlier exposed key before reuse of that provider. |
| COMMENTARY_REQUESTS_PER_DAY, SUMMARY_REQUESTS_PER_DAY | Match both roles. Start at 50 and 10 for a small test only. |
| MODERATION_REQUESTS_PER_DAY, QUESTION_REQUESTS_PER_DAY | Web only, start at 30 and 10. All four caps count requests across replicas in PostgreSQL by UTC day. |
| DEMO_ADMIN_EMAIL, DEMO_ADMIN_PASSWORD | Optional on web only. Leave both unset or set both together with a unique 16–128 character password. Never publish admin access. |
| VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY, VAPID_SUBJECT | Optional push. Use the same P-256 pair and valid contact on both roles, or leave all three unset. |

## Hosted AI gate

[Granite 4.0 H Micro](https://developers.cloudflare.com/workers-ai/models/granite-4.0-h-micro/) lists structured responses and [OpenAI-compatible chat](https://developers.cloudflare.com/workers-ai/configuration/open-ai-compatibility/). [Cloudflare pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/) lists 1,542 neurons per million input tokens and 10,158 per million output, equivalent to $0.017 and $0.112. Workers Free allows 10,000 neurons per UTC day across the account, then rejects further requests. [Text generation limits](https://developers.cloudflare.com/workers-ai/platform/limits/) normally allow 300 requests/minute. Confirm the specific model and account.

With six deliveries per batch at best, or an eight-second queue cycle near 3.2 per batch, allow roughly 5,760–10,800 commentary calls. Add an illustrative 1,140 summaries, 1,000 moderated messages and 200 questions per day for 8,100–13,140 calls, averaging 5.6–9.1/minute. Bursts, retries and short chases change these figures. The previous tokenizer estimate of 1.506M input and 201k visible output gives about 4,364 neurons/day. A smaller-batch scenario of 1.879M input and 206k output gives about 4,990. These are estimates from another tokenizer. Neither proves production quality or free capacity.

Before increasing limits, verify actual prompt/completion tokens and daily neurons in Cloudflare, valid JSON, moderation of abusive and benign chat, evidence-grounded answers, six-line commentary batches, exactly three highlights, five-second timeout behavior and queue progress. Run a metered soak. If usage leaves room, trial caps of 12000, 1500, 1200 and 300 respectively for commentary, summaries, moderation and questions are starting points. They do not cap token cost. Keep the free hard stop. Missing AI must remain visibly unavailable, including HTTP 503 for unavailable moderation and Ask. No local fallback qualifies as verified hosted AI.

## Local verification

Use Docker Compose with !override support (2.24.4+), Node 22, installed client test dependencies, Chrome and an existing private local .env with only DB_PASSWORD and JWT_SECRET. From the repository root use a fresh disposable project. The test creates fans, posts predictions and reactions, and writes synthetic chat and commentary fixtures directly to its local database.

```sh
export COMPOSE_PROJECT_NAME=krikbuzz-vercel-test DB_PORT=55446
export COMPOSE_FILE=compose.yaml:compose.worker.yaml:compose.split.yaml
export DB_USER=krikbuzz DB_URL=jdbc:postgresql://db:5432/krikbuzz
export AI_PROVIDER=groq GROQ_API_KEY='' CF_AI_TOKEN='' DEMO_ADMIN_EMAIL='' DEMO_ADMIN_PASSWORD=''
docker compose up -d --build --wait --scale worker=2
node scripts/verify-split.mjs
BASE_URL=http://127.0.0.1:18083 SCORE_PROTOCOL=1 node scripts/verify-feed.mjs
(cd client && BASE_URL=http://127.0.0.1:18084 CHROME_CHANNEL=chrome npm test)
docker compose down
```

Local results on 26 December 2026

- Java 21 clean verify with isolated PostgreSQL passed 82 tests with zero skipped, including transaction rollback and six competing attempts for one slot. Chrome passed 28 tests. Production Docker build succeeded. Compose validated. The selected vercel.json properties passed the official schema. Full-schema strict meta-validation hit an unrelated draft-04 trigger definition, so the Vercel build remains a gate.
- Two workers, two web containers, one PostgreSQL. The 50-socket run targeted one web instance. Sequences 8–57 delivered 2,500/2,500, zero missing, duplicated, out of order or closed. p50 66.6 ms, p95 150.6 ms, p99 590.6 ms, max 591.9 ms, clock uncertainty ±4.85 ms. Maximum generation interval 2.653 s. No WAN, TLS proxy or hosted inference in this run.
- Cross-instance signup, login, fan denial on simulate, predictions, reactions and ordered replay passed. Committed chat and commentary fixtures reached the other replica. A rehearsal initially mixed the next game prediction target with a previous-game reaction and correctly received 409. The test now waits for a matching game. Without provider credentials, Ask and chat submission returned 503.
- With workers stopped the cursor held at 75 for six seconds. One restarted worker reached 78, then progressed to 81 with both web containers stopped. Rehearsal passed through 85 after restart.

## Ordered rollout after separate approval

1. Resolve capacity, competition eligibility, secrets and the cloud AI gate. Back up any existing database and test a restore. Keep Git integration and automatic production deployments disabled during preparation.
2. Create an isolated staging database near the worker and bom1. Use a fresh shell without local Compose overrides. Check out the same verified commit on the VM. Place private worker settings outside the repository. With approval run `docker compose --env-file /secure/worker.env -f compose.worker.yaml up -d --build --wait`. Start one worker. Inspect health, Flyway through V14 and increasing demo sequence. Stop on migration or TLS errors. Grant the web login access.
3. Create a private staging Vercel project from the repository root with Container and Fluid enabled, no framework build overrides, no SPA rewrite and no public worker. Set the web variables before the first deployment. If project import would trigger an automatic build, configure it before confirming import. Ensure PORT=8080 and SPRING_PROFILES_ACTIVE=vercel. Do not attach production data to a preview.
4. On the same HTTPS origin check GET /, /api/health, /api/matches, /api/matches/demo/balls, /api/matches/demo/leaderboard and /api/matches/demo/chat. Verify POST /api/auth/signup and /api/auth/login. With fan authentication check POST /api/matches/demo/predictions and /api/matches/demo/chat. Check POST /api/matches/demo/ask with evidence. Require real model success, no 503s and no private leaderboard fields on broadcast.
5. Verify WSS /ws?matchId=demo&since=0 with plain frames and krikbuzz.score.v1. Stay connected through two 300-second boundaries. Reconnect on a different replica from the last sealed cursor. Compare with HTTP history, rerun 50 clients, exercise cold starts, offline recovery, a worker restart, an innings boundary and a game rollover. Inspect the actual HTTPS upgrade, cookie security and origin handling.
6. Test realistic retained history before production. /balls streams a fixed snapshot in 256-row pages. Verify streaming through Vercel beyond the ordinary 4.5 MB function limit and within duration limits. A month-long since=0 replay may time out or exceed transfer budgets. Normal React visits use a recent history window and resume cursor. Never silently trim the contract. Block launch if full replay fails.
7. Cap usage and alert on CPU, memory, invocations, transfer, database CU-hours, storage, pool wait, simulator lag, AI quotas and errors. Check distributed rate limiting at the edge because in-process attempt windows are per replica. Record staging evidence and obtain production approval. Use one production database and worker, then promote the verified web revision with production-scoped variables. Keep the previous compatible image and backup. For rollback stop the new worker first, restore compatible code, and verify one ticking writer. Do not run old unsplit simulators alongside this worker or blindly reverse migrations.
