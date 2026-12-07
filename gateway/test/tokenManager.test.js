import test from 'node:test';
import assert from 'node:assert/strict';
import { SoundCloudTokenManager } from '../src/tokenManager.js';

test('reuses valid token and single-flights refresh', async () => {
  let now = 1_000;
  let calls = 0;
  const manager = new SoundCloudTokenManager({
    config: {
      soundCloudAuthBaseUrl: 'https://secure.soundcloud.test',
      soundCloudClientId: 'id',
      soundCloudClientSecret: 'secret',
      tokenSkewMs: 100,
    },
    now: () => now,
    fetchImpl: async () => {
      calls += 1;
      await new Promise((resolve) => setTimeout(resolve, 5));
      return {
        ok: true,
        json: async () => ({
          access_token: `access_${calls}`,
          refresh_token: `refresh_${calls}`,
          expires_in: 3600,
        }),
      };
    },
  });

  const [a, b] = await Promise.all([manager.getAccessToken(), manager.getAccessToken()]);
  assert.equal(a, 'access_1');
  assert.equal(b, 'access_1');
  assert.equal(calls, 1);

  now += 1_000;
  assert.equal(await manager.getAccessToken(), 'access_1');
  assert.equal(calls, 1);
});

function config() {
  return {
    soundCloudAuthBaseUrl: 'https://secure.soundcloud.test',
    soundCloudClientId: 'client-id',
    soundCloudClientSecret: 'client-secret',
    tokenSkewMs: 0,
  };
}

function response(json, ok = true, status = 200) {
  return { ok, status, json: async () => json, text: async () => JSON.stringify(json) };
}

test('client credentials request uses Basic auth and excludes credentials from form body', async () => {
  const requests = [];
  const manager = new SoundCloudTokenManager({
    config: config(),
    fetchImpl: async (url, init) => {
      requests.push({ url, init });
      return response({ access_token: 'access', refresh_token: 'refresh', expires_in: 3600 });
    },
  });
  await manager.getAccessToken();
  const request = requests[0];
  assert.equal(request.init.headers.Authorization, `Basic ${Buffer.from('client-id:client-secret').toString('base64')}`);
  const body = request.init.body.toString();
  assert.match(body, /grant_type=client_credentials/);
  assert.doesNotMatch(body, /client_id|client_secret/);
});

test('refresh request sends client credentials and current refresh token in form body', async () => {
  let now = 0;
  const requests = [];
  const manager = new SoundCloudTokenManager({
    config: config(),
    now: () => now,
    fetchImpl: async (url, init) => {
      requests.push({ url, init });
      if (requests.length === 1) return response({ access_token: 'old-access', refresh_token: 'old-refresh', expires_in: 1 });
      return response({ access_token: 'new-access', refresh_token: 'new-refresh', expires_in: 3600 });
    },
  });
  await manager.getAccessToken();
  now = 10_000;
  await manager.getAccessToken();
  const body = requests[1].init.body.toString();
  assert.match(body, /grant_type=refresh_token/);
  assert.match(body, /client_id=client-id/);
  assert.match(body, /client_secret=client-secret/);
  assert.match(body, /refresh_token=old-refresh/);
  assert.equal(requests[1].init.headers.Authorization, undefined);
});

test('successful refresh rotates access and refresh tokens', async () => {
  let now = 0;
  const requests = [];
  const manager = new SoundCloudTokenManager({
    config: config(),
    now: () => now,
    fetchImpl: async (url, init) => {
      requests.push(init.body.toString());
      return requests.length === 1
        ? response({ access_token: 'old-access', refresh_token: 'old-refresh', expires_in: 1 })
        : response({ access_token: 'new-access', refresh_token: 'new-refresh', expires_in: 3600 });
    },
  });
  await manager.getAccessToken();
  now = 10_000;
  assert.equal(await manager.getAccessToken(), 'new-access');
  now = 20_000;
  assert.equal(await manager.getAccessToken(), 'new-access');
  assert.equal(requests.filter((body) => body.includes('refresh_token=old-refresh')).length, 1);
  assert.equal(requests.filter((body) => body.includes('refresh_token=new-refresh')).length, 0);
});

test('ten concurrent expired requests perform one refresh and share the result', async () => {
  let now = 0;
  let calls = 0;
  let release;
  const gate = new Promise((resolve) => { release = resolve; });
  const manager = new SoundCloudTokenManager({
    config: config(),
    now: () => now,
    fetchImpl: async () => {
      calls += 1;
      if (calls === 1) return response({ access_token: 'old', refresh_token: 'refresh', expires_in: 1 });
      await gate;
      return response({ access_token: 'new', refresh_token: 'rotated', expires_in: 3600 });
    },
  });
  await manager.getAccessToken();
  now = 10_000;
  const pending = Promise.all(Array.from({ length: 10 }, () => manager.getAccessToken()));
  release();
  assert.deepEqual(await pending, Array(10).fill('new'));
  assert.equal(calls, 2);
});

test('refresh failure clears stale state and performs only one controlled fallback', async () => {
  let calls = 0;
  let now = 0;
  const bodies = [];
  const manager = new SoundCloudTokenManager({
    config: config(),
    fetchImpl: async (url, init) => {
      calls += 1;
      bodies.push(init.body.toString());
      if (calls === 1) return response({ access_token: 'old', refresh_token: 'stale', expires_in: 1 });
      if (calls === 2) return response({ error: 'invalid_grant' }, false, 400);
      return response({ access_token: 'fallback', refresh_token: '', expires_in: 3600 });
    },
    now: () => now,
  });
  assert.equal(await manager.getAccessToken(), 'old');
  now = 10_000;
  assert.equal(await manager.getAccessToken(), 'fallback');
  assert.equal(calls, 3);
  assert.equal(bodies.filter((body) => body.includes('refresh_token=stale')).length, 1);
});

test('refresh 429 does not trigger an extra client-credentials request', async () => {
  let now = 0;
  let calls = 0;
  const manager = new SoundCloudTokenManager({
    config: config(),
    now: () => now,
    fetchImpl: async () => {
      calls += 1;
      if (calls === 1) return response({ access_token: 'old', refresh_token: 'stale', expires_in: 1 });
      return response({ error: 'rate_limited' }, false, 429);
    },
  });
  await manager.getAccessToken();
  now = 10_000;
  await assert.rejects(() => manager.getAccessToken(), /429/);
  assert.equal(calls, 2);
});
