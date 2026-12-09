import { hasFullSuccessfulRefund, PRO_CURRENCY, PRO_PRICE_VALUE, PRO_PRODUCT_ID, qualifiesForPro } from "./payment-validation";
import { signProLicense } from "./license";

export interface Env {
  DB: D1Database;
  YOOKASSA_SHOP_ID: string;
  YOOKASSA_SECRET_KEY: string;
  PRO_LICENSE_PRIVATE_KEY_PKCS8: string;
  PRO_LICENSE_KEY_ID: string;
  YOOKASSA_EXPECT_TEST?: string;
  MANUAL_RECEIPTS_CONFIRMED?: string;
  YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED?: string;
  PAYMENTS_ENABLED?: string;
}

const PRICE = PRO_PRICE_VALUE;
const CURRENCY = PRO_CURRENCY;
const SKU = PRO_PRODUCT_ID;
const MAX_BODY_BYTES = 16_384;
const utf8 = new TextEncoder();

type OrderRow = {
  id: string;
  access_token_sha256: string;
  recovery_code_sha256: string;
  status: string;
};
type AttemptRow = {
  id: string;
  order_id: string;
  idempotence_key: string;
  payment_token_sha256: string | null;
  payment_id: string | null;
  status: string;
  is_test: number | null;
};

type YooPayment = {
  id: string;
  status: "pending" | "waiting_for_capture" | "succeeded" | "canceled";
  paid: boolean;
  test: boolean;
  amount: { value: string; currency: string };
  confirmation?: { type?: string; confirmation_url?: string };
  payment_method?: { type?: string };
  metadata?: Record<string, string>;
};

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      const url = new URL(request.url);
      if (request.method === "GET" && url.pathname === "/health") {
        return json({ ok: true, checkoutEnabled: env.PAYMENTS_ENABLED === "true" });
      }
      if (request.method === "POST" && url.pathname === "/v1/yookassa/webhook") {
        if (!await allowRequest(request, env, "yookassa-webhook", 120, 5 * 60_000)) {
          return json({ error: "rate_limited" }, 429);
        }
        return await yookassaWebhook(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/orders") {
        if (!await allowRequest(request, env, "create-order", 5, 5 * 60_000)) {
          return json({ error: "rate_limited" }, 429);
        }
        return await createOrder(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/restore") {
        if (!await allowRequest(request, env, "restore", 10, 15 * 60_000)) {
          return json({ error: "rate_limited" }, 429);
        }
        return await restore(request, env);
      }
      const match = url.pathname.match(/^\/v1\/orders\/([0-9a-f-]{36})(?:\/(payment))?$/i);
      if (match) {
        if (!await allowRequest(request, env, `order-access:${match[1]}`, 120, 5 * 60_000)) {
          return json({ error: "rate_limited" }, 429);
        }
        const order = await authorizedOrder(request, env, match[1]);
        if (!order) return json({ error: "order_not_found" }, 404);
        if (request.method === "POST" && match[2] === "payment") {
          if (!await allowRequest(request, env, `payment:${order.id}`, 5, 15 * 60_000)) {
            return json({ error: "rate_limited" }, 429);
          }
          return await createPayment(request, env, order);
        }
        if (request.method === "GET" && !match[2]) return await orderStatus(env, order);
      }
      return json({ error: "not_found" }, 404);
    } catch (error) {
      // Do not log request bodies, payment tokens, recovery codes, or YooKassa auth data.
      console.error("pro_payment_request_failed", error instanceof Error ? error.name : "unknown");
      return json({ error: "temporarily_unavailable" }, 503);
    }
  },
};

