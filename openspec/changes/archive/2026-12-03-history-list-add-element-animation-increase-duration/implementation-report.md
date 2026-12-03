# Реализация увеличения длительности анимации истории

Дата: 2026-11-25.

## Результат

Появление и размещение пары «город + страна» растянуты во времени в **1,8 раза**. `HistoryItemMotion.kt` содержит локальный адаптер конечной спецификации: длительность умножается на 1,8, время выборки и скорость делятся на 1,8. Векторы скорости делегата не изменяются. Используются те же исходные spring-параметры, подтверждённые по установленному Compose Foundation 1.10.4: stiffness MediumLow (400), стандартное damping, для размещения — IntOffset.VisibilityThreshold.

В `PositionedCityHistory` изменены только fadeInSpec и placementSpec у `animateItem`. Fade-out, код автопрокрутки, MotionDurationScale, ключи, размеры и внутренний graphicsLayer сохранены. Ядро, координатор, AI-задержка, анимация очков, зависимости и DataStore не изменены.

Полный видимый переход заполненной карусели не обязан быть на 80% длиннее: по решению пользователя автопрокрутка сохраняет свой темп, множитель относится к собственным эффектам элемента.

## Проверки

**4 JVM-теста — успешно:** baseline defaults, коэффициент длительности, значения и скорости Float/IntOffset на соответствующих временах, ненулевая начальная скорость, отдельный буфер скорости и отсутствие мутации делегата.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:GRADLE_USER_HOME = 'C:\Users\urdno\.gradle'
.\gradlew.bat :app:testDebugUnitTest --tests com.example.citygame.ui.game.HistoryItemMotionTest --offline --console=plain
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --offline --console=plain
```

Сборки успешны, новых предупреждений нет.

**3 адресных Android-теста — успешно** на одном эмуляторе API 24 (`emulator-5554`):

- `filledHistoryScrollTimeline`: одинаковая заполненная фикстура до подключения новых specs и после; 30 замеров с шагом 32 мс до 960 мс. Индексы, смещения и высоты строк **совпали во всех 30 замерах**.
- `appendedPairHasAnIntermediateFrameAndSettlesWithoutChangingOtherComponents`: промежуточные и конечные кадры короткой и заполненной истории, неизменная геометрия остальных компонентов. Горизонт кадров элемента расширен пропорционально коэффициенту: 22 кадра вместо 12, шаг 16 мс.
- `rapidAppendManualScrollAndNewSessionKeepHistoryWithMotionDisabled`: быстрые добавления, отмена текущей прокрутки новым обновлением, ручная прокрутка, сообщение без нового хода, новая сессия и нулевая шкала движения.

Команда после установки собранных APK:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5554 shell am instrument -w -r -e historyTimingLabel after -e class 'com.example.citygame.design.HistoryItemAnimationTest#filledHistoryScrollTimeline,com.example.citygame.design.HistoryItemAnimationTest#appendedPairHasAnIntermediateFrameAndSettlesWithoutChangingOtherComponents,com.example.citygame.design.HistoryItemAnimationTest#rapidAppendManualScrollAndNewSessionKeepHistoryWithMotionDisabled' com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
```

Для исходного замера та же timeline-проверка запускалась на прежней реализации с `-e historyTimingLabel before`. Сравнение JSON выполнено отдельно с требованием полного равенства последовательностей. Дополнительно просмотрен промежуточный кадр пары «город + страна».

## Материалы и границы

`build/design-previews/history-duration/`: before.json, after.json, comparison.json, логи сборки/JVM/UI и подпапка history-item-animation с кадрами текущего прогона. Итоговые кадры — append-1/2-frame-1…22 и settled; старые early-снимки из предыдущего изменения не являются доказательством этого прогона.

Телефон не использовался, его настройки не менялись. Полная матрица IME, языков, тем и устройств не запускалась. Git-команды не выполнялись.
