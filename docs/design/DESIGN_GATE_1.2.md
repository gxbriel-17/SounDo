# SounDo 1.2 — Design Gate: Atmospheric UI & Visual Identity 2.0

**Issue:** [#7](https://github.com/gxbriel-17/SounDo/issues/7) (Parent Epic: [#2](https://github.com/gxbriel-17/SounDo/issues/2))
**Scope:** Концепция Atmospheric UI, эволюция дизайн-системы, макеты всех экранов, Near-SoundCloud Waveform + Fallback Seekbar (#21–#23).
**Reference:** `docs/design/references/db5cad5523f791c5cda40daf0ebe50ef.jpg` (используются принципы композиции, без копирования зелёного акцента, круглого кропа обложки или iOS-хрома).
**Interactive Mockup:** `docs/design/mockups_1_2.html`

---

## 1. Визуальная формула и инварианты

> **Deep dark surfaces + artwork-driven atmosphere + orange identity (`#FF6B2C`) + restrained floating surfaces + soft motion**

Обязательные инварианты из 1.1 (не нарушаются):
- **Фирменный акцент:** `#FF6B2C` в Dark и Light; `#00C896` в **Mint** (`THEME_MINT = "mint"`).
- **Обложки треков:** квадратные со скруглением `SoundoRadius.artwork` (`20.dp` в Full Player, `12.dp` в карточках и `10.dp` в Mini-Player). Круглый кроп не используется.
- **Темы и языки:** полная паритетность **Dark / Light / Mint** и **RU / EN**.
- **Навигация и плеер:** `UnifiedPlayerHost` с непрерывным морфингом обложки (42dp ↔ до 84% ширины экрана), свайп вниз для сворачивания (без кнопки `✕`), `QueueSheet` и `SleepTimerSheet`.
- **Производительность:** запрещены `blur` и IO-операции в строках `LazyColumn`, прогресс-тики не пробрасываются в корень Compose; тяжёлые эффекты (Ambient Glow, Waveform) ограничены плеером и кешируются.

---

## 2. Эволюция дизайн-токенов (`SoundoDesignSystem.kt`)

### 2.1 Цветовые токены (дополнения к существующим)
| Токен | Dark | Light | Mint | Назначение |
| :--- | :--- | :--- | :--- | :--- |
| `appBackground` | `#0B0B0F` | `#F6F2ED` | `#F4FAF8` | Основной фон |
| `surface` | `#15151B` | `#FFFFFF` | `#FFFFFF` | Карточки, листы |
| `surfaceElevated` | `#1B1B22` | `#F0ECE7` | `#E7F4EF` | Сегмент-контролы, чипы |
| `floatingSurface` *(new)* | `#191922` (92% alpha) | `#FFFFFF` (94% alpha) | `#FFFFFF` (94% alpha) | Floating Bottom Nav & Mini-Player |
| `floatingBorder` *(new)* | `#FFFFFF` (8% alpha) | `#17181B` (8% alpha) | `#101820` (8% alpha) | Тонкая окантовка парящих панелей |
| `primary` | `#FF6B2C` | `#FF6B2C` | `#00C896` | Основной акцент |
| `artworkGlowAlpha` *(new)* | `0.36f` | `0.18f` | `0.20f` | Интенсивность Ambient Glow в Full Player |

### 2.2 Типографика, радиусы и отступы
- Сохраняются `SoundoSpacing` (`4, 8, 10, 14, 18, 22, 30 dp`), `SoundoRadius` (`12, 18, 24, 20 dp`) и `SoundoTypography` (`screenTitle 24sp`, `playerTitle 20sp`, `sectionTitle 18sp`, `cardTitle 15sp`, `body 14sp`, `caption 12sp`).
- Для плавающей навигации и капсульных фильтров добавляется `SoundoRadius.pill = 999.dp`.

### 2.3 Motion (`SoundoMotion`) — Apple-like физика
- `PlayerSpring`: `spring(dampingRatio = 0.86f, stiffness = 400f)` — морфинг mini ↔ full player.
- `MorphSearchSpring` *(new)*: `spring(dampingRatio = 0.85f, stiffness = 420f)` — раскрытие поисковой панели и появление прогрессивных результатов.
- `FluidPillSpring` *(new)*: `spring(dampingRatio = 0.78f, stiffness = 480f)` — скольжение индикатора в капсульных переключателях (`Поиск / Ссылка`, `Треки / Плейлисты / Исполнители`).
- `PressScale`: `0.97f` с `FastFloatSpec` (120ms) + синхронный `SoundoHaptics`.

---

## 3. Спецификация экранов

### 3.1 Главный экран: Search / Link & Progressive Results
- **Header:** заголовок `"СаунДо"` / `"SounDo"` + кнопка настроек (`44.dp`, `settings_button`).
- **Fluid Segmented Control:** капсульный переключатель `Поиск` (`segment_0`) / `Ссылка` (`segment_1`) со скользящей подложкой.
- **Morphing Search Card:** единый контейнер с полем ввода (`soundo_input_field`, `56.dp`), кнопкой вставки/очистки и CTA-кнопкой (`Найти трек` / `Скачать`).
- **Progressive Results:** результаты от быстрых источников (Hitmo, RuTube) появляются сразу по готовности без блокировки экрана; пока остальные источники догружаются, отображается компактный индикатор в шапке выдачи.
- **Состояния:**
  - *Empty / Idle:* чистый экран без фальшивых рекомендаций, быстрый доступ к недавним запросам (чипы).
  - *Error / Network:* карточка с понятным сообщением и кнопкой `Повторить` / ссылкой на `NetworkLabScreen`.

### 3.2 Download States (Single & Playlist WOW UI)
- **Single Track:** карточка с выбором формата (`MP3`, `M4A`, `OPUS`) с оранжевым выделением (`selectedFormatBackground` + `selectedFormatBorder`), прогресс-бар и статус сохранения в `Music/SaunDo`.
- **Playlist Download WOW UI:**
  - Общий прогресс (`6.dp` linear bar) + точная статистика (`done из total · осталось · ошибок`).
  - Активный трек в выделенной карточке: `4.dp` linear bar (`0–100%`), метрики в реальном времени (`⚡ speed`, `transferred/total MB`, `ETA`).
  - Полная панель управления: `Пауза / Продолжить`, `Пропустить`, `Отменить`, `Повторить неудачные (N)`.

### 3.3 Библиотека (`Library`) & Floating Navigation
- **Header:** `"Моя музыка"` / `"My Music"` + подзаголовок `"Треков: <count>"`.
- **Капсульные табы:** `Треки` · `Плейлисты` · `Исполнители` (сортировка исполнителей `CASE_INSENSITIVE_ORDER`, переход в `ArtistDetailScreen`).
- **Multi-Selection Mode:** долгий тап по треку включает режим выбора (`SelectionActionBar`: `"Выбрано: N"`, `"Выбрать все"` / `"Снять выбор"`, `"Удалить"` с подтверждением, `"Отмена"`).
- **Floating Bottom Navigation:** парящая капсула с `16.dp` горизонтальным отступом и учётом `navigationBarsPadding()` + `imePadding()` + высоты баннера рекламы в release.

### 3.4 Mini-Player & Fullscreen Atmospheric Player (`UnifiedPlayerHost`)
- **Mini-Player:** парящая карточка над Floating Bottom Nav, квадратная обложка `42.dp` (`10.dp` радиус), название/исполнитель, Play/Pause, тонкая полоса прогресса внизу.
- **Fullscreen Player:**
  - **Ambient Artwork Glow:** радиальный градиент на фоне из кешированной палитры обложки (fallback на `primary` с низкой прозрачностью при отсутствии обложки).
  - **Обложка:** квадратная, до `84%` ширины (ограничена высотой экрана и `fontScale`), скругление `20.dp`, мягкая тень.
  - **Near-SoundCloud Waveform (#21–#23):**
    - `Canvas`-рендерер по **реальным peaks** трека (вертикальные столбцы: проигранная часть — `primary`, непроигранная — `onSurfaceVariant` 30% alpha).
    - **Scrubbing UX:** при перетаскивании пальцем столбец под пальцем подсвечивается, обновляется превью времени, срабатывает лёгкий haptic-тик.
    - **Fallback Seekbar:** если реальные peaks недоступны или ещё декодируются, плавный кроссфейд на классический `SoundoPlayerTimeline` (без фейковых/рандомных баров).
  - **Controls:** Shuffle, Prev, крупная кнопка Play/Pause (`64.dp`, `primary`), Next, Queue (`QueueSheet`) + Sleep Timer (`SleepTimerSheet`).

### 3.5 Settings & Sheets
- `SettingsGroup` карточки со скруглением `SoundoRadius.medium` (`18.dp`).
- `CompactChoiceRow` с активной рамкой для тем (**Dark / Light / Mint**) и языка (**RU / EN**).
- Переключатель `showLastTrackOnStart`, запуск `NetworkLabScreen` (с live timestamp последнего теста), безопасная очистка `Music/SaunDo` с диалогом подтверждения.

---

## 4. Адаптивность, доступность и релизные ограничения

- **Small screens (<360dp) & Large Font (`fontScale >= 1.3`):** размер обложки в Full Player сжимается пропорционально доступной высоте (`usableHeight`), подписи не обрезаются в одну строку на критичных кнопках.
- **Контраст и TalkBack:** минимальный контраст текста `>= 4.5:1`, все интерактивные элементы сохраняют `testTag` и `contentDescription` из `.agents/AGENTS.md`.
- **Release Ads:** рекламный баннер в release размещается над/под контентом без перекрытия `FloatingBottomNav`, `UnifiedPlayerHost` и последнего элемента `LazyColumn`.
