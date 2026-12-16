import crypto from "node:crypto";
import { hasFullSuccessfulRefund, PRO_CURRENCY, PRO_PRICE_VALUE, PRO_PRODUCT_ID, qualifiesForPro } from "./payment-validation.mjs";
import { signProLicense } from "./license.mjs";
import { YdbProStore } from "./ydb-store.mjs";

const MAX_BODY_BYTES = 16_384;
const ORDER_PATH_RE = /^\/v1\/orders\/([0-9a-f-]{36})(?:\/(payment))?$/i;
const YK_IDEMPOTENCY_WINDOW_MS = 24 * 60 * 60_000;
const YK_REQUEST_TIMEOUT_MS = 9_000;
const YK_ERROR_CODES = new Set([
  "invalid_request",
  "invalid_credentials",
  "forbidden",
  "not_found",
  "too_many_requests",
]);
const YK_ERROR_PARAMETERS = new Set([
  "payment_token",
  "amount",
  "currency",
  "capture",
  "save_payment_method",
  "description",
  "metadata",
  "Idempotence-Key",
  "Content-Type",
]);

let defaultStore = null;

function getDefaultStore() {
  if (!defaultStore) {
    defaultStore = new YdbProStore({
      endpoint: process.env.YDB_ENDPOINT || "",
      database: process.env.YDB_DATABASE || "",
    });
  }
  return defaultStore;
}

export function createApp({ store, env = process.env, fetchImpl = globalThis.fetch } = {}) {
  const activeStore = store || getDefaultStore();

  return async function handleHttpEvent(event, context) {
    try {
      activeStore.setContextToken?.(context?.token?.access_token);
      const method = String(event?.httpMethod || "GET").toUpperCase();
      if (method !== "GET" && method !== "POST") {
        return json({ error: "method_not_allowed" }, 405);
      }
      const rawUrl = String(event?.url || event?.path || "/");
      const url = new URL(rawUrl.startsWith("http") ? rawUrl : `https://yc.local${rawUrl}`);
      const routeOverride = event?.queryStringParameters?.route;
      const pathname = typeof routeOverride === "string" && routeOverride.startsWith("/") ? routeOverride : url.pathname;
      const headers = normalizeHeaders(event?.headers);
      const clientIp = extractClientIp(event, headers);

      if (method === "GET" && pathname === "/payment/return") {
        return {
          statusCode: 200,
          headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store", "Content-Security-Policy": "default-src 'none'" },
          body: "<!doctype html><html lang=ru><meta charset=utf-8><meta name=viewport content='width=device-width, initial-scale=1'><title>SounDo</title><p>&#1042;&#1077;&#1088;&#1085;&#1080;&#1090;&#1077;&#1089;&#1100; &#1074; SounDo &#1076;&#1083;&#1103; &#1087;&#1088;&#1086;&#1074;&#1077;&#1088;&#1082;&#1080; &#1086;&#1087;&#1083;&#1072;&#1090;&#1099;.</p><p><a href='soundo-pro://return'>&#1042;&#1077;&#1088;&#1085;&#1091;&#1090;&#1100;&#1089;&#1103; &#1074; SounDo</a></p></html>",
        };
      }

      if (method === "GET" && pathname === "/health") {
        return json({ ok: true, checkoutEnabled: env.PAYMENTS_ENABLED === "true", checkoutFlow: "smart", runtime: "yandex-cloud-functions" });
      }

      if (method === "POST" && pathname === "/v1/yookassa/webhook") {
        if (!(await allowRequest(activeStore, env, clientIp, "yookassa-webhook", 120, 5 * 60_000))) {
          return json({ error: "rate_limited" }, 429);
        }
        return await yookassaWebhook(event, headers, activeStore, env, fetchImpl);
      }

      if (method === "POST" && pathname === "/v1/orders") {
        if (!(await allowRequest(activeStore, env, clientIp, "create-order", 5, 5 * 60_000))) {
          return json({ error: "rate_limited" }, 429);
        }
        return await createOrder(event, headers, activeStore, env, fetchImpl);
      }

      if (method === "POST" && pathname === "/v1/restore") {
        if (!(await allowRequest(activeStore, env, clientIp, "restore", 10, 15 * 60_000))) {
          return json({ error: "rate_limited" }, 429);
        }
        return await restore(event, headers, activeStore, env, fetchImpl);
      }

      const match = pathname.match(ORDER_PATH_RE);
      if (method === "POST" && match?.[2] === "payment") logPaymentStage("payment_route_entered", context);
      if (match) {
        if (!(await allowRequest(activeStore, env, clientIp, `order-access:${match[1]}`, 120, 5 * 60_000))) {
          return json({ error: "rate_limited" }, 429);
        }
        const order = await authorizedOrder(headers, activeStore, match[1]);
        if (!order) return json({ error: "order_not_found" }, 404);
        if (method === "POST" && match[2] === "payment") {
          if (!(await allowRequest(activeStore, env, clientIp, `payment:${order.id}`, 5, 15 * 60_000))) {
            return json({ error: "rate_limited" }, 429);
          }
          return await createPayment(event, headers, activeStore, env, fetchImpl, order, context);
        }
        if (method === "GET" && !match[2]) {
          return await orderStatus(activeStore, env, fetchImpl, order);
        }
      }

      return json({ error: "not_found" }, 404);
    } catch (error) {
      if (error?.statusCode && error.statusCode < 500) {
        return json({ error: error.message || "bad_request" }, error.statusCode);
      }
      // Do not log request bodies, payment tokens, recovery codes, or YooKassa auth data.
      console.error("pro_payment_request_failed", error instanceof Error ? error.name : "unknown");
      return json({ error: "temporarily_unavailable" }, 503);
    }
  };
}

