# Release runbook · approval required

This is the earlier single-host alternative. See [the deployed split runtime](VERCEL.md) and [current audit](README.md#verification). The prices and workload examples below are planning assumptions from an earlier format. For a single-host alternative, select one always-on VM close to judges. [DigitalOcean Basic](https://www.digitalocean.com/pricing/droplets) offers 2 GiB / 1 core / 50 GiB at $12 monthly. Prefer 2 cores / 4 GiB / 80 GiB at $24 for build, password hashing and JVM headroom. A [managed Render service](https://render.com/pricing) would need separate persistent Postgres and a paid non-sleeping instance. A single VM has a single failure domain. No SLA or remote performance measured.

## Inference sizing

[Retirement notice](https://developers.cloudflare.com/changelog/post/2026-11-05-planned-model-deprecations/) rules out Llama 3.2 1B. The previous local sample projected 1.506M input and 201k visible output tokens per day. This is a tokenizer estimate, excluding reasoning and retries. At 34,560 deliveries the minimum is 5,760 six-item batches. An eight-second fixed delay plus inference can use up to 10,800 polls/day. Add about 1,140 summaries (29/879 observed), 1,000 moderation and 200 questions (assumed). Plan for 8,100–13,140 calls/day before retries, 5.6–9.1 RPM on average. A slow provider risks a growing queue. Verify actual account quotas, peak traffic, billed tokens, p95 and English/Hinglish moderation before launch.

| Provider | Limits and structured output | USD per million input / output | Sample daily / 30 days |
|---|---|---|---|
| [Workers AI Gemma 4](https://developers.cloudflare.com/workers-ai/models/gemma-4-26b-a4b-it/) | JSON, [text generation](https://developers.cloudflare.com/workers-ai/platform/limits/) typically 300 RPM, verify model exceptions. [10k neurons/day](https://developers.cloudflare.com/workers-ai/platform/pricing/) included | 0.10 / 0.30 | 0.211 / 6.33 gross plus [plan](https://developers.cloudflare.com/workers/platform/pricing/) before allowances |
| [Groq GPT-OSS 20B](https://console.groq.com/docs/models) | JSON, developer 1k RPM / 250k TPM, [free](https://console.groq.com/docs/rate-limits) 10 RPM, 100/day, 8k TPM, 200k/day | 0.17 / 0.36 | 0.328 / 9.85 |
| [Gemini 3.1 Flash-Lite](https://ai.google.dev/gemini-api/docs/pricing) | structured output, [per-project limits](https://ai.google.dev/gemini-api/docs/rate-limits) in AI Studio | 0.25 / 1.50 | 0.678 / 20.34 |
| [OpenRouter](https://openrouter.ai/pricing) | free 20 RPM and 50 or 1,000/day. Paid limits, JSON support and pricing depend on route | variable | free insufficient |

Only Cloudflare and Groq adapters shipped. Trial Cloudflare first after approval. At equivalent allowances of $0.11/day and $5 base, estimate $8.03/month for AI or about $32 with the larger VM. This is a planning scenario, not a ceiling. Taxes, backup storage, DNS and overruns extra. Neither provider has been live-tested here. Set a provider spending limit. Verify JSON, timeouts, quota and real usage before enabling continuous calls. Controlled outputs constrain prose but do not prove moderation quality.

## After approval

1. Create VM with Docker Engine and Compose supporting !reset. Restrict SSH to operator IPs, expose only TCP 80/443 publicly, set DNS A record and ensure correct time. Clone the verified main revision. Copy .env.example to .env with mode 600. Generate independent random secrets per README. Set SITE_DOMAIN to the hostname only. Configure CF_ACCOUNT_ID and CF_AI_TOKEN with AI_PROVIDER=cloudflare privately or select groq with a new GROQ_API_KEY. Do not configure Apple.
2. After billing approval adjust COMMENTARY_REQUESTS_PER_DAY, SUMMARY_REQUESTS_PER_DAY, MODERATION_REQUESTS_PER_DAY and QUESTION_REQUESTS_PER_DAY to e.g. 12000, 1500, 1200, 300. Default caps total 100. Attempts consume allowances even on failure. Keep credentials out of command history.
3. Run from the checkout

```sh
export COMPOSE_FILE=compose.yaml:compose.production.yaml
docker compose config -q
docker compose up --build -d --wait
docker compose ps
docker compose exec -T db psql -U krikbuzz < scripts/ai-status.sql
```

4. Check HTTPS health, WSS upgrades, signup, replay, real AI on safe and abusive fixtures, offline reopen, persistence and the 50-client test with permission. Check logs for AI token counts and pending work daily. Monitor disk, latency and health externally. Schedule encrypted off-VM pg_dump backups and test restores on a second database. Preserve the Compose project name and volumes across rebuilds. Never use down -v. Back up before migrations and test the previous image against schema changes before rollback. Keep billing, certificates, domain and monitoring active through 31 January 2027.

## Optional Web Push

Use a dedicated P-256 VAPID key pair generated privately with a standard Web Push tool. Put the base64url uncompressed public point in VAPID_PUBLIC_KEY, the private scalar in VAPID_PRIVATE_KEY and a monitored mailto URI in VAPID_SUBJECT. Keep keys stable across restarts. Only the public key is returned by GET /api/matches/demo/alerts. Do not paste private values in support messages. Recreate the app. In a supported HTTPS browser, sign in, open the fan profile, opt in and grant permission. Close the tab, wait for a wicket, then tap the system alert and verify the exact historical game, over and seq. Unsubscribe on the same browser and verify delivery stops. Test expired endpoints and operating-system permissions separately.

The server supports the allowlisted Google, Mozilla and Apple push hosts. It uses web-push-java request preparation, AES128GCM and VAPID, a JDK HTTP client without redirect following and a bounded post-commit worker. The last sequence is claimed before sending. Expired 404/410 endpoints are removed. A crash, slow provider or overload may drop an alert. Browser subscriptions persist after sign-out. Treat the subscription table as sensitive. Local checks covered encryption and navigation, not provider or device delivery.