async function createOrder(request: Request, env: Env): Promise<Response> {
  const body = await readBody(request);
  const recoveryCode = typeof body.recoveryCode === "string" ? body.recoveryCode : "";
  if (!/^[A-Z2-7]{32,64}$/.test(recoveryCode)) return json({ error: "invalid_recovery_code" }, 400);
  const recoveryHash = await sha256(recoveryCode);
  const existing = await env.DB.prepare("SELECT * FROM pro_orders WHERE recovery_code_sha256 = ?")
    .bind(recoveryHash).first<OrderRow>();
  if (existing) {
    const accessToken = randomToken(32);
    await env.DB.prepare("UPDATE pro_orders SET access_token_sha256 = ?, updated_at = ? WHERE id = ?")
      .bind(await sha256(accessToken), Date.now(), existing.id).run();
    const current = await getOrder(env, existing.id);
    return json({ ...(current ? await orderStatusData(env, current) : { status: "ready" }), orderId: existing.id, accessToken });
  }
  const id = crypto.randomUUID();
  const accessToken = randomToken(32);
  const now = Date.now();
  await env.DB.prepare(`INSERT INTO pro_orders
    (id, access_token_sha256, recovery_code_sha256, status, created_at, updated_at)
    VALUES (?, ?, ?, 'ready', ?, ?)`)
    .bind(id, await sha256(accessToken), recoveryHash, now, now).run();
  return json({ orderId: id, accessToken, status: "ready" }, 201);
}

async function createPayment(request: Request, env: Env, order: OrderRow): Promise<Response> {
  if (
    env.PAYMENTS_ENABLED !== "true" ||
    (env.YOOKASSA_EXPECT_TEST !== "true" && env.MANUAL_RECEIPTS_CONFIRMED !== "true") ||
    env.YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED !== "true" ||
    !env.YOOKASSA_SHOP_ID ||
    !env.YOOKASSA_SECRET_KEY ||
    !env.PRO_LICENSE_PRIVATE_KEY_PKCS8 ||
    !env.PRO_LICENSE_KEY_ID
  ) return json({ error: "checkout_not_enabled" }, 503);
  const body = await readBody(request);
  const token = typeof body.paymentToken === "string" ? body.paymentToken : "";
  if (token.length < 20 || token.length > 4096) return json({ error: "invalid_payment_token" }, 400);
  if (order.status === "succeeded" || order.status === "refunded") return await orderStatus(env, order);
  let attempt = await latestAttempt(env, order.id);
  if (attempt?.status === "pending" && attempt.payment_id) return await orderStatus(env, order, attempt);
  if (attempt?.status === "succeeded" || attempt?.status === "refunded") return await orderStatus(env, order, attempt);
  if (!attempt || attempt.status === "canceled") {
    const now = Date.now();
    attempt = {
      id: crypto.randomUUID(), order_id: order.id, idempotence_key: crypto.randomUUID(),
      payment_token_sha256: null, payment_id: null, status: "creating", is_test: null,
    };
    await env.DB.prepare(`INSERT INTO pro_payment_attempts
      (id, order_id, idempotence_key, payment_token_sha256, status, created_at, updated_at)
      VALUES (?, ?, ?, NULL, 'creating', ?, ?)`)
      .bind(attempt.id, order.id, attempt.idempotence_key, now, now).run();
    await env.DB.prepare("UPDATE pro_orders SET status='pending', updated_at=? WHERE id=?").bind(now, order.id).run();
  }
  if (!attempt) return json({ error: "payment_attempt_unavailable" }, 503);
  const tokenHash = await sha256(token);
  if (attempt.payment_token_sha256 && !constantTimeEqual(attempt.payment_token_sha256, tokenHash)) {
    return json({ error: "payment_attempt_uncertain", retrySameTokenOnly: true }, 409);
  }
  if (!attempt.payment_token_sha256) {
    await env.DB.prepare("UPDATE pro_payment_attempts SET payment_token_sha256=?, updated_at=? WHERE id=? AND payment_token_sha256 IS NULL")
      .bind(tokenHash, Date.now(), attempt.id).run();
    attempt = await latestAttempt(env, order.id);
    if (!attempt || !attempt.payment_token_sha256 || !constantTimeEqual(attempt.payment_token_sha256, tokenHash)) {
      return json({ error: "payment_attempt_uncertain", retrySameTokenOnly: true }, 409);
    }
  }
  const payload: Record<string, unknown> = {
    payment_token: token,
    amount: { value: PRICE, currency: CURRENCY },
    capture: true,
    save_payment_method: false,
    description: "СаунДо PRO — бессрочное отключение рекламы",
    metadata: { product_id: SKU, order_id: order.id },
  };
  const response = await ykFetch(env, "/v3/payments", {
    method: "POST",
    headers: { "Idempotence-Key": attempt.idempotence_key },
    body: JSON.stringify(payload),
  });
  if (!response.ok) {
    // Keep 'creating' after an uncertain failure. The same idempotency key is used
    // for the next attempt; a new order is never silently created here.
    return json({ error: "payment_creation_failed", retrySameOrder: true }, 502);
  }
  const payment = await response.json() as YooPayment;
  if (!payment.id || payment.metadata?.order_id !== order.id || payment.metadata?.product_id !== SKU) {
    return json({ error: "payment_order_mismatch" }, 502);
  }
  await env.DB.prepare("UPDATE pro_payment_attempts SET payment_id=?, status=?, is_test=?, updated_at=? WHERE id=?")
    .bind(payment.id, payment.status, payment.test ? 1 : 0, Date.now(), attempt.id).run();
  const nextStatus = payment.status === "succeeded" && payment.paid ? "succeeded" : payment.status === "canceled" ? "canceled" : "pending";
  await env.DB.prepare("UPDATE pro_orders SET status=?, updated_at=? WHERE id=?")
    .bind(nextStatus, Date.now(), order.id).run();
  const refreshed = await getOrder(env, order.id);
  const refreshedAttempt = await latestAttempt(env, order.id);
  return refreshed && refreshedAttempt ? await orderStatus(env, refreshed, refreshedAttempt, payment) : json({ error: "order_not_found" }, 404);
}

