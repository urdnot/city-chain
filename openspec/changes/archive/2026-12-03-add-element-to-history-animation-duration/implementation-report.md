# Результат

Дата: 2026-11-25. Автопрокрутка истории использует локальный `MotionDurationScale`: родительская шкала умножается на `HistoryScrollDurationScale = 1.8f` только на время `animateScrollToItem`.

Первый показ, ручная прокрутка, item-spec и их множитель 1,8 сохранены. Локальная шкала читает актуальное значение родителя, сохраняет системный ноль и восстанавливает контекст после блока/ошибки. Зависимости, ядро, координатор и данные не изменялись.

## Проверки

- **6 JVM-тестов прошли:** 2 проверки локального контекста и 4 существующие проверки item motion. Проверены родительские шкалы 1/2/0, отсутствие родителя, изменение значения во время блока, возврат результата и восстановление контекста при ошибке.
- **3 адресных UI-теста прошли** на `emulator-5554`, API 24: timeline заполненной истории, промежуточные/конечные кадры и неизменная геометрия, быстрые добавления/новая сессия/ручная прокрутка/нулевая длительность.
- Для проверки активного времени существующий timeline-тест уточнён до шага 16 мс и отдельно дважды успешно запущен на той же фикстуре. Контрольная родительская шкала `0.5555556` компенсирует локальный множитель до 1; обычная шкала 1 даёт итоговый множитель 1,8. Это тестовая настройка контекста, системные параметры не меняются.
- По дискретным замерам активное движение занимает 48 мс в контроле и 96 мс после замедления. Ожидание по коэффициенту — 86,4 мс; разница 9,6 мс укладывается в один кадр 16 мс. Начальные 48 мс подготовки исключены из сравнения. Точный множитель контекста отдельно подтверждён JVM-тестами.
- Debug APK и androidTest собраны успешно, новых предупреждений нет. Просмотрен промежуточный кадр прокрутки. Полные матрицы IME/языков/тем/устройств не запускались, телефон не использовался, Git-команды не выполнялись.

## Команды

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:GRADLE_USER_HOME = 'C:\Users\urdno\.gradle'
.\gradlew.bat :app:testDebugUnitTest --tests com.example.citygame.ui.game.HistoryScrollMotionTest --tests com.example.citygame.ui.game.HistoryItemMotionTest :app:assembleDebug :app:assembleDebugAndroidTest --offline --console=plain
```

Для UI использовался `adb -s emulator-5554 shell am instrument -w -r` с runner `com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner` и фильтром трёх методов `HistoryItemAnimationTest`: `filledHistoryScrollTimeline`, `appendedPairHasAnIntermediateFrameAndSettlesWithoutChangingOtherComponents`, `rapidAppendManualScrollAndNewSessionKeepHistoryWithMotionDisabled`.

Контрольный timeline запущен с `-e historyTimingParentScale 0.5555556 -e historyTimingLabel reference`; итоговый — с `-e historyTimingLabel slow-final`. После уточнения шага повторялись только эти два коротких замера; production-код не менялся.

## Материалы

`build/design-previews/history-autoscroll-duration/`: reference.json, slow-final.json, comparison.json, логи сборки и UI-прогонов, scroll-mid.png и scroll-end.png.