export const handler = createApp();

async function createOrder(event, headers, store, env, fetchImpl) {
  const body = readBody(event, headers);
  const recoveryCode = typeof body.recoveryCode === "string" ? body.recoveryCode : "";
  if (!/^[A-Z2-7]{32,64}$/.test(recoveryCode)) return json({ error: "invalid_recovery_code" }, 400);
  const recoveryHash = sha256Base64Url(recoveryCode);
  const existing = await store.getOrderByRecoveryHash(recoveryHash);
  if (existing) {
    const accessToken = randomToken(32);
    await store.rotateOrderAccess(existing.id, sha256Base64Url(accessToken));
    const refreshed = await store.getOrderById(existing.id);
    return json({ ...(refreshed ? await orderStatusData(store, env, fetchImpl, refreshed) : { status: "ready" }), orderId: existing.id, accessToken });
  }
  const id = crypto.randomUUID();
  const accessToken = randomToken(32);
  await store.createOrder({
    id,
    accessTokenSha256: sha256Base64Url(accessToken),
    recoveryCodeSha256: recoveryHash,
  });
  return json({ orderId: id, accessToken, status: "ready", checkoutFlow: "smart" }, 201);
}

async function createPayment(event, headers, store, env, fetchImpl, order, context) {
  const stagingGateEnabled = env.STAGING_CHECKOUT_ENABLED === "true" && env.PAYMENTS_ENABLED !== "true";
  const stagingToken = env.STAGING_CHECKOUT_TOKEN || "";
  const stagingExpiresAt = Date.parse(env.STAGING_CHECKOUT_EXPIRES_AT || "");
  const stagingAuthorized = stagingGateEnabled && stagingToken.length >= 32 &&
    Number.isFinite(stagingExpiresAt) && stagingExpiresAt > Date.now() &&
    constantTimeEqual(headers["x-staging-checkout-key"] || "", stagingToken);
  const body = readBody(event, headers);
  const smartPayment = body.smartPayment === true;
  if (
    (env.PAYMENTS_ENABLED !== "true" && !stagingAuthorized) ||
    (env.YOOKASSA_EXPECT_TEST !== "true" && env.MANUAL_RECEIPTS_CONFIRMED !== "true") ||
    (!smartPayment && env.YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED !== "true") ||
    (smartPayment && !isHttpsUrl(env.SMART_PAYMENT_RETURN_URL)) ||
    !env.YOOKASSA_SHOP_ID ||
    !env.YOOKASSA_SECRET_KEY ||
    !env.PRO_LICENSE_PRIVATE_KEY_PKCS8 ||
    !env.PRO_LICENSE_KEY_ID
  ) {
    return json({ error: "checkout_not_enabled" }, 503);
  }
  logPaymentStage("payment_request_received", context);
  const token = typeof body.paymentToken === "string" ? body.paymentToken : "";
  if (smartPayment && token) return json({ error: "ambiguous_payment_flow" }, 400);
  if (!smartPayment && (token.length < 20 || token.length > 4096)) return json({ error: "invalid_payment_token" }, 400);
  if (order.status === "succeeded" || order.status === "refunded") {
    return await orderStatus(store, env, fetchImpl, order);
  }

  const tokenHash = sha256Base64Url(smartPayment ? `smart:${order.id}` : token);
  let attempt = await store.getLatestAttempt(order.id);
  if (attempt?.status === "pending" && attempt.payment_id) {
    return await orderStatus(store, env, fetchImpl, order, attempt);
  }
  if (attempt?.status === "succeeded" || attempt?.status === "refunded") {
    return await orderStatus(store, env, fetchImpl, order, attempt);
  }
  if (!attempt || attempt.status === "canceled" || attempt.status === "rejected") {
    if (!smartPayment && attempt?.payment_token_sha256 && constantTimeEqual(attempt.payment_token_sha256, tokenHash)) {
      return json({ error: "new_payment_token_required" }, 409);
    }
    attempt = await store.createOrReuseActiveAttempt(order.id);
  }
  if (!attempt) return json({ error: "payment_attempt_unavailable" }, 503);

  if (attempt.payment_token_sha256 && !constantTimeEqual(attempt.payment_token_sha256, tokenHash)) {
    return json({ error: "payment_attempt_uncertain", retrySameTokenOnly: true }, 409);
  }
  if (!attempt.payment_token_sha256) {
    attempt = await store.bindAttemptToken(attempt.id, tokenHash);
    if (!attempt || !attempt.payment_token_sha256 || !constantTimeEqual(attempt.payment_token_sha256, tokenHash)) {
      return json({ error: "payment_attempt_uncertain", retrySameTokenOnly: true }, 409);
    }
  }
  if (attempt.payment_token_sha256 && Date.now() - Number(attempt.created_at) >= YK_IDEMPOTENCY_WINDOW_MS) {
    const diagnosticId = crypto.randomUUID();
    logPaymentDiagnostic({
      event: "payment_reconciliation_required",
      diagnosticId,
      requestId: contextRequestId(context),
      orderId: order.id,
      attemptId: attempt.id,
      stage: "idempotency_window_expired",
    });
    return json({ error: "payment_reconciliation_required", diagnosticId }, 409);
  }

  const payload = {
    ...(smartPayment ? { confirmation: { type: "redirect", return_url: env.SMART_PAYMENT_RETURN_URL } } : { payment_token: token }),
    amount: { value: PRO_PRICE_VALUE, currency: PRO_CURRENCY },
    capture: true,
    save_payment_method: false,
    description: "СаунДо PRO — бессрочное отключение рекламы",
    metadata: { product_id: PRO_PRODUCT_ID, order_id: order.id, ...(smartPayment ? { checkout_flow: "smart" } : {}) },
  };
  const diagnosticId = crypto.randomUUID();
  let response;
  try {
    logPaymentStage("provider_request_started", context);
    response = await ykFetch(env, fetchImpl, "/v3/payments", {
      method: "POST",
      headers: { "Idempotence-Key": attempt.idempotence_key },
      body: JSON.stringify(payload),
    });
  } catch (error) {
    await store.markAttemptUncertain(attempt.id);
    logPaymentDiagnostic({
      event: "payment_outcome_unknown",
      diagnosticId,
      requestId: contextRequestId(context),
      orderId: order.id,
      attemptId: attempt.id,
      stage: "provider_request_transport",
      failureKind: error?.name === "TimeoutError" ? "timeout" : "network_error",
    });
    return json({ error: "payment_outcome_unknown", diagnosticId, retrySameTokenOnly: true }, 503);
  }
  logPaymentStage("provider_response_received", context, response.status);
  if (!response.ok) {
    const providerError = await readProviderError(response);
    if (isDefinitiveProviderRejection(response.status, providerError.code)) {
      const released = await store.rejectAttempt(attempt.id, order.id);
      if (!released) {
        const latest = await store.getLatestAttempt(order.id);
        if (latest?.payment_id) return await orderStatus(store, env, fetchImpl, order, latest);
        await store.markAttemptUncertain(attempt.id);
      } else {
        logPaymentDiagnostic({
          event: "payment_provider_rejected",
          diagnosticId,
          requestId: contextRequestId(context),
          orderId: order.id,
          attemptId: attempt.id,
          stage: "provider_response",
          httpStatus: response.status,
          providerErrorCode: providerError.code,
          providerErrorParameter: providerError.parameter,
          providerErrorId: providerError.id,
        });
        return json({
          error: "payment_rejected",
          diagnosticId,
          providerCode: providerError.code,
          providerParameter: providerError.parameter,
          newTokenRequired: true,
        }, 422);
      }
    }
    await store.markAttemptUncertain(attempt.id);
    logPaymentDiagnostic({
      event: "payment_outcome_unknown",
      diagnosticId,
      requestId: contextRequestId(context),
      orderId: order.id,
      attemptId: attempt.id,
      stage: "provider_response",
      httpStatus: response.status,
      providerErrorCode: providerError.code,
      providerErrorParameter: providerError.parameter,
      providerErrorId: providerError.id,
    });
    return json({ error: "payment_outcome_unknown", diagnosticId, retrySameTokenOnly: true }, 503);
  }
  let payment;
  try {
    payment = await response.json();
  } catch {
    await store.markAttemptUncertain(attempt.id);
    logPaymentDiagnostic({
      event: "payment_outcome_unknown",
      diagnosticId,
      requestId: contextRequestId(context),
      orderId: order.id,
      attemptId: attempt.id,
      stage: "provider_success_body_invalid",
      httpStatus: response.status,
    });
    return json({ error: "payment_outcome_unknown", diagnosticId, retrySameTokenOnly: true }, 503);
  }
  if (!payment?.id || payment.metadata?.order_id !== order.id || payment.metadata?.product_id !== PRO_PRODUCT_ID) {
    await store.markAttemptUncertain(attempt.id);
    logPaymentDiagnostic({
      event: "payment_outcome_unknown",
      diagnosticId,
      requestId: contextRequestId(context),
      orderId: order.id,
      attemptId: attempt.id,
      stage: "provider_success_object_mismatch",
      httpStatus: response.status,
    });
    return json({ error: "payment_outcome_unknown", diagnosticId, retrySameTokenOnly: true }, 503);
  }
  const nextStatus = payment.status === "succeeded" && payment.paid ? "succeeded" : payment.status === "canceled" ? "canceled" : "pending";
  await store.saveAttemptPaymentAndOrderStatus({
    attemptId: attempt.id,
    orderId: order.id,
    paymentId: payment.id,
    attemptStatus: payment.status,
    isTest: Boolean(payment.test),
    orderStatus: nextStatus,
  });
  const refreshed = await store.getOrderById(order.id);
  const refreshedAttempt = await store.getLatestAttempt(order.id);
  return refreshed && refreshedAttempt
    ? await orderStatus(store, env, fetchImpl, refreshed, refreshedAttempt, payment)
    : json({ error: "order_not_found" }, 404);
}

