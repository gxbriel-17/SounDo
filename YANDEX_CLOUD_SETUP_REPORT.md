# Yandex Cloud setup report — SounDo PRO

Status as of 2026-12-14. Repository source reviewed against `origin/master` at `fb3429d0b797d794f35c694e43f23a8b5b412957`. This is preparation only; Cloudflare production was not changed.

## Account, CLI, access

- Installed official Yandex Cloud CLI for Windows: `yc 1.53.0`, under the user profile at `yandex-cloud/bin`; no system PATH, trust settings, or external credentials were altered by installation.
- `yc init` completed through the official browser OAuth flow. The local `default` profile is active. Read-only calls to `yc iam whoami`, `yc resource-manager cloud list`, and `yc resource-manager folder list` succeeded.
- Existing cloud: `cloud-drizzle-592` (`b1gisrt39j0ml7jhopk7`); existing folder: `default` (`b1gm377q21i8m4ukebi0`). The signed-in principal has `resource-manager.clouds.owner` on this cloud. No new cloud or folder was created; the temporary `cloud-cirrus-392` text on the initial page was never submitted.
- Billing account `account-steppe-1983` exists in the owner’s organization. The supplied Billing screenshot shows a 4,000 ₽ grant through 2027-02-12 and zero balance/consumption. The Cloud Console dashboard for `cloud-drizzle-592` currently says “Платёжный аккаунт не привязан”. Thus, the account exists but is not linked to this cloud. Linking it would enable PAYG exposure and was not done.
- The CLI’s current `billing` command group did not expose account inventory (`yc billing v1 account list` is not a valid command). Billing-link state was read from the live console, not inferred from that failed command.
- Read-only inventory in `default`: no Cloud Functions, YDB databases, or API Gateways. Cloud Logging is not a safe assumed target for a new customer: Yandex says new connections have been disabled since 2026-10-22; use Monium if logs are required.
- Created service account `soundo-deployer` (`ajem5d793778qdhe6mrp`) in the existing folder. At folder scope it has `functions.editor` and `ydb.editor`; `functions.editor` already includes API Gateway management, so no duplicate `api-gateway.editor` grant was added. The owner account received `iam.serviceAccounts.tokenCreator` on this service account only. CLI impersonation was verified with `yc --impersonate-service-account-id … iam whoami`; it returned the service-account identity. No static/API key was generated. These deployment roles can create or manage billable Functions/YDB resources, but no workload was created.
- No runtime service account, Lockbox secret, or log-writer permission was created. Runtime access must use a distinct identity: only the eventual function identity should receive database access and the minimum secret/log roles. If Monium Logs are enabled later, use `monium.logs.writer` on that runtime identity, not the deployer’s broader `monium.editor`.

## Cost and the 0 ₽ constraint

Free tier is a monthly allowance, not a spend cap. Exceeding it is billed automatically. Yandex budgets only send notifications; reaching a threshold does not stop resources. The free limits are shared by all resources linked to the billing account, not reserved for SounDo.

| Service | Monthly no-charge amount | Cost after allowance / notes |
| --- | --- | --- |
| Cloud Functions | 1,000,000 invocations and 10 GB·h | 18.97 ₽ per extra million invocations + 6.48 ₽/GB·h. Runtime memory and duration determine when the compute allowance is crossed. |
| API Gateway | 100,000 HTTPS requests | 142.30 ₽ per extra million requests, plus any billable egress. Not needed for a public function HTTPS URL in the first prototype. |
| YDB Serverless | 1,000,000 RU, 1 GB-month storage, two automatic full backups for the last two days | Extra RU: 24.64 ₽/million. Additional storage, restore/backup operations, and external egress can cost. RU/request must be measured on the actual YQL workload. |
| Monium Logs | No guaranteed free log-ingestion allowance was found in the current price page | 4.40 ₽/GB written. Reading logs and automatically collected Yandex Cloud resource metrics are free; custom metric ingestion/alerts may be billed. Keep logs minimal and exclude payment secrets/tokens. |
| Lockbox | No free allowance listed | 0.0274 ₽ per stored secret-version-hour (about 19.73 ₽/month per version using 720 hours) and 3.79 ₽ per 10,000 `get` operations. The function integration is Preview. |
| Egress | First 100 GB/month from Yandex Cloud | Above free traffic amount is billed by region/service. Avoid NAT Gateway and public IP resources. |

Normalized request planning (not a usage forecast): assume 10 HTTP calls per active user per month, one function invocation per request, and an illustrative (unmeasured) 256 MiB × 200 ms execution. The scenarios are:

| Users | Requests/invocations | Function execution estimate | API Gateway requests | Call-based free allowance |
| ---: | ---: | ---: | ---: | --- |
| 100 | 1,000 | 0.014 GB·h | 1,000 | Within the published function and gateway request quotas |
| 1,000 | 10,000 | 0.139 GB·h | 10,000 | Within the published function and gateway request quotas |
| 10,000 | 100,000 | 1.389 GB·h | 100,000 | At the gateway request allowance; within the function request/compute allowances under these assumptions |

This is not a zero-cost guarantee: YDB RU/query, index/storage growth and shared-account usage are unknown until measured. One Lockbox secret version alone is about 19.73 ₽/month at the current rate, before `get` operations; Monium log ingestion starts at 4.40 ₽/GB. Those costs make the secure default path non-zero if those services are used. A real cost cannot be guaranteed to be 0 ₽. A budget cannot enforce a hard stop. The 4,000 ₽ promotional grant may offset usage temporarily; it does not cap consumption or establish 0 ₽/month.