async function orderStatus(env: Env, order: OrderRow, attempt?: AttemptRow, knownPayment?: YooPayment): Promise<Response> {
  return json(await orderStatusData(env, order, attempt, knownPayment));
}

async function orderStatusData(env: Env, order: OrderRow, attempt?: AttemptRow, knownPayment?: YooPayment): Promise<Record<string, unknown>> {
  const currentAttempt = attempt ?? await latestAttempt(env, order.id);
  if (!currentAttempt?.payment_id) return { orderId: order.id, status: currentAttempt?.status === "creating" ? "pending" : order.status };
  const payment = knownPayment ?? await getYooPayment(env, currentAttempt.payment_id);
  if (payment.metadata?.order_id !== order.id || payment.metadata?.product_id !== SKU) {
    throw new Error("payment_order_mismatch");
  }
  const expectedTest = env.YOOKASSA_EXPECT_TEST === "true";
  if (qualifiesForPro(payment, order.id, expectedTest)) {
    if (await hasSuccessfulRefund(env, payment.id)) {
      await env.DB.batch([
        env.DB.prepare("UPDATE pro_payment_attempts SET status='refunded', updated_at=? WHERE id=?").bind(Date.now(), currentAttempt.id),
        env.DB.prepare("UPDATE pro_orders SET status='refunded', updated_at=? WHERE id=?").bind(Date.now(), order.id),
      ]);
      return { orderId: order.id, status: "refunded" };
    }
    await env.DB.batch([
      env.DB.prepare("UPDATE pro_payment_attempts SET status='succeeded', is_test=?, updated_at=? WHERE id=?").bind(payment.test ? 1 : 0, Date.now(), currentAttempt.id),
      env.DB.prepare("UPDATE pro_orders SET status='succeeded', updated_at=? WHERE id=?").bind(Date.now(), order.id),
    ]);
    return { orderId: order.id, status: "succeeded", license: await issueLicense(env, order, payment) };
  }
  const status = payment.status === "canceled" ? "canceled" : "pending";
  await env.DB.batch([
    env.DB.prepare("UPDATE pro_payment_attempts SET status=?, is_test=?, updated_at=? WHERE id=?").bind(status, payment.test ? 1 : 0, Date.now(), currentAttempt.id),
    env.DB.prepare("UPDATE pro_orders SET status=?, updated_at=? WHERE id=?").bind(status, Date.now(), order.id),
  ]);
  return {
    orderId: order.id,
    status,
    confirmationUrl: payment.confirmation?.confirmation_url ?? null,
    paymentMethodType: payment.payment_method?.type ?? null,
  };
}

