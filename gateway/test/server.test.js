import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from '../src/server.js';

function listen(server) {
  return new Promise((resolve) => {
    server.listen(0, '127.0.0.1', () => resolve(server.address().port));
  });
}

test('search endpoint returns normalized gateway payload', async () => {
  const server = createServer({
    client: {
      searchTracks: async (q) => ({
        tracks: [{
          id: '1',
          urn: 'soundcloud:tracks:1',
          title: q,
          artist: 'artist',
          duration: 1000,
          durationSeconds: 1,
          permalinkUrl: 'https://soundcloud.com/a/b',
          artworkUrl: 'https://i1.sndcdn.com/art.jpg',
          downloadable: false,
          access: 'playable',
          streamable: true,
        }],
      }),
    },
  });
  const port = await listen(server);
  try {
    const response = await fetch(`http://127.0.0.1:${port}/soundcloud/search?q=hello`);
    const json = await response.json();
    assert.equal(response.status, 200);
    assert.equal(json.tracks[0].title, 'hello');
    assert.equal(json.meta.provider, 'soundcloud_official_api');
    assert.equal(typeof json.meta.latencyMs, 'number');
  } finally {
    server.close();
  }
});
