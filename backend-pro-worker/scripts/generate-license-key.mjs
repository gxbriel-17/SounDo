import { generateKeyPairSync } from 'node:crypto';
import { chmod, mkdir, writeFile } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const privatePath = resolve(root, 'backend-pro-worker/secrets/pro-license-private.pem');
const publicPath = resolve(root, 'app/src/main/res/raw/pro_license_public_key.pem');
await mkdir(dirname(privatePath), { recursive: true });
await mkdir(dirname(publicPath), { recursive: true });

const { privateKey, publicKey } = generateKeyPairSync('rsa', {
  modulusLength: 2048,
  publicKeyEncoding: { type: 'spki', format: 'pem' },
  privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
});
await writeFile(privatePath, privateKey, { mode: 0o600 });
await chmod(privatePath, 0o600).catch(() => {});
await writeFile(publicPath, publicKey, { mode: 0o644 });
console.log(`Private key saved locally (ignored): ${privatePath}`);
console.log(`Public verification key written to: ${publicPath}`);
console.log('Never commit or share the private key. Use it only in the backend secret manager.');