async function orderStatus(store, env, fetchImpl, order, attempt, knownPayment) {
  return json(await orderStatusData(store, env, fetchImpl, order, attempt, knownPayment));
}

async function orderStatusData(store, env, fetchImpl, order, attempt, knownPayment) {
  const currentAttempt = attempt ?? (await store.getLatestAttempt(order.id));
  if (!currentAttempt?.payment_id) {
    if (currentAttempt?.status === "rejected") return { orderId: order.id, status: "rejected" };
    return {
      orderId: order.id,
      status: ["creating", "uncertain"].includes(currentAttempt?.status) ? "pending" : order.status,
      checkoutFlow: currentAttempt?.payment_token_sha256 === sha256Base64Url(`smart:${order.id}`) ? "smart" : null,
    };
  }
  const payment = knownPayment ?? (await getYooPayment(env, fetchImpl, currentAttempt.payment_id));
  if (payment.metadata?.order_id !== order.id || payment.metadata?.product_id !== PRO_PRODUCT_ID) {
    throw new Error("payment_order_mismatch");
  }
  const expectedTest = env.YOOKASSA_EXPECT_TEST === "true";
  if (qualifiesForPro(payment, order.id, expectedTest)) {
    if (await hasSuccessfulRefund(env, fetchImpl, payment.id)) {
      await store.markOrderAndAttemptStatus({
        attemptId: currentAttempt.id,
        orderId: order.id,
        attemptStatus: "refunded",
        orderStatus: "refunded",
      });
      return { orderId: order.id, status: "refunded" };
    }
    await store.markOrderAndAttemptStatus({
      attemptId: currentAttempt.id,
      orderId: order.id,
      attemptStatus: "succeeded",
      orderStatus: "succeeded",
      isTest: Boolean(payment.test),
    });
    return { orderId: order.id, status: "succeeded", license: await issueLicense(env, order, payment) };
  }
  const status = payment.status === "canceled" ? "canceled" : "pending";
  await store.markOrderAndAttemptStatus({
    attemptId: currentAttempt.id,
    orderId: order.id,
    attemptStatus: status,
    orderStatus: status,
    isTest: Boolean(payment.test),
  });
  return {
    orderId: order.id,
    status,
    confirmationUrl: payment.confirmation?.confirmation_url ?? null,
    paymentMethodType: payment.payment_method?.type ?? null,
    checkoutFlow: payment.metadata?.checkout_flow === "smart" ? "smart" : null,
  };
}

