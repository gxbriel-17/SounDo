# ADB Agent Cheatsheet

Short reference for AI agents working on this Android project.

## Device

Known connected device from recent work:

- `OUKITELS11526013`

Always verify current state first:

```powershell
adb devices
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
```

## Build And Install

Debug:

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Release benchmark:

```powershell
.\gradlew.bat :app:assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

Do not call a code change verified until the APK is installed and checked on the device.

## Launch App

```powershell
adb shell monkey -p com.codex.soundclouddownload -c android.intent.category.LAUNCHER 1
```

Force stop:

```powershell
adb shell am force-stop com.codex.soundclouddownload
```

## Logcat

Clear logs before a focused test:

```powershell
adb logcat -c
```

Useful filtered logcat:

```powershell
adb logcat -v time SoundCloudProvider:I StorageManager:I LibraryRepository:I PlayerRepository:I ByeDpiEngine:I *:S
```

Useful one-shot grep from current buffer:

```powershell
adb logcat -d -v time SoundCloudProvider:I StorageManager:I LibraryRepository:I PlayerRepository:I *:S |
  Select-String -Pattern "SC_DOWNLOAD_START|SC_FILE_FINAL|SC_CODEC_INSPECT|SC_FILE_REMEMBER|PLAYLIST_TRACK_SAVED|SC_PLAYLIST_METADATA_PREFETCH"
```

Important download evidence:

- `SC_PLAYLIST_METADATA_PREFETCH_HIT` means title/artist/artwork metadata was prefetched.
- `SC_PLAYLIST_METADATA_PREFETCH_USE` means prefetched metadata was used for a track.
- `SC_DOWNLOAD_INFO_JSON_BYPASS` means no extra info-json was needed because metadata was already good.
- `SC_FILE_FINAL` should show a real audio file size, not a tiny file.
- `SC_CODEC_INSPECT` must show an audio mime and non-zero duration.
- `SC_FILE_REMEMBER` must include `thumbnail="..."`.
- `PLAYLIST_TRACK_SAVED` should show a real `Artist - Title.m4a`, not `Track N`.

Bad evidence:

- `mime=null`
- `durationMs=0`
- tiny file size such as tens of bytes
- `.ytdl` saved to MediaStore
- visible Library row like `Track 60 / Unknown Artist`

## UI Dumps

Dump current UI:

```powershell
adb shell uiautomator dump /sdcard/window.xml
adb pull /sdcard/window.xml .\ui_current.xml
```

Search useful text:

```powershell
Select-String -Path .\ui_current.xml -Pattern "Скачать|Библиотека|Поиск|Ссылка|Track|Unknown Artist|Обложка"
```

Do not rely on old coordinates after layout changes. Dump UI and use bounds when possible.

## Input

Tap:

```powershell
adb shell input tap 540 1495
```

Swipe:

```powershell
adb shell input swipe 500 1680 500 900 600
```

Enter URL text:

```powershell
adb shell input text "https://soundcloud.com/kiozome/sets/chill-phonk"
adb shell input keyevent 66
```

If text input fails, first tap the correct tab/field and confirm focus via UI dump.

## Current App Navigation Notes

Main bottom navigation:

- left: `Скачать`
- right: `Библиотека`

Download screen has two modes:

- `Поиск`
- `Ссылка`

For playlist URL tests, use `Ссылка`, not `Поиск`.

Known playlist for stress testing:

```text
https://soundcloud.com/kiozome/sets/chill-phonk
```

## SoundCloud Route Evidence

Current route is local BYEDPI SOCKS:

```text
socks5h://127.0.0.1:10800
```

Expected warmup:

```text
SC_WARMUP_ROUTE_READY strategy=BYEDPI_SC_01 proxy=socks5h://127.0.0.1:10800
```

If downloads are slow, distinguish:

- metadata delay: missing/late `SC_PLAYLIST_METADATA_PREFETCH_HIT`;
- stream delay: metadata is ready, but `SC_DOWNLOAD_PROGRESS` starts late or ETA is high;
- route issue: warmup fails or proxy is missing.

## MediaStore Checks

Query a specific known MediaStore row:

```powershell
adb shell content query --uri content://media/external/audio/media/1000000901 --projection _id:_display_name:_size:relative_path
```

Delete a known bad MediaStore row only when you have exact evidence:

```powershell
adb shell content delete --uri content://media/external/audio/media/1000000899
```

Avoid broad MediaStore deletes.

## Verification Rules

- Do not claim Library is fixed from logs only; open Library and inspect UI dump.
- Do not confuse stale mini-player state with Library rows.
- A valid downloaded track needs all of:
  - real file size;
  - audio mime;
  - non-zero duration;
  - real title;
  - real artist;
  - thumbnail URL remembered.
- If a foreground/background playlist download is running, avoid force-stopping the app unless continuing would create bad files.

