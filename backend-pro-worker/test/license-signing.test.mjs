import assert from 'node:assert/strict';
import { createVerify, generateKeyPairSync } from 'node:crypto';
import test from 'node:test';
import { signProLicense } from '../src/license.ts';

const keys = generateKeyPairSync('rsa', {
  modulusLength: 2048,
  privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
  publicKeyEncoding: { type: 'spki', format: 'pem' },
});

const claims = {
  iss: 'soundo-pro',
  aud: 'com.gxbriel.soundo',
  sku: 'soundo_pro_lifetime',
  orderId: 'order-1',
  paymentId: 'payment-1',
  status: 'succeeded',
  paid: true,
  amount: '99.00',
  currency: 'RUB',
  issuedAt: 1_800_000_000,
  test: true,
};

function verifies(token) {
  const [header, payload, signature] = token.split('.');
  const verifier = createVerify('RSA-SHA256');
  verifier.update(`${header}.${payload}`);
  verifier.end();
  return verifier.verify(keys.publicKey, Buffer.from(signature, 'base64url'));
}

test('backend signs a compact RS256 lifetime license verifiable with the embedded public key', async () => {
  const token = await signProLicense(claims, keys.privateKey, 'soundo-pro-2026-12');
  assert.equal(verifies(token), true);
  const payload = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString('utf8'));
  assert.equal(payload.sku, 'soundo_pro_lifetime');
  assert.equal(payload.amount, '99.00');
  assert.equal(payload.currency, 'RUB');
  assert.equal(payload.paid, true);
});

test('rejects signing claims without a verified paid order identity', async () => {
  await assert.rejects(() => signProLicense({ ...claims, paid: false }, keys.privateKey, 'soundo-pro-2026-12'));
  await assert.rejects(() => signProLicense({ ...claims, paymentId: '' }, keys.privateKey, 'soundo-pro-2026-12'));
});
