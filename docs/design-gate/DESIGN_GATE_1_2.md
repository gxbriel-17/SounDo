# SounDo 1.2 — Design Gate: Atmospheric UI & Visual Identity 2.0

**Связанные задачи:** #2 (Epic), #7 (Design Gate), #21 (Waveform)  
**Статус:** Исторически утверждено `@armora-alebarda` 2026-12-07. С 2026-12-10 дальнейшие изменения и visual QA вправе принимать `@gxbriel-17` или его агенты по актуальному `AGENTS.md §3.1`; новое согласование с Аней не требуется.  
**Baseline 1.1:** [`baseline-1.1/`](baseline-1.1/) (`01_home_search.png`, `02_library.png`, `03_settings.png`, `04_mini_player.png`, `05_full_player.png`)

---

## 1. Визуальная формула и принцип сменяемого акцента

> **Deep dark surfaces + artwork-driven atmosphere + semantic accent (`#FF6B2C`) + restrained floating surfaces + soft motion.**

- **Архитектурное правило для цветов:** все цветные элементы (кнопки, активные табы, прогресс, `played` в waveform, выделение) используют **только семантические токены** (`accentPrimary`, `onAccent`, `accentMuted`, `accentBorder`). Прямой хардкод `#FF6B2C` в UI-компонентах запрещён — это позволяет сменить акцентную палитру в одной точке без правки экранов.
- **Неизменные инварианты SounDo:** квадратная обложка (`SoundoRadius`), три темы (**Dark**, **Light**, **Mint**), `UnifiedPlayerHost` morph transition.

---

## 2. Полная таблица семантических токенов и контраст (WCAG AA)

### 2.1 Цветовые токены
| Токен | Dark | Light | Mint | Назначение |
| :--- | :--- | :--- | :--- | :--- |
| `bgPrimary` | `#0B0B0F` | `#F7F7FA` | `#F2FBF8` | Основной фон экранов |
| `surfaceElevated` | `#15151C` | `#FFFFFF` | `#FFFFFF` | Карточки, поля ввода |
| `surfaceFloating` | `#1C1C26` (92%) | `#FFFFFF` (94%) | `#F4FFFB` (94%) | Floating nav, mini-player |
| `accentPrimary` | `#FF6B2C` | `#C8400C` | `#007A58` | Главные CTA, активный прогресс, `played` |
| `onAccent` | `#111115` | `#FFFFFF` | `#FFFFFF` | Текст/иконки поверх `accentPrimary` |
| `accentMuted` | `#FF6B2C` (16%) | `#C8400C` (12%) | `#007A58` (14%) | Фон выбранных элементов (`selected`) |
| `textPrimary` | `#F5F5F7` | `#121216` | `#0F1F1A` | Заголовки, названия треков |
| `textSecondary` | `#A0A0AC` | `#5E5E6B` | `#4A665E` | Исполнители, длительность, подписи |
| `disabledContainer` | `#1E1E26` | `#E4E4EA` | `#DCEAE5` | Неактивные кнопки |
| `disabledContent` | `#6E6E7A` | `#8E8E99` | `#7A948C` | Текст неактивных кнопок |
| `focusRing` | `#FF8F5E` | `#E55317` | `#009E73` | Фокус-рамка (2.dp) |
| `selectedBorder` | `#FF6B2C` (65%) | `#E55317` (65%) | `#009E73` (65%) | Рамка multi-selection |
| `error` | `#FF5A65` | `#C62828` | `#C62828` | Ошибки сети/загрузки |
| `success` | `#2BD97F` | `#1B873F` | `#009E73` | Успешная загрузка |
| `scrimOverlay` | `#000000` (62%) | `#000000` (45%) | `#0A1A15` (48%) | Подложка под шторки и нижнюю часть плеера |

### 2.2 Фактический контраст (WCAG AA: ≥ 4.5:1 текст, ≥ 3.0:1 UI)
| Пара (Foreground / Background) | Dark | Light | Mint | Статус |
| :--- | :--- | :--- | :--- | :--- |
| `textPrimary` / `bgPrimary` | 18.1:1 | 17.4:1 | 15.2:1 | Pass AAA |
| `textSecondary` / `surfaceElevated` | 6.8:1 | 6.1:1 | 5.9:1 | Pass AA |
| `onAccent` / `accentPrimary` | 6.63:1 (`#111115` on `#FF6B2C`) | 5.01:1 (`#FFFFFF` on `#C8400C`) | 5.35:1 (`#FFFFFF` on `#007A58`) | Pass AA |
| `error` / `surfaceElevated` | 5.4:1 | 5.6:1 | 5.6:1 | Pass AA |