async function restore(event, headers, store, env, fetchImpl) {
  const body = readBody(event, headers);
  const code = typeof body.recoveryCode === "string" ? body.recoveryCode.trim().toUpperCase() : "";
  if (!/^[A-Z2-7]{32,64}$/.test(code)) return json({ error: "purchase_not_found" }, 404);
  const row = await store.getOrderByRecoveryHash(sha256Base64Url(code));
  if (!row) return json({ error: "purchase_not_found" }, 404);
  return await orderStatus(store, env, fetchImpl, row);
}

/** Treat YooKassa notifications only as hints. Always re-fetch the payment before updating YDB. */
async function yookassaWebhook(event, headers, store, env, fetchImpl) {
  const body = readBody(event, headers);
  if (body.type !== "notification" || typeof body.event !== "string" || !body.object || typeof body.object !== "object" || Array.isArray(body.object)) {
    return json({ error: "invalid_notification" }, 400);
  }
  const notifEvent = body.event;
  const obj = body.object;
  if (!new Set(["payment.waiting_for_capture", "payment.succeeded", "payment.canceled", "refund.succeeded"]).has(notifEvent)) {
    return { statusCode: 204, headers: { "Cache-Control": "no-store" }, body: "" };
  }
  const paymentId = notifEvent === "refund.succeeded" ? obj.payment_id : obj.id;
  if (typeof paymentId !== "string" || !/^[0-9a-f-]{36}$/i.test(paymentId)) {
    return json({ error: "invalid_notification" }, 400);
  }
  const payment = await getYooPayment(env, fetchImpl, paymentId);
  const orderId = payment.metadata?.order_id;
  if (payment.id !== paymentId || !orderId || payment.metadata?.product_id !== PRO_PRODUCT_ID) {
    return json({ error: "notification_mismatch" }, 400);
  }
  const order = await store.getOrderById(orderId);
  if (!order) return { statusCode: 204, headers: { "Cache-Control": "no-store" }, body: "" };

  let attempt = await store.getAttemptByPaymentId(paymentId);
  if (!attempt) {
    const latest = await store.getLatestAttempt(order.id);
    if (!latest || latest.payment_id || !latest.payment_token_sha256 || !["creating", "pending", "uncertain"].includes(latest.status)) {
      return { statusCode: 204, headers: { "Cache-Control": "no-store" }, body: "" };
    }
    const attached = await store.attachPaymentIdToInflightAttempt(latest.id, paymentId);
    if (!attached) return { statusCode: 204, headers: { "Cache-Control": "no-store" }, body: "" };
    attempt = await store.getAttemptByPaymentId(paymentId);
  }
  if (!attempt || attempt.order_id !== order.id) {
    return { statusCode: 204, headers: { "Cache-Control": "no-store" }, body: "" };
  }
  await orderStatusData(store, env, fetchImpl, order, attempt, payment);
  return { statusCode: 204, headers: { "Cache-Control": "no-store" }, body: "" };
}

