# SoundCloud Playlist Architecture Audit Report (old_playlist_flow.md)

## 📌 Архитектурный анализ pipeline плейлистов

---

### 1. Где создаётся очередь треков (Track Queue)
- **Класс:** `PlaylistDownloadOrchestrator` (`app/src/main/java/com/codex/soundclouddownload/backend/PlaylistDownloadOrchestrator.kt`)
- **Метод:** `resolveQueue(context, playlistUrl): PlaylistQueue`
- **Структура:** Возвращает объект `PlaylistQueue`, содержащий список элементов `List<TrackQueueItem>`, где каждый трек содержит `url`, `position`, `title`, `artist`, `durationSeconds`.

---

### 2. Где раньше происходил metadata prefetch
- **Класс:** `PlaylistDownloadOrchestrator`
- **Методы:**
  - `prefetchInitial(context, queue, onQueueUpdate)` — предварительный запуск окна предзагрузки на 12 треков.
  - `prefetchWindow(context, items, startIndex, count, route, onQueueUpdate)` — фоновая корутина, параллельно запрашивающая метаданные через `SoundCloudProvider.fetchMetadata(context, item.url, proxyUrl)`.
  - `fetchPrefetchMetadata()` — выполняет подтяжку и сохранение в `metadataCache = mutableMapOf<String, SoundCloudMetadata>()`.
  - Использует `prefetchSemaphore = Semaphore(2)` для ограничения параллельных HTTP-запросов.

---

### 3. Где находится параллельность metadata / download
- **Метод:** `downloadPlaylist()` в `PlaylistDownloadOrchestrator.kt` (строки 202–335).
- **Логика работы:**
  1. В цикле `mutableItems.forEachIndexed` перед скачиванием трека $N$ вызывается:
     ```kotlin
     prefetchWindow(context, mutableItems, index + 1, PREFETCH_WINDOW, route, onQueueUpdate)
     ```
  2. Пока текущий трек $N$ скачивается через `SoundCloudDownloadEngine.executeDownload(context, meta, proxyUrl)`, фоновые корутины предзагрузки параллельно подтягивают метаданные для треков $N+1, N+2, N+3, N+4$.
  3. Для следующего трека $N+1$ метаданные берегутся готовенькими из `metadataCache` без ожидания.

---

### 4. Почему сейчас playlist пытается идти через `SoundCloudGatewayMetadataProvider.fetchPlaylistEntries()`
- **Причина:** В последних коммитах логика резолва плейлиста была полностью перенаправлена на серверный шлюз `SoundCloudGatewayMetadataProvider.fetchPlaylistEntries()`.
- **Проблема:**
  - В проекте `BuildConfig.SOUNDCLOUD_GATEWAY_BASE_URL` равен `""` (пустая строка).
  - При попытке разбора плейлиста метод возвращает `null`.
  - При получении `null` функция `resolveQueueViaRoutes()` считала ошибку сетевой и 5 раз вызывала `NetworkRouteManager.activateFallbackRouteForDownload()`, меняя стратегию `BYEDPI_SC_01` -> `BYEDPI_SC_02` -> `BYEDPI_SC_03` и вызывая ошибку `bind: Address already in use (-1)`.

---

## 🔄 Сравнение Текущего и Правильного Flow

| Этап | Текущий (Сломанный) Flow | Старый / Правильный Production Flow |
| :--- | :--- | :--- |
| **1. Ввод URL** | Playlist URL | Playlist URL |
| **2. Resolve** | `SoundCloudGatewayMetadataProvider` (returns `null`) | `yt-dlp --flat-playlist -J` через прокси `BYEDPI_SC_01` (локально) |
| **3. Очередь** | Падает с `playlist resolve returned null` | Создается `PlaylistQueue` из 15–50 URL треков |
| **4. Metadata** | Нет | `prefetchWindow` параллельно готовит `SoundCloudProvider.fetchMetadata()` |
| **5. Download** | Нет | Каждый трек качается через `SoundCloudDownloadEngine` / `SoundCloudProvider.downloadTrack()` |
| **6. Хранение** | Нет | `StorageManager` (MediaStore) + `Room` DB + Artwork через `SESSION_PROXY` |

---

## 🎯 Точка потери логики (Where logic was lost)

Файл [`PlaylistDownloadOrchestrator.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/PlaylistDownloadOrchestrator.kt#L73-L131) в методе `resolveQueue()` перестал использовать локальный парсер `yt-dlp --flat-playlist -J` через ByeDPI прокси при отсутствии ответа от Gateway.

---

## 🚀 Рекомендация по исправлению

1. **В `PlaylistDownloadOrchestrator.resolveQueue()`:**
   - Сначала пробуем `SoundCloudGatewayMetadataProvider.fetchPlaylistEntries()`.
   - Если вернулся `null` — локально вызываем `yt-dlp --flat-playlist -J` через `BYEDPI_SC_01` прокси (`socks5h://127.0.0.1:10800`).
   - НЕ вызывать `NetworkRouteManager.activateFallbackRouteForDownload()` и НЕ менять рабочий маршрут `BYEDPI_SC_01`.
2. После разбора списка URL передать их в существующий параллельный цикл предзагрузки метаданных и скачивания `downloadPlaylist()`.
