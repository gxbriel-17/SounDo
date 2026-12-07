import { normalizePlaylist, normalizeTrack, normalizeTrackCollection } from './normalize.js';

export class SoundCloudOfficialClient {
  constructor({ config, tokenManager, fetchImpl = fetch }) {
    this.config = config;
    this.tokenManager = tokenManager;
    this.fetch = fetchImpl;
  }

  async searchTracks(query) {
    const json = await this.apiGet('/tracks', {
      q: query,
      access: 'playable',
      limit: '10',
      linked_partitioning: 'true',
    });
    return { tracks: normalizeTrackCollection(json) };
  }

  async resolve(url) {
    const json = await this.apiGet('/resolve', { url });
    if (json.kind === 'playlist') return { playlist: normalizePlaylist(json) };
    return { track: normalizeTrack(json) };
  }

  async track(urn) {
    const json = await this.apiGet(`/tracks/${encodeURIComponent(urn)}`);
    return { track: normalizeTrack(json) };
  }

  async playlist(urn) {
    const json = await this.apiGet(`/playlists/${encodeURIComponent(urn)}`);
    return { playlist: normalizePlaylist(json) };
  }

  async playlistTracks(urn) {
    const first = await this.apiGet(`/playlists/${encodeURIComponent(urn)}/tracks`, {
      limit: '200',
      linked_partitioning: 'true',
    });
    const tracks = [];
    let page = first;
    while (page) {
      tracks.push(...normalizeTrackCollection(page));
      if (!page.next_href) break;
      page = await this.apiGetAbsolute(page.next_href);
    }
    return { tracks };
  }

  async apiGet(path, params = {}) {
    const url = new URL(`${this.config.soundCloudApiBaseUrl}${path}`);
    Object.entries(params).forEach(([key, value]) => url.searchParams.set(key, value));
    return this.apiGetAbsolute(url.toString());
  }

  async apiGetAbsolute(url) {
    const accessToken = await this.tokenManager.getAccessToken();
    const response = await this.fetch(url, {
      headers: {
        Authorization: `OAuth ${accessToken}`,
        Accept: 'application/json; charset=utf-8',
      },
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`SoundCloud API request failed: ${response.status} ${text}`);
    }
    return response.json();
  }
}
