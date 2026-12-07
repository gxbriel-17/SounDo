export function readConfig(env = process.env) {
  return {
    port: Number(env.PORT || 8787),
    soundCloudApiBaseUrl: env.SOUNDCLOUD_API_BASE_URL || 'https://api.soundcloud.com',
    soundCloudAuthBaseUrl: env.SOUNDCLOUD_AUTH_BASE_URL || 'https://secure.soundcloud.com',
    soundCloudClientId: env.SOUNDCLOUD_CLIENT_ID || '',
    soundCloudClientSecret: env.SOUNDCLOUD_CLIENT_SECRET || '',
    tokenSkewMs: Number(env.SOUNDCLOUD_TOKEN_SKEW_MS || 60_000),
  };
}

export function assertSoundCloudCredentials(config) {
  if (!config.soundCloudClientId || !config.soundCloudClientSecret) {
    throw new Error('SOUNDCLOUD_CLIENT_ID and SOUNDCLOUD_CLIENT_SECRET are required');
  }
}
