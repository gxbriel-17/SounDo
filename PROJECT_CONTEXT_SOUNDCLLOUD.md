# PROJECT CONTEXT SOUNDCLOUD (PROJECT_CONTEXT_SOUNDCLLOUD.md)
*Справочная карта архитектурного контекста и истории изменений проекта SoundCloud Downloader (СаунДо)*

---

## 📍 РАЗДЕЛ 1. ДВА СОСТОЯНИЯ ПРОЕКТА

### A) Эталон 22-23 августа (Reference State)
- **Рабочая директория:** `Y:\AndroidDev\Projects\soundclouddownload restore 23aug`
- **Ключевые эталонные артефакты:**
  - `recovered-SoundCloudProvider-12535.kt`
  - Файлы истории сборки в `app/build/` и архиве `soundclouddownload.zip`
  - Старые патчи и дампы логов регрессионных тестов
- **Архитектурный pipeline 22-23 августа:**
  - Скачивание треков и обработка метаданных производились напрямую через `SoundCloudProvider.kt` и `YtDlpRuntimeManager.kt`.
  - В качестве прокси обхода блокировок DPI использовался локальный SOCKS5 эндпоинт ByeDPI (`socks5h://127.0.0.1:10800`), запускаемый движком `ByeDpiEngine.kt` с аргументами эталонной стратегии `BYEDPI_SC_01` (`-s 1 -d 1 -o 1`).
  - Очередь плейлиста формировалась локально через `yt-dlp --flat-playlist -J`, передавая список URL в `PlaylistDownloadOrchestrator.kt`.

### B) Текущее развитие проекта (Current Development State)
- **Рабочая директория:** `Y:\AndroidDev\Projects\soundclouddownload restore 23aug` (Package: `com.codex.soundclouddownload`)
- **Внесённые изменения после 23 августа:**
  - **Защита ByeDPI от ложного перезапуска:** В `LibraryRepository.kt` методы загрузки обложек обёрнуты проверкой `if (!isEngineRunning)` во избежание сброса порта 10800.
  - **Readiness Gate в `NetworkRouteManager.kt`:** Добавлена принудительная проверка готовности `SC_ROUTE_BYEDPI_READY` (`ByeDpiEngine.isRunning() == true` && `proxyEndpoint() != null`), исключающая возврат фиктивных маршрутов.
  - **Локальный фоллбэк плейлистов в `PlaylistDownloadOrchestrator.kt`:** При отсутствии ответа от Gateway API (`BuildConfig.SOUNDCLOUD_GATEWAY_BASE_URL` равен `""`) плейлист резолвится через `yt-dlp --flat-playlist -J` без вызова ложных переключений DPI стратегий.

---

## 🔄 РАЗДЕЛ 2. WORKING PIPELINE 22-23 AUGUST (Полный Flow)

```
USER
 ↓
MainActivity (UI)
 ↓
PlaylistDownloadOrchestrator.resolveQueue()
 ↓
PlaylistQueue (List<TrackQueueItem>)
 ↓
prefetchWindow() (Semaphore=2, metadataCache)
 ↓
SoundCloudProvider.fetchMetadata()
 ↓
fetchMetadataInternal() / YtDlpRuntimeManager
 ↓
downloadTrack() / SoundCloudDownloadEngine
 ↓
StorageManager (MediaStore Music/SoundCloud)
 ↓
LibraryRepository (Room DB + SESSION_PROXY Artwork)
```

### Подробное описание каждого шага пайплайна:

| Шаг | Класс / Файл | Метод | Передаваемые параметры & Прокси-контекст |
| :--- | :--- | :--- | :--- |
| **1. UI Ввод** | `MainActivity.kt` | `onSearchSubmit()` | Передаёт исходный URL плейлиста или трека (`String`). |
| **2. Resolve Очереди** | `PlaylistDownloadOrchestrator.kt` | `resolveQueue(context, playlistUrl)` | Запрашивает Gateway / `yt-dlp --flat-playlist -J` с `activeProxy="socks5h://127.0.0.1:10800"`. Возвращает `PlaylistQueue`. |
| **3. Формирование Очереди** | `PlaylistDownloadOrchestrator.kt` | `PlaylistQueue` | Список `TrackQueueItem(position, url, title, artist, durationSeconds)`. `route` по умолчанию `BYEDPI_SC_01`. |
| **4. Предзагрузка Метаданных** | `PlaylistDownloadOrchestrator.kt` | `prefetchWindow(context, items, index, count)` | Ограничение `Semaphore(2)`. В фоновых корутинах параллельно подтягивает метаданные для $N+1 \dots N+4$ треков. |
| **5. Запрос Метаданных** | `SoundCloudProvider.kt` | `fetchMetadata(context, url, proxyUrl)` | `proxyUrl="socks5h://127.0.0.1:10800"`, `strategyId="BYEDPI_SC_01"`. |
| **6. Исполнение yt-dlp** | `SoundCloudProvider.kt` | `fetchMetadataInternal()` | Вызывает `YtDlpRuntimeManager.execute()` с ключом `--dump-single-json` и прокси `--proxy socks5h://127.0.0.1:10800`. |
| **7. Загрузка Аудио** | `SoundCloudDownloadEngine.kt` | `executeDownload(context, meta, proxyUrl)` | Вызывает `SoundCloudProvider.downloadTrack()`. `proxyUrl="socks5h://127.0.0.1:10800"`, `strategyId="BYEDPI_SC_01"`. |
| **8. Запись на Диск** | `StorageManager.kt` | `saveAudioToMediaStore(context, tempFile, meta)` | Сохраняет закодированный MP3/AAC файл в публичный каталог `Music/SoundCloud` системы Android. |
| **9. Синхронизация БД** | `LibraryRepository.kt` | `rememberSavedAudioAsync(context, result, artworkUrl)` | Вставляет запись в `SoundoDatabase` (`ROOM_INSERT_SUCCESS`). |
| **10. Загрузка Обложки** | `LibraryRepository.kt` | `fetchArtworkBytes(context, artworkUrl)` | Использует `route=SESSION_PROXY` через уже работающий ByeDPI прокси (`127.0.0.1:10800`). |

---

## ⚠️ РАЗДЕЛ 3. WHAT WAS BROKEN (Анализ регрессий и исправлений)

### 1. Playlist Resolver (Разбор плейлистов)
- **Было:** Локальный разбор `yt-dlp --flat-playlist -J` через активный ByeDPI прокси.
- **Стало (после регрессии):** Зависимость исключительно от `SoundCloudGatewayMetadataProvider.fetchPlaylistEntries()`.
- **Проблема:** Так как `BuildConfig.SOUNDCLOUD_GATEWAY_BASE_URL` пустой (`""`), шлюз возвращал `null`, а оркстратор ошибочно считал это сетевым сбоем и перезапускал DPI стратегии (`playlist resolve returned null`).
- **Статус исправления:** ✅ **ИСПРАВЛЕНО**. Реализован локальный фоллбэк `resolvePlaylistViaYtDlp()` с защитой стратегии `BYEDPI_SC_01`.

