# SoundCloud Downloader (СаунДо) — Agent Integration & Test Automation Guide

## Performance and device safety

Root AGENTS.md §§0 and 6.2 take precedence. Use the existing checkout, ordinary debug/QA build and existing tests for routine functional work; the benchmark package is required for benchmark measurements, not all QA. Do not create extra worktrees or APK variants without a concrete need. The root policy takes precedence for device access and user-data protection. For issue #48, use only `GXBRIEL-Android-Quality-Kit-v5.0/config/soundo-quality.json` and the isolated `com.gxbriel.soundo.benchmark` target. Root AGENTS.md §6.2 permits routine, non-destructive QA on owner-provided ADB-authorized phones and emulators without per-run or APK-hash approval. Check `adb devices -l`, select the exact serial with status `device`, and use that serial for connected commands. Never clear, uninstall, restore, or benchmark the production package `com.gxbriel.soundo` on a data-bearing installation; honor any explicit owner freeze.

Performance evidence must include the exact app commit and APK hash, device model/API/ABI, active refresh rate, fixture/scenario, compilation mode, iteration count, thermal/power context, and raw Macrobenchmark/trace outputs. No synthetic data, idle FPS, source scan, or debug build is a performance pass. All workstreams, including waveform performance and UI, are owned by `gxbriel-17`; his agents may implement and validate them under root AGENTS.md §§3–3.1. Coordinate concurrent edits.

This file provides reference information for AI agents (and automated test runners) interacting with, testing, or building this Android application.

## 📱 App Metadata
- **Package Name**: `com.gxbriel.soundo`
- **Main Activity**: `.MainActivity`
- **Full Activity**: `com.gxbriel.soundo/.MainActivity`
- **App Launch Command**:
  ```bash
  adb shell am start -n com.gxbriel.soundo/.MainActivity
  ```

---

## 🎯 UI Component Map & Accessibility Test Tags

All key interactive components in the app include Compose `testTag` and `semantics { contentDescription = "..." }` for deterministic automation.

| Component | `testTag` | `contentDescription` / Text | Interaction Notes |
| :--- | :--- | :--- | :--- |
| **Input Box** | `soundo_input_field` | `"Поиск в SoundCloud"` / `"https://soundcloud.com/…"` | Single-line text input. Click anywhere on card box to focus. |
| **Search Tab** | `segment_0` | `"Поиск"` | Switches input card to SoundCloud search mode. |
| **Link Tab** | `segment_1` | `"Ссылка"` | Switches input card to Direct Link paste mode. |
| **Download Tab (Nav)** | `nav_tab_0` | `"Скачать"` | Bottom nav tab to return to search/download home screen. |
| **Files Tab (Nav)** | `nav_tab_1` | `"Файлы"` | Bottom nav tab to view downloaded tracks in MediaStore. |
| **Settings Icon** | `settings_button` | `"Настройки"` | Top right header button to open settings overlay. |
| **Primary Action Button** | `btn_найти_трек` / `btn_скачать` | `"Найти трек"`, `"Скачать"`, `"Повторить"` | Triggers metadata fetch or file download. |

---

## ⚡ ADB Quick Actions for Agents

### 1. Focus & Enter Text
```bash
# Tap search input (by testTag or coordinates)
adb shell input tap 540 850

# Type search query (space encoded as %s)
adb shell input text "alan%swalker%sfade"

# Dismiss soft keyboard
adb shell input keyevent 111
```

### 2. Trigger Search/Download
```bash
# Press IME Search key directly (without searching for CTA button)
adb shell input keyevent 66
```

### 3. Clear Text & Paste
```bash
# Select all and delete text
adb shell input keyevent 29 --longpress
adb shell input keyevent 67
```

### 4. Dump UI Tree & Inspect Nodes
```bash
adb shell uiautomator dump /sdcard/dump.xml
adb pull /sdcard/dump.xml dump.xml
```

---

## 🏗 Build & Test Commands

- **Build Debug APK**:
  ```cmd
  .\gradlew assembleDebug
  ```
- **Update APK without removing app data**:
  ```cmd
  adb install -r app\build\outputs\apk\debug\app-debug.apk
  ```