async function authorizedOrder(headers, store, id) {
  const access = headers["x-order-access"] ?? "";
  if (access.length < 32 || access.length > 128) return null;
  const row = await store.getOrderById(id);
  if (!row || !constantTimeEqual(sha256Base64Url(access), row.access_token_sha256)) return null;
  return row;
}

async function allowRequest(store, env, clientIp, action, limit, windowMs) {
  const secret = env.PRO_LICENSE_PRIVATE_KEY_PKCS8 || "soundo-pro-unconfigured";
  const bucketKey = crypto.createHmac("sha256", secret).update(`${action}\u0000${clientIp}`).digest("base64url");
  return await store.allowRequest(bucketKey, limit, windowMs);
}

async function getYooPayment(env, fetchImpl, id) {
  const response = await ykFetch(env, fetchImpl, `/v3/payments/${encodeURIComponent(id)}`, { method: "GET" });
  if (!response.ok) throw new Error("yookassa_status_unavailable");
  return await response.json();
}

async function hasSuccessfulRefund(env, fetchImpl, paymentId) {
  const response = await ykFetch(env, fetchImpl, `/v3/refunds?payment_id=${encodeURIComponent(paymentId)}&limit=100`, { method: "GET" });
  if (!response.ok) throw new Error("yookassa_refund_status_unavailable");
  const result = await response.json();
  // Never grant/keep PRO based on a truncated first page: a later page may
  // contain the remaining part of a full refund. Fail closed if pagination is
  // present; resolving unusually large refund histories can be retried later.
  if (typeof result.next_cursor === "string" && result.next_cursor.length > 0) {
    throw new Error("yookassa_refund_list_truncated");
  }
  return hasFullSuccessfulRefund(result.items ?? [], paymentId, { value: PRO_PRICE_VALUE, currency: PRO_CURRENCY });
}

