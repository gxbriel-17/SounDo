# Ambient Mesh Gradient — фирменный фон главной СаунДо 1.2

Refs #7, #8, #9, #12, #29. Дата: 2026-12-07.
Статус: техническая концепция и стартовые параметры по запросу владельца, не утверждённый production UI. Визуальную доводку утверждает @gxbriel-17 или его уполномоченный агент по [AGENTS.md §3.1](../../../AGENTS.md). Согласовать с [Morphing Search](./morphing-search-compose.md).

## 1. Что именно воспроизводим

Ambient Mesh Gradient / Blurred Shapes Gradient / Aurora Gradient. Референсы из обсуждения показывают наложение нескольких органичных цветных форм с сильным layer blur, после которого границы исчезают и остаётся мягкое неоднородное цветовое поле. Не путать с резкой светящейся волной, контуром, огнём, неоновым бордером, glassmorphism или обычным вертикальным двухцветным градиентом. Mesh Gradient — название визуального семейства, а не требование использовать настоящий mesh shader.

- Один полноэкранный фон позади UI, без собственного ввода, семантики или сетевых запросов.
- Основной тон — почти чёрный Dark; несколько крупных тёплых пятен у нижней границы, асимметрично перекрывающихся. Верхняя часть спокойная, центральная область текста и поиска достаточно тёмная. Можно сравнить вариант с пятнами сверху, если Ане ближе исходный референс.
- В idle видны «Найди свой звук.», подзаголовок, единая поисковая капсула и только «Вставить ссылку». Не добавлять «Популярное»/«Новинки». Две вкладки: Главная и Библиотека. Сохранить реальные настройки, очередь, mini-player, доступ к текущим функциям, рекламу и insets.
- При активном поиске фон приглушается, чтобы список был читабельным; не мешает результатам, загрузке, ошибкам и клавиатуре. Не превращать каждую строку в стеклянную карточку с blur.

## 2. Палитра и геометрия

Стартовые значения для прототипа Dark, не окончательные design tokens. Основной акцент существующей системы — #FF6B2C. Все координаты относительные к размеру области, радиус — доля её ширины. Центры за краем допустимы: это даёт мягкий подъём света снизу. Alpha — максимальная непрозрачность центра пятна при idle.

| Слой | Цвет | Центр x / y | Радиус от ширины | Alpha |
|---|---|---|---|---|
| Base | #0B0B0F | — | — | 1.00 |
| Deep warmth | #672015 | 0.26 / 0.99 | 1.05 | 0.72 |
| Burnt orange | #C8400C | 0.86 / 1.04 | 0.84 | 0.66 |
| Accent | #FF6B2C | 0.24 / 1.08 | 0.70 | 0.78 |
| Soft peach | #FFBA86 | 0.61 / 1.12 | 0.48 | 0.65 |

Каждое пятно имеет мягкий falloff: alpha центра → 55% от неё на 35% радиуса → 12% на 70% → 0 на 100%. Не рисовать жёсткие окружности и не использовать одинаковый радиус всех слоёв. Настраивать расположение, радиус, opacity и цвет отдельно; не увеличивать яркость всего экрана ради акцента.

Для Light/Mint использовать семантический фон текущей темы и отдельные согласованные tint-токены. Light — тёплый персиковый/кремовый haze с меньшей насыщенностью; Mint — мятно-зелёный haze. Не накладывать Dark-палитру на все темы. Приведённые Dark hex — только пример, не вводить вторую дизайн-систему. Проверить контраст текста (обычный текст >= 4.5:1, крупный >= 3:1), иконок/контролов и читаемость по всей области.

## 3. Выбор реализации