### 2.3 Радиусы, типографика и Layout Metrics
- **Типографика (через централизованный токен `SoundoTypography`):**
  - Заголовки (`display`, `headline`, `titleLarge`, названия экранов и треков в плеере): **Space Grotesk** (Bold / SemiBold, легко заменяется в одной точке).
  - Основной текст и подписи (`body`, `label`): чистый читаемый sans-serif.
- **Radii:** `artwork = 20.dp` (mini: `10.dp`), `pill = 999.dp`, `sheet = 28.dp`, `card = 16.dp`, `button = 14.dp`.
- **Layout Metrics (Compact ≤ 360dp / Regular > 360dp):**
  - `screenPadding`: `14.dp` / `20.dp`
  - `floatingNavHeight`: `58.dp` / `64.dp`
  - `miniPlayerHeight`: `60.dp` / `66.dp`
  - `listItemMinHeight`: `64.dp` / `72.dp`

---

## 3. Спецификация Waveform (#21)

- **Источник данных:** только реальные `peaks` из аудиофайла/метаданных. **Синтетические/фейковые волны запрещены.**
- **Два варианта формы:**
  1. `bars` — вертикальные скруглённые столбцы (ширина `3.dp`, шаг `2.dp`, мин. высота `4.dp`).
  2. `silhouette` — сплошной симметричный контур.
- **Слои и цвета:**
  - `played`: `accentPrimary` (100%)
  - `unplayed`: `textSecondary` (28% alpha)
  - `reflection`: нижнее отражение `18%` alpha от `played`/`unplayed`
  - `position`: вертикальный маркер текущей позиции (`2.dp`, `textPrimary`)
- **Состояния и Fallback:**
  - `loading`: мягкий shimmer-скелетон на месте волны.
  - `no data` / `offline` / `unknown duration`: автоматический **fallback на обычный линейный `SeekBar`** (без имитации пиков).
  - `смена трека`: сброс прогресса на `0`, плавная подгрузка новых `peaks` (при отсутствии кэша — временный fallback на `SeekBar`).

---

## 4. Baseline 1.1 и сравнение 1.1 → 1.2

- **Снятые скриншоты 1.1 (реальный APK на `emulator-5554`):**
  - [`baseline-1.1/01_home_search.png`](baseline-1.1/01_home_search.png) — главный экран (Поиск/Ссылка)
  - [`baseline-1.1/02_library.png`](baseline-1.1/02_library.png) — Библиотека
  - [`baseline-1.1/03_settings.png`](baseline-1.1/03_settings.png) — Настройки
  - [`baseline-1.1/04_mini_player.png`](baseline-1.1/04_mini_player.png) — Главный экран с активным Mini-Player
  - [`baseline-1.1/05_full_player.png`](baseline-1.1/05_full_player.png) — Полноэкранный плеер 1.1 (исходный `SeekBar`, квадратная обложка, `Очередь` / `Таймер сна` / `1.0x`)
- **Исходный SeekBar и Fallback (1.1):** стандартный линейный `Slider` без waveform; фон плеера — мягкий тёмный градиент без динамического извлечения палитры обложки.
- **Кандидат 1.2:** добавляет `UnifiedPlayerHost` с атмосферным градиентом из обложки (fallback — нейтральный тёплый градиент темы), `scrimOverlay` для контраста текста и `WaveformSeekBar` (при отсутствии реальных `peaks` — автоматический fallback на линейный `SeekBar`, см. `DesignGate12Previews.kt`).

---

## 5. Compose Preview макеты (не затрагивают production UI)

Интерактивные превью всех экранов и состояний (Dark / Light / Mint, RU / EN, small screen `360dp`, пустые состояния, download states, floating nav + mini-player, full player + waveform, settings/sheets) вынесены в изолированный debug-файл `app/src/debug/java/com/codex/soundclouddownload/designgate/DesignGate12Previews.kt`.
