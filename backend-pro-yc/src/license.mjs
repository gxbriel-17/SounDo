import { webcrypto } from "node:crypto";

const utf8 = new TextEncoder();

/** RS256 compact JWS; the PKCS#8 private key is supplied only by server env/secrets. */
export async function signProLicense(claims, privateKeyPem, keyId) {
  if (!keyId || !claims?.orderId || !claims?.paymentId || claims.paid !== true || claims.status !== "succeeded") {
    throw new Error("invalid_license_claims");
  }
  const header = base64Url(utf8.encode(JSON.stringify({ alg: "RS256", typ: "JWT", kid: keyId })));
  const payload = base64Url(utf8.encode(JSON.stringify(claims)));
  const unsigned = `${header}.${payload}`;
  const key = await webcrypto.subtle.importKey(
    "pkcs8",
    pemBytes(privateKeyPem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await webcrypto.subtle.sign("RSASSA-PKCS1-v1_5", key, utf8.encode(unsigned));
  return `${unsigned}.${base64Url(new Uint8Array(signature))}`;
}

function base64Url(bytes) {
  return Buffer.from(bytes).toString("base64url");
}

function pemBytes(pem) {
  const body = String(pem || "").replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  return Buffer.from(body, "base64");
}