async function restore(request: Request, env: Env): Promise<Response> {
  const body = await readBody(request);
  const code = typeof body.recoveryCode === "string" ? body.recoveryCode.trim().toUpperCase() : "";
  if (!/^[A-Z2-7]{32,64}$/.test(code)) return json({ error: "purchase_not_found" }, 404);
  const row = await env.DB.prepare("SELECT * FROM pro_orders WHERE recovery_code_sha256 = ?")
    .bind(await sha256(code)).first<OrderRow>();
  if (!row) return json({ error: "purchase_not_found" }, 404);
  // Always re-fetch YooKassa state and refunds before issuing/restoring a license.
  return await orderStatus(env, row);
}

/** Treat YooKassa notifications only as hints. Always re-fetch the payment before updating D1. */
async function yookassaWebhook(request: Request, env: Env): Promise<Response> {
  const body = await readBody(request);
  if (body.type !== "notification" || typeof body.event !== "string" ||
      !body.object || typeof body.object !== "object" || Array.isArray(body.object)) {
    return json({ error: "invalid_notification" }, 400);
  }
  const event = body.event;
  const object = body.object as Record<string, unknown>;
  if (!new Set(["payment.waiting_for_capture", "payment.succeeded", "payment.canceled", "refund.succeeded"]).has(event)) {
    return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });
  }
  const paymentId = event === "refund.succeeded" ? object.payment_id : object.id;
  if (typeof paymentId !== "string" || !/^[0-9a-f-]{36}$/i.test(paymentId)) {
    return json({ error: "invalid_notification" }, 400);
  }
  const payment = await getYooPayment(env, paymentId);
  const orderId = payment.metadata?.order_id;
  if (payment.id !== paymentId || !orderId || payment.metadata?.product_id !== SKU) {
    return json({ error: "notification_mismatch" }, 400);
  }
  const order = await getOrder(env, orderId);
  if (!order) return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });

  let attempt = await env.DB.prepare("SELECT * FROM pro_payment_attempts WHERE payment_id = ?")
    .bind(paymentId).first<AttemptRow>();
  if (!attempt) {
    // A very fast payment can notify us before the create-payment request stores its ID.
    // Recover only the in-flight attempt for the order from the verified YooKassa object.
    const latest = await latestAttempt(env, order.id);
    if (!latest || latest.payment_id || !latest.payment_token_sha256 || !["creating", "pending"].includes(latest.status)) {
      return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });
    }
    await env.DB.prepare("UPDATE pro_payment_attempts SET payment_id = ?, updated_at = ? WHERE id = ? AND payment_id IS NULL")
      .bind(paymentId, Date.now(), latest.id).run();
    attempt = await env.DB.prepare("SELECT * FROM pro_payment_attempts WHERE payment_id = ?")
      .bind(paymentId).first<AttemptRow>();
  }
  if (!attempt || attempt.order_id !== order.id) {
    return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });
  }
  await orderStatusData(env, order);
  return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });
}

async function authorizedOrder(request: Request, env: Env, id: string): Promise<OrderRow | null> {
  const access = request.headers.get("X-Order-Access") ?? "";
  if (access.length < 32 || access.length > 128) return null;
  const row = await getOrder(env, id);
  if (!row || !constantTimeEqual(await sha256(access), row.access_token_sha256)) return null;
  return row;
}

async function getOrder(env: Env, id: string): Promise<OrderRow | null> {
  return await env.DB.prepare("SELECT * FROM pro_orders WHERE id = ?").bind(id).first<OrderRow>();
}