- **UI regression tests on an existing QA installation**:
  - Use a disposable QA installation or explicit authorized upgrade fixture; no additional backup ceremony for ordinary non-destructive smoke. Always specify the intended device serial.
  - Build with `assembleDebugAndroidTest`, update the app and test APKs using `adb -s <serial> install -r`, then invoke `am instrument` directly with the selected regression test classes.
  - Do not use `connectedDebugAndroidTest` against a data-bearing installation: its installer/cleanup may uninstall packages after a signing mismatch.
  - Never bypass `INSTALL_FAILED_UPDATE_INCOMPATIBLE` by uninstalling or clearing data. Use the matching signing key or a separate disposable QA installation.
  - Test fixtures must own their MediaStore files and remove only those fixtures during cleanup.
- **Run Python UI Automated Flow**:
  ```cmd
  python test_exact_flow.py
  ```

---

## 🎨 UI Architecture & Permanent Design Invariants (DO NOT REVERT)

The following UI components, animations, and features are canonical specifications of SounDo:

1. **Continuous Morphing Fullscreen Player & Mini-Player**:
   - `UnifiedPlayerHost`: Single persistent `Surface` hosting the mini-player bar and continuous GPU-interpolating artwork cover that glides seamlessly between mini size (42dp) and an adaptive expanded size (up to 84% width, bounded by usable screen height and font scale). Expanded artwork and controls respect status/navigation bar insets.
   - Expand/collapse physics: Anchored vertical drag gestures with spring physics (`dampingRatio = 0.86f, stiffness = 420f`), pull down gesture to collapse (no close 'X' button in fullscreen player).
   - Bottom sheets: Dedicated `QueueSheet` and `SleepTimerSheet` bottom sheets.

2. **Themes**:
   - Three full themes: **Dark** (`SoundoDarkColorScheme`), **Light** (`SoundoLightColorScheme`), and **Mint** (`SoundoMintColorScheme`).
   - The Mint theme (`THEME_MINT = "mint"`, primary accent `#00C896`) is a permanent feature and must remain available across `SettingsRepository`, `SoundoDesignSystem`, and `SettingsSheet`.
   - Settings must use segmented choice rows (`CompactChoiceRow`) with active border/tint highlights for Theme and Language selection.

3. **Settings & Diagnostics**:
   - **Player start setting**: `showLastTrackOnStart` toggle in `SettingsSheet`.
   - **Network Diagnostic**: Interactive `NetworkLabScreen` in `ModalBottomSheet` displaying live timestamp of last test.
   - **Storage Cleanup**: Safe `deleteAllDownloadedAudio` with confirmation dialog targeting only `Music/SaunDo`.
   - **Structured Groups**: `SettingsGroup` cards with `SoundoRadius.medium` and consistent typography.

4. **Playlist Download WOW UI & Controls**:
   - **Overall Progress**: 6dp linear progress indicator with exact completion stats (`done из total · осталось · ошибок`).
   - **Live Active Track**: Highlighted card with 4dp linear progress indicator (0-100%), live transfer metrics (`⚡ speed`, `transferred/total MB`, `ETA`).
   - **Full Control Panel**: Interactive buttons for `Пауза / Продолжить` (`isPaused`), `Пропустить` (`skipCurrentDownload`), `Отменить` (`cancelDownload`), and `Повторить неудачные (N)`.

5. **Library Navigation & Tabs**:
   - Three segmented tabs: **Треки** (`Tracks`), **Плейлисты** (`Playlists`), and **Исполнители** (`Artists`).
   - Header subtitle format: `"Треков: <count>"` (e.g. `"Треков: 193"`).
   - **Artists Tab**: Groups tracks by artist name alphabetically (`String.CASE_INSENSITIVE_ORDER`), showing track count and drilling down into `ArtistDetailScreen` with play all, shuffle, and track list.

6. **Multi-Selection Mode**:
   - Long-press any track in the Library (or artist detail) to activate selection mode.
   - Selected tracks display an orange highlight (`SoundoColors.selectedFormatBackground` + `selectedFormatBorder`) and check icon.
   - Top `SelectionActionBar` provides live count `"Выбрано: N"`, `"Выбрать все"` / `"Снять выбор"`, bulk `"Удалить"` with confirmation dialog, and `"Отмена"`.

