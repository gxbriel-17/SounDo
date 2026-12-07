export class SoundCloudTokenManager {
  constructor({ config, fetchImpl = fetch, now = () => Date.now() }) {
    this.config = config;
    this.fetch = fetchImpl;
    this.now = now;
    this.token = null;
    this.refreshPromise = null;
  }

  async getAccessToken() {
    if (this.token && this.token.expiresAtMs - this.config.tokenSkewMs > this.now()) {
      return this.token.accessToken;
    }
    return this.refreshSingleFlight();
  }

  async refreshSingleFlight() {
    if (this.refreshPromise) return this.refreshPromise;
    this.refreshPromise = this.refreshTokenWithFallback().finally(() => {
      this.refreshPromise = null;
    });
    return this.refreshPromise;
  }

  async refreshTokenWithFallback() {
    if (this.token?.refreshToken) {
      try {
        return await this.requestToken({
          grant_type: 'refresh_token',
          client_id: this.config.soundCloudClientId,
          client_secret: this.config.soundCloudClientSecret,
          refresh_token: this.token.refreshToken,
        }, false);
      } catch (error) {
        // Refresh tokens are single-use. Never retry this stale token; clear it
        // before a controlled fallback. Do not turn transient failures/429s
        // into an additional token request.
        this.token = null;
        if (![400, 401].includes(error?.status)) throw error;
        try {
          return await this.requestToken({ grant_type: 'client_credentials' }, true);
        } catch (fallbackError) {
          this.token = null;
          throw fallbackError;
        }
      }
    }
    return this.requestToken({ grant_type: 'client_credentials' }, true);
  }

  async requestToken(fields, useBasicAuth) {
    const body = new URLSearchParams();
    Object.entries(fields).forEach(([key, value]) => body.set(key, value));

    const headers = {
      'Content-Type': 'application/x-www-form-urlencoded',
      Accept: 'application/json',
    };
    if (useBasicAuth) {
      headers.Authorization = `Basic ${Buffer.from(`${this.config.soundCloudClientId}:${this.config.soundCloudClientSecret}`).toString('base64')}`;
    }

    const response = await this.fetch(`${this.config.soundCloudAuthBaseUrl}/oauth/token`, {
      method: 'POST',
      headers,
      body,
    });

    if (!response.ok) {
      const text = await response.text().catch(() => '');
      const error = new Error(`SoundCloud token request failed: ${response.status} ${text}`);
      error.status = response.status;
      throw error;
    }

    const json = await response.json();
    const expiresInSec = Number(json.expires_in || 3600);
    this.token = {
      accessToken: json.access_token,
      refreshToken: json.refresh_token || this.token?.refreshToken || '',
      expiresAtMs: this.now() + expiresInSec * 1000,
    };
    return this.token.accessToken;
  }
}