function isHttpsUrl(value) {
  try {
    const url = new URL(value);
    return url.protocol === "https:" && !url.username && !url.password;
  } catch {
    return false;
  }
}

async function ykFetch(env, fetchImpl, path, init) {
  const auth = Buffer.from(`${env.YOOKASSA_SHOP_ID}:${env.YOOKASSA_SECRET_KEY}`).toString("base64");
  return await fetchImpl(`https://api.yookassa.ru${path}`, {
    ...init,
    signal: AbortSignal.timeout(YK_REQUEST_TIMEOUT_MS),
    headers: {
      Authorization: `Basic ${auth}`,
      "Content-Type": "application/json",
      Accept: "application/json",
      ...(init.headers ?? {}),
    },
  });
}

async function readProviderError(response) {
  const body = await response.json().catch(() => null);
  const code = YK_ERROR_CODES.has(body?.code) ? body.code : null;
  const parameter = YK_ERROR_PARAMETERS.has(body?.parameter) ? body.parameter : null;
  const id = typeof body?.id === "string" && /^[0-9a-f-]{36}$/i.test(body.id) ? body.id : null;
  return { code, parameter, id };
}

function isDefinitiveProviderRejection(status, code) {
  return status >= 400 && status < 500 && status !== 408 && status !== 409 && YK_ERROR_CODES.has(code);
}