| Метод | Решение |
|---|---|
| Compose Canvas / drawWithCache + Brush.radialGradient | Основной: 3–4 перекрывающихся мягких пятна, без реального blur, без новых зависимостей, API 24+ |
| Статический заранее размытый небольшой asset | Резерв, если визуально нужен точный сложный профиль; декодировать один раз, не хранить полноэкранный bitmap для каждого состояния |
| graphicsLayer с анимацией alpha/translation | Возможный вариант для отдельного слоя после измерений; alpha может потребовать offscreen buffer, не считать бесплатным |
| RuntimeShader / AGSL | Только необязательный эксперимент API 33+, не базовая реализация; нужен fallback и измерение GPU |
| RenderEffect / Modifier.blur | Не использовать на корне, списке или каждый кадр. API 31+ и стоимость offscreen/blur; для данного эффекта не нужен |
| WebView, видео, GIF, Lottie, сторонний mesh engine | Не добавлять ради фонового эффекта |

Радиальные градиенты — визуальная аппроксимация Gaussian Blur, не точное математическое размытие фигур. Если результат не похож на референс, сначала изменить композицию и falloff, а не добавлять дорогой эффект.

## 4. Kotlin / Jetpack Compose: стартовая заготовка

Ниже самодостаточный эскиз Dark-фона, не скомпилированный в текущем проекте. Перед внедрением проверить версии Compose и существующие SoundoColors/Motion. В production заменить hardcoded palette параметрами дизайн-системы. Родитель предоставляет ограниченную область. Background должен быть отдельным sibling контента, не modifier всего экрана с LazyColumn.

```kotlin
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

@Immutable
data class AmbientPalette(
    val base: Color,
    val deep: Color,
    val burnt: Color,
    val accent: Color,
    val soft: Color
)

val AmbientDarkPrototype = AmbientPalette(
    base = Color(0xFF0B0B0F),
    deep = Color(0xFF672015),
    burnt = Color(0xFFC8400C),
    accent = Color(0xFFFF6B2C),
    soft = Color(0xFFFFBA86)
)

private val AmbientEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

@Composable
fun AmbientMeshBackground(
    palette: AmbientPalette,
    activeSearch: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    // Не читать intensity.value в composition или cache builder.
    // Меняется только draw-phase фонового узла.
    val intensity = animateFloatAsState(
        targetValue = if (activeSearch) 0.18f else 1f,
        animationSpec = if (reducedMotion) snap()
            else tween(
                durationMillis = if (activeSearch) 280 else 340,
                easing = AmbientEasing
            ),
        label = "ambientMeshIntensity"
    )

    Box(
        modifier.fillMaxSize().drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)

            fun spot(
                color: Color, x: Float, y: Float,
                radius: Float, peak: Float
            ): Brush = Brush.radialGradient(
                0f to color.copy(alpha = peak),
                0.35f to color.copy(alpha = peak * 0.55f),
                0.70f to color.copy(alpha = peak * 0.12f),
                1f to color.copy(alpha = 0f),
                center = Offset(w * x, h * y),
                radius = w * radius
            )

            val deep = spot(palette.deep, .26f, .99f, 1.05f, .72f)
            val burnt = spot(palette.burnt, .86f, 1.04f, .84f, .66f)
            val accent = spot(palette.accent, .24f, 1.08f, .70f, .78f)
            val soft = spot(palette.soft, .61f, 1.12f, .48f, .65f)

            onDrawBehind {
                drawRect(palette.base)
                val a = intensity.value.coerceIn(0f, 1f)
                if (a > 0.001f) {
                    drawRect(deep, alpha = a)
                    drawRect(burnt, alpha = a)
                    drawRect(accent, alpha = a)
                    drawRect(soft, alpha = a)
                }
            }
        }
    )
}
```

Принцип подключения:

```kotlin
Box(Modifier.fillMaxSize()) {
    AmbientMeshBackground(
        palette = themeAmbientPalette,
        activeSearch = searchPresentationIsDocked,
        reducedMotion = reduceMotion
    )
    // Существующий MorphingSearchLayout / Search screen.
    // Контент не должен перекрывать фон сплошной непрозрачной заливкой.
}
```