**Decision:** no paid workload resources, billing link, secrets, database, function, gateway, public endpoint, or payment operation has been created. The only cloud write was the explicitly requested IAM-only deployer identity and scoped role bindings. Continue only after a concrete spending policy is agreed; the current 0 ₽ requirement cannot be guaranteed by Yandex Cloud’s quotas or budget alerts. This does not prevent local code/schema preparation.

## Existing backend map

`backend-pro-worker/src/index.ts` is the payment API. Routes: `GET /health`, `POST /v1/orders`, `POST /v1/restore`, `GET /v1/orders/:id`, `POST /v1/orders/:id/payment`, and `POST /v1/yookassa/webhook`. It uses D1 and YooKassa; no KV binding is used by the inspected implementation.

Current protections to preserve:

- Price/SKU are server constants; payment requires a server-side YooKassa token and private key.
- Payment attempts persist an idempotence key and the SHA-256 of the token; uncertain failures keep the same order/key.
- YooKassa webhook bodies are treated as hints; payment/refund state is fetched again from YooKassa before entitlement changes.
- Successful payment is checked against product, order, price/currency/environment, and refunds before signing a license.
- Recovery/order access uses hashed high-entropy credentials and rate limits; request bodies/secrets are excluded from logs.

## Migration design notes

| Cloudflare | Yandex candidate | Required adaptation |
| --- | --- | --- |
| Worker | Cloud Functions Node.js 22 HTTPS handler | Adapt event shape and response envelope; map method/path/query/headers/body safely. A function HTTPS hostname can be used directly; API Gateway is optional. |
| D1/SQLite | YDB Serverless row tables using YQL | Not drop-in SQL compatibility. Convert SQLite types/DDL and parameter/query handling to YQL and the YDB Node.js SDK. |
| Worker secrets | Lockbox references injected as function environment variables | Better secret boundary, but currently billed and Preview. Do not place YooKassa credentials in Android or commit them. |
| D1 batch | YDB serializable transaction | Use a transaction for paired order/attempt state updates; test retries and ambiguous failures. |
| D1 uniqueness | YDB primary/unique synchronous indexes | Map unique recovery hash, idempotence key and payment ID to unique constraints/indexes. YDB global unique synchronous index is supported. |
| Partial unique index `pro_one_active_attempt_per_order` | No direct partial-index equivalent established | Redesign as an explicit active-attempt/claim row keyed by order ID, transactionally maintained; test concurrent create/retry and recovery. |
| D1 request limits | YDB table keyed by bucket | Replace SQLite `INSERT ... ON CONFLICT ... RETURNING` with YQL transaction/upsert/conditional logic and test atomic rate limiting. |
| Cloudflare webhook | Keep direct YooKassa webhook URL on Cloudflare until migration acceptance | Do not switch webhook, Worker URL, production Android URL, D1, or secrets in preparation phase. |

The D1 schema is `backend-pro-worker/migrations/0001_initial.sql`. It uses `TEXT`, `INTEGER`, `CHECK`, `REFERENCES`, `UNIQUE`, composite indexes, one partial unique index, `INSERT ... ON CONFLICT ... RETURNING`, and D1 `batch()`. These require a designed YQL schema/transaction layer; a mechanical DDL translation is unsafe. Existing D1 data has not been exported or copied.

## Local tooling and next steps

- Installed and exercised: official `yc` CLI; Node.js and npm are present.
- Not installed yet: YDB query CLI / Node SDK, Functions local runner, Terraform, Yandex Skills or MCP. They are not needed for read-only inventory and should be added when implementing a local, testable YDB adapter; no Yandex-specific skill/MCP is currently available from the active client inventory.
- Read-only repeatable inventory: `tools/yandex-cloud/check-soundo-yc.ps1`.
- Next: establish whether the existing account can be linked to this cloud without breaking the project’s spending constraint; inspect billing’s enforcement/notification settings; decide whether any bounded non-zero cost is acceptable. Then prepare a local YQL schema and adapter tests, create only isolated test resources within explicit cost limits, verify DNS/TCP/TLS/HTTPS from an Android device, and keep production Cloudflare as the rollback target.
- No mobile device was queried in this preparation pass. No test order, real payment, webhook reconfiguration, production deployment, or D1 migration was performed.

## Official references checked

- [Free tier and shared billing-account quotas](https://yandex.cloud/ru/docs/billing/concepts/serverless-free-tier)
- [Cloud Functions pricing](https://yandex.cloud/ru/docs/functions/pricing)
- [HTTPS function invocation](https://yandex.cloud/ru/docs/functions/operations/function/function-invoke)
- [YDB Serverless pricing](https://yandex.cloud/ru/docs/ydb/pricing/serverless)
- [YDB data operations](https://yandex.cloud/en/docs/ydb/operations/crud)
- [YDB unique secondary indexes](https://ydb.tech/docs/en/yql/reference/syntax/create_table/secondary_index)
- [API Gateway pricing](https://yandex.cloud/ru/docs/api-gateway/pricing)
- [Budget alerts do not stop resource use](https://yandex.cloud/en/docs/billing/concepts/budget)
- [Monium pricing](https://yandex.cloud/ru/docs/monium/pricing)
- [Cloud Logging migration/deprecation for new customers](https://yandex.cloud/ru/docs/logging/migration-to-monium)
- [Lockbox pricing](https://yandex.cloud/ru/docs/lockbox/pricing)
- [Passing Lockbox secrets to functions](https://yandex.cloud/ru/docs/functions/operations/function/lockbox-secret-transmit)
- [Yandex CLI installation](https://yandex.cloud/ru/docs/cli/operations/install-cli)
