import http from 'node:http';
import { fileURLToPath } from 'node:url';
import { readConfig } from './config.js';
import { SoundCloudTokenManager } from './tokenManager.js';
import { SoundCloudOfficialClient } from './soundcloudClient.js';

function sendJson(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function requestUrl(req) {
  return new URL(req.url, 'http://localhost');
}

export function createServer({ config = readConfig(), client } = {}) {
  const credentialsConfigured = Boolean(config.soundCloudClientId && config.soundCloudClientSecret);
  if (!client && credentialsConfigured) {
    client = new SoundCloudOfficialClient({
      config,
      tokenManager: new SoundCloudTokenManager({ config }),
    });
  }

  return http.createServer(async (req, res) => {
    const startedAt = Date.now();
    const url = requestUrl(req);
    try {
      if (req.method !== 'GET') {
        sendJson(res, 405, { error: 'method_not_allowed' });
        return;
      }

      if (url.pathname === '/health') {
        sendJson(res, 200, {
          ok: true,
          service: 'soundcloud-metadata-gateway',
          credentialsConfigured,
        });
        return;
      }

      if (!client) {
        sendJson(res, 503, {
          error: 'soundcloud_credentials_missing',
          credentialsConfigured: false,
          message: 'SOUNDCLOUD_CLIENT_ID and SOUNDCLOUD_CLIENT_SECRET are required for SoundCloud endpoints',
        });
        return;
      }

      let payload;
      if (url.pathname === '/soundcloud/search') {
        const q = url.searchParams.get('q') || '';
        if (!q.trim()) throw Object.assign(new Error('q is required'), { statusCode: 400 });
        payload = await client.searchTracks(q);
      } else if (url.pathname === '/soundcloud/resolve') {
        const target = url.searchParams.get('url') || '';
        if (!target.trim()) throw Object.assign(new Error('url is required'), { statusCode: 400 });
        payload = await client.resolve(target);
      } else {
        const match = url.pathname.match(/^\/soundcloud\/(tracks|playlists)\/([^/]+)(?:\/tracks)?$/);
        if (!match) {
          sendJson(res, 404, { error: 'not_found' });
          return;
        }
        const [, kind, urn] = match;
        const isPlaylistTracks = kind === 'playlists' && url.pathname.endsWith('/tracks');
        if (kind === 'tracks') payload = await client.track(decodeURIComponent(urn));
        else if (isPlaylistTracks) payload = await client.playlistTracks(decodeURIComponent(urn));
        else payload = await client.playlist(decodeURIComponent(urn));
      }

      sendJson(res, 200, {
        ...payload,
        meta: {
          provider: 'soundcloud_official_api',
          latencyMs: Date.now() - startedAt,
        },
      });
    } catch (error) {
      sendJson(res, error.statusCode || 502, {
        error: 'soundcloud_gateway_error',
        message: error.message,
        meta: {
          provider: 'soundcloud_official_api',
          latencyMs: Date.now() - startedAt,
        },
      });
    }
  });
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  const config = readConfig();
  const server = createServer({ config });
  server.listen(config.port, '0.0.0.0', () => {
    console.log(`SoundCloud metadata gateway listening on http://0.0.0.0:${config.port}`);
  });
}