function contextRequestId(context) {
  const value = context?.request_id ?? context?.requestId;
  return typeof value === "string" && /^[A-Za-z0-9-]{1,80}$/.test(value) ? value : null;
}

function logPaymentStage(stage, context, httpStatus = undefined) {
  console.info(JSON.stringify({ message: "soundo_payment_stage", stage, requestId: contextRequestId(context), httpStatus }));
}

function logPaymentDiagnostic(fields) {
  // This structured record intentionally excludes request bodies, payment tokens,
  // auth headers, provider descriptions, and confirmation URLs.
  console.error(JSON.stringify({ message: "soundo_payment_diagnostic", ...fields }));
}

async function issueLicense(env, order, payment) {
  return await signProLicense(
    {
      iss: "soundo-pro",
      aud: "com.gxbriel.soundo",
      sku: PRO_PRODUCT_ID,
      orderId: order.id,
      paymentId: payment.id,
      status: "succeeded",
      paid: true,
      amount: PRO_PRICE_VALUE,
      currency: PRO_CURRENCY,
      issuedAt: Math.floor(Date.now() / 1000),
      test: Boolean(payment.test),
    },
    env.PRO_LICENSE_PRIVATE_KEY_PKCS8,
    env.PRO_LICENSE_KEY_ID,
  );
}

function readBody(event, headers) {
  const ct = String(headers["content-type"] || "").toLowerCase();
  if (!ct.includes("application/json")) {
    throw Object.assign(new Error("content_type_required"), { statusCode: 400 });
  }
  const raw = event?.isBase64Encoded
    ? Buffer.from(String(event.body || ""), "base64").toString("utf8")
    : String(event?.body || "");
  if (Buffer.byteLength(raw, "utf8") > MAX_BODY_BYTES) {
    throw Object.assign(new Error("request_too_large"), { statusCode: 413 });
  }
  let parsed;
  try {
    parsed = JSON.parse(raw);
  } catch {
    throw Object.assign(new Error("invalid_json"), { statusCode: 400 });
  }
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    throw Object.assign(new Error("invalid_body"), { statusCode: 400 });
  }
  return parsed;
}

function normalizeHeaders(headers) {
  const out = {};
  for (const [k, v] of Object.entries(headers || {})) {
    out[k.toLowerCase()] = Array.isArray(v) ? String(v[0]) : String(v);
  }
  return out;
}

function extractClientIp(event, headers) {
  const sourceIp = event?.requestContext?.identity?.sourceIp;
  if (typeof sourceIp === "string" && sourceIp.trim()) return sourceIp.trim();
  // X-Forwarded-For is supplied by the caller and can be forged. Without the
  // platform request context, put requests in one conservative shared bucket.
  return "unknown";
}

function randomToken(byteCount) {
  return crypto.randomBytes(byteCount).toString("base64url");
}

function sha256Base64Url(value) {
  return crypto.createHash("sha256").update(String(value)).digest("base64url");
}

function constantTimeEqual(a, b) {
  const aa = Buffer.from(String(a));
  const bb = Buffer.from(String(b));
  if (aa.length !== bb.length) return false;
  return crypto.timingSafeEqual(aa, bb);
}

function json(body, statusCode = 200) {
  return {
    statusCode,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
    body: JSON.stringify(body),
  };
}
