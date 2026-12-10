# Morphing Search — перенос интерактивного прототипа в Jetpack Compose

Refs #9, #7. Владелец одобрил направление и попросил сохранить код понравившегося интерактивного перехода. Визуальную доводку утверждает @gxbriel-17 или его уполномоченный агент по AGENTS.md §3.1.

## Оригинал

Откройте [morphing-search.html](./morphing-search.html) локально в браузере. Это самостоятельная адаптация HTML/CSS/JS из чата: сохранены исходная геометрия, цвета, easing, timing и демонстрационные треки; убраны привязки к ChatGPT, добавлены CSS-переменные, form submit и отдельная кнопка повторного показа. Это не production UI, не поиск и не WebView для APK.

| Параметр | Значение в демо |
|---|---|
| Позиция idle / active | 46% высоты / 57px от верха |
| Перемещение | 340ms |
| Easing | cubic-bezier(.2,.8,.2,1) |
| Исчезновение intro | 200ms fade + 320ms translateY(-25px) |
| Появление результатов | 220ms fade + 300ms translateY(17px → 0) |
| Задержка появления | 120ms |
| Капсула | 52px height, 28px radius, 88% ширины |
| Свечение | 0 0 30px #f86a2120, исчезает при submit |
| Акцент | #FF6B2C |

## Нативная заготовка (не production-код)

Ниже — перенос принципа в Compose, а не буквальный порт HTML. Вставлять после аудита актуальных composables, токенов, версий Compose и контрактов поиска. Не создавать параллельный SearchEngine или ViewModel. Размеры в dp и реальные insets подбираются на устройстве; 57dp здесь соответствует макету с шапкой внутри области. Если шапка уже снаружи, изменить dockedTop. Родитель предоставляет ограниченную по высоте область, учитывающую навигацию, рекламу, mini-player и IME. Код не компилировался в проекте и не является проверенным PR.

```kotlin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

private object SearchMorphMotion {
    const val MoveMs = 340
    const val IntroFadeMs = 200
    const val IntroSlideMs = 320
    const val ResultsFadeMs = 220
    const val ResultsSlideMs = 300
    const val ResultsDelayMs = 120
    val Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    val FieldHeight = 52.dp
    val DockedTop = 57.dp
    val ResultsGap = 16.dp
    val IntroOffset = 25.dp
    val ResultsOffset = 17.dp
}

@Composable
fun MorphingSearchLayout(
    active: Boolean, // explicit presentation state, NOT results.isNotEmpty()
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    intro: @Composable () -> Unit,
    searchField: @Composable () -> Unit,
    resultsContent: @Composable () -> Unit
) {
    val m = SearchMorphMotion
    val density = LocalDensity.current
    val introPx = with(density) { m.IntroOffset.roundToPx() }
    val resultsPx = with(density) { m.ResultsOffset.roundToPx() }

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val availableTop = (maxHeight - m.FieldHeight).coerceAtLeast(0.dp)
        val dockedTop = m.DockedTop.coerceAtMost(availableTop)
        val idleTop = (maxHeight * 0.46f).coerceIn(dockedTop, availableTop)
        val transition = updateTransition(active, label = "searchMorph")
        val fieldTop by transition.animateDp(
            transitionSpec = { tween(m.MoveMs, easing = m.Easing) },
            label = "searchFieldTop"
        ) { docked -> if (docked) dockedTop else idleTop }

        AnimatedVisibility(
            visible = !active,
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(top = maxHeight * 0.29f),
            enter = fadeIn(tween(m.IntroFadeMs)) +
                slideInVertically(tween(m.IntroSlideMs)) { -introPx },
            exit = fadeOut(tween(m.IntroFadeMs)) +
                slideOutVertically(tween(m.IntroSlideMs)) { -introPx }
        ) {
            intro()
        }

        // Stable destination: only this container fades/slides.
        // Do not animate every LazyColumn row on each search.
        AnimatedVisibility(
            visible = active,
            modifier = Modifier.fillMaxSize().padding(
                top = dockedTop + m.FieldHeight + m.ResultsGap
            ),
            enter = fadeIn(tween(m.ResultsFadeMs, m.ResultsDelayMs)) +
                slideInVertically(
                    tween(m.ResultsSlideMs, m.ResultsDelayMs)
                ) { resultsPx },
            exit = fadeOut(tween(180)) +
                slideOutVertically(tween(220)) { resultsPx }
        ) {
            resultsContent() // existing Loading / Results / Empty / Error
        }

        // ONE field in a stable composition slot, never swap two TextFields.
        // Offset lambda reads animation state during placement.
        Box(
            Modifier.align(Alignment.TopCenter)
                .offset { IntOffset(0, fieldTop.roundToPx()) }
                .fillMaxWidth(0.88f)
                .height(m.FieldHeight)
                .zIndex(1f)
        ) {
            searchField()
        }

        Box(Modifier.align(Alignment.TopCenter).zIndex(2f)) {
            header()
        }
    }
}
```

## Подключение существующего поиска

- active=false только для idle; active=true для Searching, Results, Empty и Error. Не возвращать поле в центр при пустом ответе или ошибке.
- В текущем submit handler: проверить query, установить active=true и сразу вызвать существующий callback поиска. Не ждать 340ms, не запускать запрос из animation effect. Повторный поиск не меняет active.
- Сохранить одно состояние текста/selection, один IME Search callback, отмену устаревших запросов по существующему контракту. Clear/Back возвращают в idle согласно согласованному UX, не сбрасывая скачивания и плеер.
- Согласовать клавиатуру, фокус и insets: не переносить поле в другой composition slot. Проверить малые экраны; если доступной высоты мало, использовать компактный layout вместо наложения intro/шапки.
- Стиль капсулы, gradient/glow и изменение цвета рамки взять из существующей дизайн-системы. В демо box-shadow — CSS; в Android не переносить как тяжёлый per-frame blur. Предпочесть статический radial Brush, мягкий градиент и анимируемую alpha локального слоя. Согласовать reduced motion и системный duration scale.
- Навигация, mini-player, режим ссылки, реальные обложки, качество, прогресс, network prompt и release ads остаются существующими компонентами. Не копировать демонстрационные данные в production.

## Как докручивать

Сначала воспроизвести переход из HTML с минимальными изменениями. Затем отдельно настраивать MoveMs, Easing, ResultsDelayMs, смещение и glow, показывая Ане видео/скриншоты после каждой значимой итерации. Не вводить бесконечные эффекты и не перерисовывать выдачу из-за progress ticks плеера. Проверить slow/fast search, repeat, empty/error, reset, IME, accessibility, Dark/Light/Mint и 60/90/120Hz на доступных устройствах. Сравнить release/profileable с baseline; результаты не заявлять без измерений. Для production — отдельная рабочая ветка и PR по #9, согласование общих файлов с #8/#10/#11.