async function allowRequest(
  request: Request,
  env: Env,
  action: string,
  limit: number,
  windowMs: number,
): Promise<boolean> {
  const now = Date.now();
  const address = request.headers.get("CF-Connecting-IP") ?? "unknown";
  const hmacKey = await crypto.subtle.importKey(
    "raw",
    utf8.encode(env.PRO_LICENSE_PRIVATE_KEY_PKCS8 || "soundo-pro-unconfigured"),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const bucketKey = base64Url(new Uint8Array(await crypto.subtle.sign("HMAC", hmacKey, utf8.encode(`${action}\u0000${address}`))));
  await env.DB.prepare("DELETE FROM pro_request_limits WHERE window_ends_at <= ?").bind(now).run();
  const result = await env.DB.prepare(`
    INSERT INTO pro_request_limits (bucket_key, request_count, window_ends_at) VALUES (?, 1, ?)
    ON CONFLICT(bucket_key) DO UPDATE SET
      request_count = CASE WHEN window_ends_at <= ? THEN 1 ELSE request_count + 1 END,
      window_ends_at = CASE WHEN window_ends_at <= ? THEN ? ELSE window_ends_at END
    WHERE window_ends_at <= ? OR request_count < ?
    RETURNING request_count
  `).bind(bucketKey, now + windowMs, now, now, now + windowMs, now, limit).first<{ request_count: number }>();
  return result !== null;
}

async function latestAttempt(env: Env, orderId: string): Promise<AttemptRow | null> {
  return await env.DB.prepare("SELECT * FROM pro_payment_attempts WHERE order_id = ? ORDER BY created_at DESC LIMIT 1")
    .bind(orderId).first<AttemptRow>();
}

async function getYooPayment(env: Env, id: string): Promise<YooPayment> {
  const response = await ykFetch(env, `/v3/payments/${encodeURIComponent(id)}`, { method: "GET" });
  if (!response.ok) throw new Error("yookassa_status_unavailable");
  return await response.json() as YooPayment;
}

async function hasSuccessfulRefund(env: Env, paymentId: string): Promise<boolean> {
  const response = await ykFetch(env, `/v3/refunds?payment_id=${encodeURIComponent(paymentId)}`, { method: "GET" });
  if (!response.ok) throw new Error("yookassa_refund_status_unavailable");
  const result = await response.json() as { items?: Array<{ status?: string; payment_id?: string; amount?: { value?: string; currency?: string } }> };
  return hasFullSuccessfulRefund(result.items ?? [], paymentId, { value: PRICE, currency: CURRENCY });
}

async function ykFetch(env: Env, path: string, init: RequestInit): Promise<Response> {
  const auth = btoa(`${env.YOOKASSA_SHOP_ID}:${env.YOOKASSA_SECRET_KEY}`);
  return await fetch(`https://api.yookassa.ru${path}`, {
    ...init,
    headers: {
      Authorization: `Basic ${auth}`,
      "Content-Type": "application/json",
      "Accept": "application/json",
      ...(init.headers ?? {}),
    },
  });
}

async function issueLicense(env: Env, order: OrderRow, payment: YooPayment): Promise<string> {
  return await signProLicense({
    iss: "soundo-pro",
    aud: "com.gxbriel.soundo",
    sku: SKU,
    orderId: order.id,
    paymentId: payment.id,
    status: "succeeded",
    paid: true,
    amount: PRO_PRICE_VALUE,
    currency: PRO_CURRENCY,
    issuedAt: Math.floor(Date.now() / 1000),
    test: payment.test,
  }, env.PRO_LICENSE_PRIVATE_KEY_PKCS8, env.PRO_LICENSE_KEY_ID);
}

async function readBody(request: Request): Promise<Record<string, unknown>> {
  if (!request.headers.get("content-type")?.toLowerCase().includes("application/json")) throw new Error("content_type_required");
  const text = await request.text();
  if (utf8.encode(text).byteLength > MAX_BODY_BYTES) throw new Error("request_too_large");
  const body = JSON.parse(text) as unknown;
  if (!body || typeof body !== "object" || Array.isArray(body)) throw new Error("invalid_body");
  return body as Record<string, unknown>;
}

function randomToken(byteCount: number): string {
  const data = crypto.getRandomValues(new Uint8Array(byteCount));
  return base64Url(data);
}
async function sha256(value: string): Promise<string> {
  return base64Url(new Uint8Array(await crypto.subtle.digest("SHA-256", utf8.encode(value))));
}
function constantTimeEqual(a: string, b: string): boolean {
  const aa = utf8.encode(a); const bb = utf8.encode(b);
  let diff = aa.length ^ bb.length;
  for (let i = 0; i < Math.max(aa.length, bb.length); i++) diff |= (aa[i] ?? 0) ^ (bb[i] ?? 0);
  return diff === 0;
}
function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" },
  });
}
