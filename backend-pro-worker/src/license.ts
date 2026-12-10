export interface ProLicenseClaims {
  iss: "soundo-pro";
  aud: "com.gxbriel.soundo";
  sku: "soundo_pro_lifetime";
  orderId: string;
  paymentId: string;
  status: "succeeded";
  paid: true;
  amount: "99.00";
  currency: "RUB";
  issuedAt: number;
  test: boolean;
}

/** RS256 compact JWS; the PKCS#8 private key is supplied only by the backend secret manager. */
export async function signProLicense(claims: ProLicenseClaims, privateKeyPem: string, keyId: string): Promise<string> {
  if (!keyId || !claims.orderId || !claims.paymentId || claims.paid !== true || claims.status !== "succeeded") {
    throw new Error("invalid_license_claims");
  }
  const header = base64Url(utf8.encode(JSON.stringify({ alg: "RS256", typ: "JWT", kid: keyId })));
  const payload = base64Url(utf8.encode(JSON.stringify(claims)));
  const unsigned = `${header}.${payload}`;
  const key = await crypto.subtle.importKey(
    "pkcs8", pemBytes(privateKeyPem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"],
  );
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, utf8.encode(unsigned));
  return `${unsigned}.${base64Url(new Uint8Array(signature))}`;
}

const utf8 = new TextEncoder();
function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function pemBytes(pem: string): Uint8Array {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body);
  return Uint8Array.from(binary, char => char.charCodeAt(0));
}