themeAmbientPalette, searchPresentationIsDocked и reduceMotion — условные переменные интеграции, не существующие API. Получать состояние из уже согласованного presentation state (#9/#29), а не из сетевых запросов, player ticks или списка результатов. Системный duration scale и reduced motion учитывать согласно фактической версии Compose и проверять на устройстве. Не менять глобальные настройки Android.

drawWithCache хранит Brush/геометрию, а не гарантированно готовый GPU bitmap; кеш инвалидируется при изменении размера, палитры или других зависимостей builder. Чтение анимации только в onDrawBehind не требует recomposition/layout из-за каждого кадра интенсивности, но перерисовка градиентов и GPU fill-rate всё равно стоят ресурсов. Alpha каждого пятна меняет их взаимное смешивание; это намеренная лёгкая аппроксимация, а не точное затухание готовой композиции. Не создавать Brush, Path, List, Bitmap, Shader или новые объекты в onDrawBehind на каждом кадре. Не читать progress плеера/скачиваний в фоне.

## 5. Motion spec

Стартовые значения для доводки, не измеренные оптимумы.

| Состояние / переход | Поведение |
|---|---|
| Idle | intensity 1.0, статичный фон по умолчанию |
| Focus / IME | Не запускать отдельную бесконечную анимацию; при необходимости один мягкий переход к 0.65, согласовать с layout/IME |
| Submit / morph | 1.0 → 0.18 за 280ms, easing (0.2,0.8,0.2,1); одновременно с перемещением поля 340ms |
| Loading / Results / Empty / Error | 0.18, без движения, без пульсации на каждый ответ провайдера |
| Повторный поиск | Не перезапускать фон, пока presentation state остаётся active |
| Clear / reset | 0.18 → 1.0 за 340ms, тот же easing |
| Reduced motion / duration scale 0 | Мгновенный переход, статичный фон |
| Библиотека / фон приложения / экран скрыт | Не выполнять фоновую анимацию |

Запрос запускается сразу по submit, не после завершения анимации. Не создавать запросы в animation effect. При отмене/повторном переходе анимация должна продолжаться от текущего значения без вспышки. Цвета при смене темы берутся из новой темы; плавный crossfade только если измерения оправдывают его.

### Опциональный Ambient Drift (только после статического baseline)

Если владелец или его агент выбирает живой фон, сначала показать статический вариант, затем один очень медленный «вдох» пятен. Предпочтение конечной анимации: 6–10 секунд на один мягкий цикл, амплитуда 6–12dp или 1–3% ширины, изменение интенсивности не более ±0.04, easing sine-like/ease-in-out. Не делать эффект похожим на мигающую подсветку. После цикла — остановиться. По умолчанию выключено.

Если отдельным решением будет выбран непрерывный drift, он допускается только в видимом idle при RESUMED, без IME/scroll, без reduced motion и при выключенном Battery Saver; остановить при уходе с экрана, начале поиска, потере видимости, включении экономии энергии. Не оставлять rememberInfiniteTransition в скрытой композиции. Учитывать актуальный lifecycle и системные настройки, не опрашивать их каждый кадр. При остановке сохранить или плавно вернуть позицию без скачка; в reduced motion сразу статично.

Для эксперимента использовать заранее созданные Brush и небольшую draw-phase translation (с запасом области/clip) либо отдельный graphicsLayer с overscan, не двигая весь UI. Не пересоздавать градиент/bitmap при каждом изменении центра; сравнить стоимость redraw и layer memory. Пример выше реализует только конечный fade; drift намеренно не включён, пока нет visual approval и измерений.

## 6. Производительность и бюджет

- Статический фон не должен сам инициировать кадры в idle. После конечного перехода нет активных animation jobs/tickers. Нет фоновых таймеров, IO, сетевых запросов и новых зависимостей.
- Ограничить 3–4 мягкими пятнами и одной базовой заливкой; по возможности уменьшить overdraw (например, ограничить область пятен нижней частью после проверки визуала). Если слабый GPU не справляется, снизить количество пятен до 2–3, уменьшить площадь эффекта или использовать статический asset.
- Не применять blur к LazyColumn, nav, тексту, обложкам и всему экрану. Не использовать saveLayer/полноэкранный offscreen без обоснования. Один RGBA-буфер 1080×2400 — примерно 9.9 MiB без накладных расходов; несколько слоёв быстро увеличивают память. Не обещать нулевую нагрузку GPU.
- Фон не подписывается на playback position, download progress, provider responses. Никакой новой работы на каждый элемент выдачи. Не трогать Room, MediaStore, файлы музыки, настройки, package/signing. #12 — сохранность данных при обновлении обязательна.
- Проверить Android 7+ без API 31/33-only эффектов; разные DPI, малые/высокие экраны, планшет, landscape, IME, mini-player, release ads, Dark/Light/Mint, RU/EN, accessibility.
- Свериться с GXBRIEL-Android-Quality-Kit-v5.0 и AGENTS.md; device actions только в согласованном scope.

## 7. Проверки перед production

Сравнить одинаковую release/profileable сборку, устройство, частоту экрана, яркость, dataset и сценарий: A — текущий фон/без эффекта, B — статический Ambient, C — конечный fade, D — drift только если предложен. Не сравнивать debug с release. Повторить несколько раз после прогрева; указать температуру/режим питания и разброс. Не выдавать FPS idle за scroll benchmark.

| Проверка | Что фиксировать |
|---|---|
| Idle 30–60s после перехода | Нет самостоятельно инициируемых кадров фонового узла/активной анимации; CPU/GPU и энергопотребление по возможности |
| Morph и повторный поиск | FrameTimingMetric, p50/p95/p99 frameOverrunMs, missed deadlines, время первого результата; отдельно slow/fast/empty/error |
| Активная прокрутка результатов + playback/download | Perfetto/FrameTimeline, jank, отсутствие фоновых animation ticks и лишних recomposition/layout |
| Память | PSS, graphics memory при доступности, аллокации/GC, отсутствие роста при многократном входе/выходе |
| Lifecycle | Back, смена вкладки, background/foreground, rotation, IME, Battery Saver, duration scale 0 |
| Visual QA | Реальные скриншоты всех тем, idle/results и видео перехода, сравнение с референсом, контраст |

Цель: отсутствие воспроизводимой регрессии относительно baseline в пределах разброса; статический idle без animation ticks. Frame budget при 60/90/120Hz примерно 16.7/11.1/8.3ms на кадр — ориентир, не гарантированный порог app CPU. Если есть регрессия, сначала убрать drift, затем сократить площадь/число пятен; не ухудшать поиск/скролл ради декора. Без реальных замеров статус NOT MEASURED.

## 8. Порядок работы агента

1. Синхронизировать master безопасно по AGENTS.md, прочитать #9/#8/#29 и текущие PR; не дублировать SearchCoordinator.
2. Попросить Аню прислать свои референсы и уточнить расположение свечения. Показать 1–2 статических варианта (нижний/верхний haze) с реальным UI, не сгенерированный скриншот вместо Preview.
3. После выбора довести палитру и falloff, затем подключить конечный fade к Morphing Search. Drift — отдельная опция, не обязательная часть 1.2.
4. После каждой значимой итерации показать Ане результат и спросить, устраивает ли он её, что изменить, есть ли новые референсы. Получить явное визуальное подтверждение, зафиксировать commit и проверки.
5. Production-реализация — отдельная рабочая ветка/PR по #9, технические проверки и #12 остаются обязательными. Не менять пользовательские данные или релизную конфигурацию.

Ссылки на API для проверки совместимости:
- https://developer.android.com/develop/ui/compose/graphics/draw/modifiers
- https://developer.android.com/develop/ui/compose/graphics/draw/brush
- https://developer.android.com/develop/ui/compose/performance/phases
- https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics

Документ основан на визуальных принципах показанных референсов; сторонние изображения не копируются в репозиторий. Код и параметры — проектная заготовка, не результат сборки или бенчмарка.
