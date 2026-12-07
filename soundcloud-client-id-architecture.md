# SoundCloud Client ID Architecture

```mermaid
flowchart TD
  A[BuildConfig.SOUNDCLOUD_CLIENT_ID] --> B[SharedPreferences cache]
  B --> C[SoundCloud homepage JS discovery]
  C --> D[api-v2 validation]
  D --> E[Client ID returned]
```

## Priority

1. BuildConfig
2. Cache
3. Discovery
4. Failure