### 2. Route Context Loss (Потеря контекста маршрута)
- **Проблема:** Передача явно заданного прокси без `strategyId` приводит к потере имени стратегии `BYEDPI_SC_01` и её превращению в обезличенный `EXPLICIT`.
- **Файл:** [`SoundCloudProvider.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudProvider.kt#L580-L620)
- **Метод:** `fetchMetadata(context, url, proxyUrl)`
- **Статус исправления:** ✅ **ИСПРАВЛЕНО**. Маршрут передаётся с явным сохранением идентификатора стратегии.

### 3. ByeDPI Lifecycle (Цикл жизни ByeDPI)
- **Проблема:** При попытке повторного вызова `ByeDpiEngine.start()` во время уже активного процесса JNI возвращал ошибку `bind: Address already in use (-1)`. `NetworkRouteManager` ошибочно понижал рейтинг `BYEDPI_SC_01` и переключал на `BYEDPI_SC_02` / `BYEDPI_SC_03`.
- **Файлы:** [`NetworkRouteManager.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/network/NetworkRouteManager.kt#L1030-L1050), [`LibraryRepository.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/library/LibraryRepository.kt#L430-L455)
- **Статус исправления:** ✅ **ИСПРАВЛЕНО**. Добавлена проверка `if (engine.isRunning())` и readiness gate `SC_ROUTE_BYEDPI_READY`. Незапущенный процесс обрабатывается как `initialization_failure`, а не как сбой стратегии.

---

## 📋 РАЗДЕЛ 4. CURRENT FILE RESPONSIBILITIES (Зоны ответственности файлов)

| Файл | Ответственность в архитектуре | Статус |
| :--- | :--- | :--- |
| **`SoundCloudProvider.kt`** | Главная точка извлечения метаданных и скачивания треков через `yt-dlp` и ByeDPI прокси. | ✅ Стабилен |
| **`PlaylistDownloadOrchestrator.kt`** | Управление очередью плейлистов, `yt-dlp` flat resolution, prefetch окно метаданных. | ✅ Стабилен |
| **`NetworkRouteManager.kt`** | Выбор и активация DPI стратегий (`BYEDPI_SC_01`), обеспечение готовности SOCKS прокси. | ✅ Стабилен |
| **`ByeDpiEngine.kt`** | JNI-обёртка native демона ByeDPI (`libbyedpi.so`) на порту 10800. | ✅ Стабилен |
| **`RouteCacheManager.kt`** | Сохранение подтверждённых рабочих стратегий в SharedPreferences. | ✅ Стабилен |
| **`SoundCloudGatewayMetadataProvider.kt`** | Опциональный HTTP клиент серверного шлюза метаданных (возвращает `null` при пустом BASE_URL). | ⚠️ Опционален |
| **`SoundCloudMetadataResolver.kt`** | Резолвер ссылок веб-страницы SoundCloud. | ✅ Стабилен |
| **`SoundCloudDownloadEngine.kt`** | Координатор выполнения команд загрузки через `SoundCloudProvider`. | ✅ Стабилен |
| **`StorageManager.kt`** | Сохранение MP3/AAC аудиофайлов в публичный MediaStore хранилища Android. | ✅ Стабилен |

---

## 🏗️ РАЗДЕЛ 5. BUILD / APK CONFUSION (Устранение путаницы сборок)

### Почему возникла путаница при сборке и установке:
1. **Наличие соседней папки:** В родительской директории `Y:\AndroidDev\Projects\` расположена папка `soundclouddownload`, отличающаяся от текущей рабочей папки `soundclouddownload restore 23aug`.
2. **Пути выходных APK:**
   - Рабочий APK скомпилированного проекта находится строго по пути:
     `Y:\AndroidDev\Projects\soundclouddownload restore 23aug\app\build\outputs\apk\debug\app-debug.apk`
3. **Параметры приложения:**
   - **`applicationId`:** `com.codex.soundclouddownload`
   - **`Main Activity`:** `com.codex.soundclouddownload/.MainActivity`
4. **Правильная команда развёртывания:**
   ```bash
   .\gradlew assembleDebug
   adb uninstall com.codex.soundclouddownload
   adb install -r "app\build\outputs\apk\debug\app-debug.apk"
   adb shell am start -n com.codex.soundclouddownload/.MainActivity
   ```

---

## 🧪 РАЗДЕЛ 6. CURRENT TEST STATUS (Текущий статус проверок)

### Доказано и работает (YES):
- ✅ Стратегия `BYEDPI_SC_01` (`-s 1 -d 1 -o 1`) на порту `10800` работает устойчиво.
- ✅ Скачивание одиночных треков (например, `WHY U MAD`) с записью в MediaStore и Room DB.
- ✅ Загрузка обложек треков через `SESSION_PROXY` (`127.0.0.1:10800`).
- ✅ Разбор плейлистов `yt-dlp --flat-playlist -J` (проверено на `Chillhop Essentials Spring 2024` — 28 треков).
- ✅ Прохождение readiness gate `SC_ROUTE_BYEDPI_READY`.
- ✅ Отсутствие ложных переключений на `BYEDPI_SC_02` / `BYEDPI_SC_03` и исключение ошибок `bind: Address already in use`.

### В процессе / Требует расширенного прогона (NO / IN PROGRESS):
- ⏳ Полная последовательная загрузка аудио всех 28+ треков плейлиста за один прогон без обрывов сети со стороны сервера SoundCloud.

---

## 📜 РАЗДЕЛ 7. RULES FOR FUTURE CHANGES (Правила для будущих изменений)

> [!IMPORTANT]
> **КРИТИЧЕСКИЕ ПРАВИЛА ДЛЯ ИИ-АГЕНТОВ (CODEX / ANTIGRAVITY):**
> 1. **НЕ менять `ByeDpiEngine.kt`** без явной необходимости и предварительного согласования.
> 2. **НЕ менять `NetworkRouteManager.kt`** (особенно алгоритмы выбора порта 10800 и readiness gate).
> 3. **НЕ менять `YtDlpRuntimeManager.kt`** и параметры передачи прокси в `yt-dlp`.
> 4. **Перед любым изменением пайплайна** обязательно сверяться с эталонным файлом `recovered-SoundCloudProvider-12535.kt` и данным документом `PROJECT_CONTEXT_SOUNDCLLOUD.md`.

---

## 🏁 ФИНАЛ: 10 ФАЙЛОВ, КОТОРЫЕ НОВЫЙ AI ДОЛЖЕН ПРОЧИТАТЬ ПЕРВЫМИ

1. **[`AGENTS.md`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/.agents/AGENTS.md)** — Карта UI компонентов, `testTag`, команды ADB и сценарии автотестов.
2. **[`PROJECT_CONTEXT_SOUNDCLLOUD.md`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/PROJECT_CONTEXT_SOUNDCLLOUD.md)** — Настоящий документ (полная картина архитектуры, регрессий и правил).
3. **[`SoundCloudProvider.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudProvider.kt)** — Сердце интеграции с SoundCloud и `yt-dlp`.
4. **[`PlaylistDownloadOrchestrator.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/PlaylistDownloadOrchestrator.kt)** — Логика работы с плейлистами, очередью и prefetch метаданных.
5. **[`NetworkRouteManager.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/network/NetworkRouteManager.kt)** — Управление DPI стратегиями и готовностью прокси (`SC_ROUTE_BYEDPI_READY`).
6. **[`ByeDpiEngine.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/ByeDpiEngine.kt)** — JNI слой взаимодействия с низовым C-демоном ByeDPI.
7. **[`YtDlpRuntimeManager.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/YtDlpRuntimeManager.kt)** — Слой исполнения и сериализации команд `yt-dlp`.
8. **[`LibraryRepository.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/library/LibraryRepository.kt)** — Работа с медиатекой, обложками `SESSION_PROXY` и репликацией в Room.
9. **[`StorageManager.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/backend/StorageManager.kt)** — Взаимодействие с файловой системой Android через MediaStore API.
10. **[`MainActivity.kt`](file:///y:/AndroidDev/Projects/soundclouddownload%20restore%2023aug/app/src/main/java/com/codex/soundclouddownload/MainActivity.kt)** — Точка входа UI, подписки на состояния загрузки и обработка пользовательских команд.
