# Tasks

## 1. Уменьшение длительности

- [x] 1.1 В `HistoryItemMotion.kt` заменить `HistoryItemDurationScale = 1.8` на `1.6`; в `HistoryItemMotionTest.kt` обновить независимые числовые ожидания длительности, значений и скорости на 1,6. Проверить командой `./gradlew.bat :app:testDebugUnitTest --tests com.example.citygame.ui.game.HistoryItemMotionTest` с настроенным JAVA_HOME. Проверку ограничить этим набором; адаптер, очередь и прокрутку не менять.

Отдельный `design.md` пропущен: изменение одной существующей константы не требует архитектурных решений. Коэффициент 1,6 — множитель исходной spring-анимации, а не фиксированные 1,6 секунды.
