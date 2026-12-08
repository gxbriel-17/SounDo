export interface Env {
  PRO_KV: KVNamespace;
  YOOKASSA_SHOP_ID: string;
  YOOKASSA_SECRET_KEY: string;
}

interface EntitlementRecord {
  proActive: boolean;
  paymentId: string;
  activatedAtMs: number;
  amount: string;
  currency: string;
}

const EXPECTED_AMOUNT = "99.00";
const EXPECTED_CURRENCY = "RUB";
const PRODUCT_ID = "soundo_pro_lifetime";

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}

function yookassaAuthHeader(env: Env): string {
  return "Basic " + btoa(`${env.YOOKASSA_SHOP_ID}:${env.YOOKASSA_SECRET_KEY}`);
}

function isValidPaidEntitlement(payment: any): boolean {
  return (
    payment?.status === "succeeded" &&
    payment?.paid === true &&
    payment?.amount?.value === EXPECTED_AMOUNT &&
    payment?.amount?.currency === EXPECTED_CURRENCY &&
    !payment?.refunded_amount?.value
  );
}

async function grantEntitlement(env: Env, payment: any, installId?: string): Promise<EntitlementRecord> {
  const activatedAtMs = Date.now();
  const record: EntitlementRecord = {
    proActive: true,
    paymentId: payment.id,
    activatedAtMs,
    amount: payment.amount.value,
    currency: payment.amount.currency,
  };
  await env.PRO_KV.put(`payment:${payment.id}`, JSON.stringify(record));
  const targetInstallId = installId || payment?.metadata?.installId;
  if (targetInstallId) {
    await env.PRO_KV.put(`install:${targetInstallId}`, JSON.stringify(record));
  }
  return record;
}

async function fetchYooKassaPayment(env: Env, paymentId: string): Promise<any> {
  const res = await fetch(`https://api.yookassa.ru/v3/payments/${encodeURIComponent(paymentId)}`, {
    method: "GET",
    headers: { Authorization: yookassaAuthHeader(env) },
  });
  if (!res.ok) {
    throw new Error(`YooKassa GET payment failed: HTTP ${res.status}`);
  }
  return res.json();
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "POST" && url.pathname === "/pro/payments") {
      const body: any = await request.json().catch(() => null);
      if (!body?.paymentToken || !body?.installId || !body?.idempotenceKey) {
        return json({ error: "Missing required fields" }, 400);
      }

      const ykRes = await fetch("https://api.yookassa.ru/v3/payments", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: yookassaAuthHeader(env),
          "Idempotence-Key": String(body.idempotenceKey),
        },
        body: JSON.stringify({
          payment_token: body.paymentToken,
          amount: { value: EXPECTED_AMOUNT, currency: EXPECTED_CURRENCY },
          capture: true,
          description: "SounDo PRO (lifetime)",
          confirmation: {
            type: "redirect",
            return_url: "soundo://pro-payment-return",
          },
          metadata: {
            installId: body.installId,
            productId: PRODUCT_ID,
          },
        }),
      });

      const payment: any = await ykRes.json().catch(() => ({}));
      if (!ykRes.ok) {
        return json({ error: payment?.description || `YooKassa error HTTP ${ykRes.status}` }, 502);
      }

      if (isValidPaidEntitlement(payment)) {
        const record = await grantEntitlement(env, payment, body.installId);
        return json({
          status: "succeeded",
          paymentId: record.paymentId,
          proActive: true,
          activatedAtMs: record.activatedAtMs,
        });
      }

      return json({
        status: payment.status || "pending",
        paymentId: payment.id,
        confirmationUrl: payment?.confirmation?.confirmation_url || null,
        proActive: false,
      });
    }

    if (request.method === "GET" && url.pathname.startsWith("/pro/payments/")) {
      const paymentId = url.pathname.replace("/pro/payments/", "").trim();
      const installId = url.searchParams.get("installId") || undefined;
      if (!paymentId) return json({ error: "Missing paymentId" }, 400);

      const payment = await fetchYooKassaPayment(env, paymentId);
      if (isValidPaidEntitlement(payment)) {
        const record = await grantEntitlement(env, payment, installId);
        return json({
          status: "succeeded",
          paymentId: record.paymentId,
          proActive: true,
          activatedAtMs: record.activatedAtMs,
        });
      }

      return json({
        status: payment.status || "pending",
        paymentId: payment.id,
        proActive: false,
      });
    }

    if (request.method === "POST" && url.pathname === "/pro/restore") {
      const body: any = await request.json().catch(() => null);
      const installId = body?.installId as string | undefined;
      const paymentId = body?.paymentId as string | undefined;

      if (paymentId) {
        const payment = await fetchYooKassaPayment(env, paymentId);
        if (isValidPaidEntitlement(payment)) {
          const record = await grantEntitlement(env, payment, installId);
          return json({
            status: "succeeded",
            paymentId: record.paymentId,
            proActive: true,
            activatedAtMs: record.activatedAtMs,
          });
        }
        return json({ status: "not_found", proActive: false });
      }

      if (installId) {
        const raw = await env.PRO_KV.get(`install:${installId}`);
        if (raw) {
          const record: EntitlementRecord = JSON.parse(raw);
          const payment = await fetchYooKassaPayment(env, record.paymentId);
          if (isValidPaidEntitlement(payment)) {
            return json({
              status: "succeeded",
              paymentId: record.paymentId,
              proActive: true,
              activatedAtMs: record.activatedAtMs,
            });
          }
        }
      }

      return json({ status: "not_found", proActive: false });
    }

    if (request.method === "POST" && url.pathname === "/pro/webhook") {
      const event: any = await request.json().catch(() => null);
      const paymentId = event?.object?.id;
      if (!paymentId) return json({ ok: true });

      const payment = await fetchYooKassaPayment(env, paymentId);
      if (isValidPaidEntitlement(payment)) {
        await grantEntitlement(env, payment);
      } else if (payment?.status === "canceled" || payment?.refunded_amount?.value) {
        const installId = payment?.metadata?.installId;
        await env.PRO_KV.delete(`payment:${payment.id}`);
        if (installId) await env.PRO_KV.delete(`install:${installId}`);
      }
      return json({ ok: true });
    }

    return json({ error: "Not found" }, 404);
  },
};
