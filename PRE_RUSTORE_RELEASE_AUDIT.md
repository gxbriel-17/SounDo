# PRE-RUSTORE RELEASE AUDIT

## PASS
- `applicationId` / `namespace`: `com.gxbriel.soundo`
- `versionCode`: `1`
- `versionName`: `1.0.0`
- `BuildConfig.DEBUG`: `false`
- Release cert: `release` keystore, SHA-256 `bfb4f8c24f48739a6c1ebc7eaeba457d56799159bc23c9355dd448dfd62414ff`
- `APPMETRICA_API_KEY present=true`
- Yandex ad unit IDs present
- `allowBackup=false`
- No `MANAGE_EXTERNAL_STORAGE`
- `Network Lab` hidden from UI

## FAIL / NOT VERIFIED
- Release runtime smoke not run in this pass
- Fresh install / upgrade install not re-proven in this pass
- `SOUNDCLOUD_CLIENT_ID` is empty in release buildConfig (intended only if runtime fallback is used)
- Full background-audio / ads / AppMetrica runtime proof still needs device smoke

## Notes
- Release APK: `app/build/outputs/apk/release/app-release.apk`
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
