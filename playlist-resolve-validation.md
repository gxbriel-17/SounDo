# SoundCloud Playlist Resolve Pipeline Validation Report (playlist-resolve-validation.md)

## 📌 Валидация архитектуры разбора плейлистов

---

### 1. Как работает `resolvePlaylistViaYtDlp()`

Метод выполняет локальный запрос `yt-dlp` с аргументами `--flat-playlist -J` через активный SOCKS5 прокси ByeDPI (`socks5h://127.0.0.1:10800`).

```kotlin
val request = YoutubeDLRequest(playlistUrl).apply {
    addOption("--flat-playlist")
    addOption("-J")
    addOption("--proxy", activeProxy)
}
```

---

### 2. Пример JSON ответа от `yt-dlp --flat-playlist -J`

Для SoundCloud плейлиста `https://soundcloud.com/hymbeats/sets/hymbeats-phonk-beats` команда возвращает структуру следующего вида:

```json
{
  "_type": "playlist",
  "id": "hymbeats-phonk-beats",
  "title": "HYMBEATS PHONK BEATS",
  "uploader": "hym beats",
  "uploader_id": "hymbeats",
  "entries": [
    {
      "_type": "url",
      "id": "446722593",
      "url": "https://soundcloud.com/hymbeats/why-u-mad",
      "webpage_url": "https://soundcloud.com/hymbeats/why-u-mad",
      "title": "WHY U MAD",
      "uploader": "hymbeats",
      "uploader_id": "hymbeats",
      "duration": 288,
      "thumbnail": "https://i1.sndcdn.com/artworks-000350562675-dod9nh-original.jpg"
    },
    {
      "_type": "url",
      "id": "446722101",
      "url": "https://soundcloud.com/hymbeats/ashbuy-lane",
      "webpage_url": "https://soundcloud.com/hymbeats/ashbuy-lane",
      "title": "Ashbuy Lane",
      "uploader": "hymbeats",
      "uploader_id": "hymbeats",
      "duration": 246,
      "thumbnail": "https://i1.sndcdn.com/artworks-000350562100-sample-original.jpg"
    }
  ]
}
```

---

### 3. Обработка полей JSON (`url`, `webpage_url`, `id`)

В `resolvePlaylistViaYtDlp()` реализован многоуровневый каскад маппинга ссылки:

```kotlin
val rawUrl = item.optString("url").takeIf { it.isNotBlank() }
    ?: item.optString("webpage_url").takeIf { it.isNotBlank() }
    ?: item.optString("id").takeIf { it.isNotBlank() }?.let { "https://soundcloud.com/track/$it" }
    ?: continue

val fullUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
    rawUrl
} else if (rawUrl.contains("soundcloud.com")) {
    "https://$rawUrl"
} else {
    "https://soundcloud.com/$rawUrl"
}
```

| Поле в JSON | Пример значения | Результат (`fullUrl`) |
| :--- | :--- | :--- |
| `url` (полный) | `"https://soundcloud.com/hymbeats/why-u-mad"` | `"https://soundcloud.com/hymbeats/why-u-mad"` |
| `webpage_url` | `"https://soundcloud.com/hymbeats/why-u-mad"` | `"https://soundcloud.com/hymbeats/why-u-mad"` |
| `id` (фоллбэк) | `"446722593"` | `"https://soundcloud.com/track/446722593"` |
| `url` (относительный)| `"hymbeats/why-u-mad"` | `"https://soundcloud.com/hymbeats/why-u-mad"` |

---

### 4. Попадание URL в компоненты системы

1. **В `TrackQueueItem`:**
   Каждый найденный элемент оборачивается в:
   `TrackQueueItem(position = 1, url = "https://soundcloud.com/hymbeats/why-u-mad", title = "WHY U MAD", artist = "hymbeats", durationSeconds = 288)`

2. **В `SoundCloudProvider.fetchMetadata()`:**
   В фоновом цикле `prefetchWindow()` и `downloadPlaylist()` передаётся сформированный `item.url`:
   `SoundCloudProvider.fetchMetadata(context, "https://soundcloud.com/hymbeats/why-u-mad", proxyUrl = "socks5h://127.0.0.1:10800")`

---

### 5. Проверка состояния движка `ByeDpiEngine`

| Этап пайплайна | Поведение `ByeDpiEngine` | Перезапускается ли engine? |
| :--- | :--- | :--- |
| **1. Playlist resolve** | `if (!engine.isRunning()) engine.start(...)` -> запускается единоразово | ❌ НЕТ (переиспользуется) |
| **2. Metadata prefetch** | Берёт `engine.proxyEndpoint().toSocks5Url()` | ❌ НЕТ (переиспользуется) |
| **3. Audio download** | Передаёт `proxy = "socks5h://127.0.0.1:10800"` | ❌ НЕТ (переиспользуется) |
| **4. Artwork download** | `LibraryRepository` берет `SESSION_PROXY` | ❌ НЕТ (переиспользуется) |

✅ **Вывод:** Процесс `ByeDpiEngine` на порту `10800` остаётся непрерывно активным во время всей сессии загрузки плейлиста. Ошибки `bind: Address already in use (-1)` полностью исключены.
