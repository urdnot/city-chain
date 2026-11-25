# Результат

Дата: 2026-11-25.

История теперь показывает каждый принятый ход последовательно:

1. Штатная быстрая прокрутка к последнему уже показанному городу. Ожидающая запись ещё не входит в LazyColumn и отсутствует в accessibility-дереве.
2. Отдельный Reveal пары «город + страна»: fade-in и вертикальное раскрытие с прежним spring-растяжением 1,8 сдвигают показанные записи вверх внутри фиксированного окна.
3. Внутренний Commit передаёт готовый кадр обратно LazyColumn без повторного появления или второй видимой прокрутки.

`HistoryPresentation` хранит только представленный префикс, текущую фазу и поколение. Pending-очередь задаётся диапазоном индексов в принятой истории. Рост истории не отменяет текущую запись; следующая обрабатывается после неё. Движок и счёт не ждут завершения UI.

Оформление пары выделено в `HistoryCityPair`, Reveal — в `HistoryReveal.kt`. Источник semantics во время перехода один. Для строки выше viewport нижняя граница совпадает при Commit и после возврата в список. Ручной жест прерывает текущую визуальную работу, сохраняя pending-записи; приоритет жеста сохраняется даже при отпускании пальца до окончания Commit.

Удалены `HistoryScrollMotion.kt`, отдельные тесты множителя прокрутки и устаревший timeline-тест замедления. Ядро, координатор, AI-задержка, модель ходов, данные, DataStore и зависимости не менялись.

## Проверки

**6 JVM-тестов — успешно:** HistoryPresentationTest (2), HistoryItemMotionTest (4). Проверены baseline, append во время обеих фаз, порядок очереди, отмена устаревшего поколения, пересоздание presentation-состояния, сохранённое растяжение spring и отсутствие мутации векторов.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:GRADLE_USER_HOME = 'C:\Users\urdno\.gradle'
.\gradlew.bat :app:testDebugUnitTest --tests com.example.citygame.ui.game.HistoryPresentationTest --tests com.example.citygame.ui.game.HistoryItemMotionTest :app:assembleDebug :app:assembleDebugAndroidTest --offline --console=plain
```

Сборки успешны, новых предупреждений нет.

**9 связанных UI-сценариев — успешно**, на одном эмуляторе API 24 (`emulator-5554`):

| Класс | Проверенные методы |
| --- | --- |
| HistoryItemAnimationTest | scrollThenRevealEveryQueuedMoveWithoutDelayingScoreOrDuplicatingSemantics; gestureAndRecreationDoNotReplayAnEntryOrLoseQueuedMoves; tallEntryKeepsItsBottomAnchoredAcrossCommit |
| HistoryItemAnimationTest | appendedPairHasAnIntermediateFrameAndSettlesWithoutChangingOtherComponents; rapidAppendManualScrollAndNewSessionKeepHistoryWithMotionDisabled; portraitAndLandscapeAppendPreserveKeyboardFocusAndLayout |
| GamePresentationTest | historyEmptyOneTwoAppendAndReflowKeepFullNames; manualHistorySurvivesRecreation |
| CaptionHistoryPresentationTest | manualScrollMessageAndAppendPreserveHistoryAndLetterRange |

Запуски через `adb -s emulator-5554 shell am instrument -w -r -e class '<класс>#<метод>,...' com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner`. Фильтры и результаты сохранены в логах. Проверки запускались адресными группами; после последних изменений повторялись только связанные сценарии передачи высокой строки и быстрого жеста.

Подтверждено отсутствие новой записи в ScrollToTail, отдельное появление каждой из трёх очередных записей, немедленное обновление счёта до 1500, отсутствие pending-следующей записи до её очереди, доступность старых ходов, неизменная геометрия остальных компонентов, фокус/IME в обеих ориентациях, системный ноль и новая сессия. Высокая искусственная строка проверена отдельно: положение подписи страны до/после Commit совпало с допуском 1 px.

Статический GamePrototypeActivity при recreation заново загружает свой fixture; соответствующий тест сверяет новый supplied baseline, а не ожидает сохранения вручную подменённого fixture. Baseline из актуальной принятой истории без replay дополнительно проверен JVM-тестом; штатное владение игровой сессией во ViewModel не менялось.

## Материалы и границы

`build/design-previews/history-two-phase/` содержит логи сборки и адресных прогонов, кадры `two-phase-scroll`, `two-phase-reveal-first`, `two-phase-reveal-42/43/44`, `two-phase-commit-44`, `two-phase-tall-commit/idle`. Последовательность просмотрена визуально, включая совпадение конечного кадра слоя с обычным списком.

Телефон не использовался, его настройки не менялись. Короткая существующая IME-проверка временно меняет и восстанавливает только параметр аппаратной клавиатуры эмулятора. Полные языковые/тематические/устройственные матрицы и профилирование не запускались. Git-команды не выполнялись.
