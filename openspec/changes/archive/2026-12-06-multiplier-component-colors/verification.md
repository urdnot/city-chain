# Проверка цветов множителя

5 декабря 2026 года. На CityGame_Manual_Standard_API24 (emulator-5588, 786 × 1704, 320 dpi) прошли все 11 тестов ScoreGainPresentationTest. Локально прошли 5 тестов CitiesPaletteTest. Оба debug APK собраны.

На снимках GamePrototypeActivity шкала заполнена наполовину, дуга занимает 40% окружности. Пиксели внутри кольца совпали с незаполненной шкалой, а пиксели дуги совпали с выделенной буквой в слове «Киев».

| Снимок | Кольцо и шкала | Дуга и буква | Надпись |
|---|---|---|---|
| [Светлая](light.png) | #D1D1D1 | #B3261E | #000000 |
| [Тёмная](dark.png) | #2E2E2E | #B3261E | #FFFFFF |
| [Школьная тетрадь](notebook.png) | #BEDAF4 | #AD4700 | #173E68 |

На [снимке короткой дуги](dark-short.png) запас равен 2 из 50. Красный участок различим сверху, но заметно слабее выделяется на тёмном кольце. Контраст дуги и кольца около 2,08 к 1. Белая надпись остаётся читаемой. Сохранено точное совпадение с цветом буквы.

Проверены крайние значения, смена темы, активный отсчёт с фиксированным временем и пауза. При начислении и штрафе тест сравнивает пиксели вне границ всплывающей суммы, включая красную дугу. После эффекта сравнивается весь индикатор. Это проверка отдельных кадров.

## Воспроизведение

После сборки установить оба APK на эмулятор перед запуском инструментальных тестов.

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest --tests "*CitiesPaletteTest" :app:assembleDebug :app:assembleDebugAndroidTest
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5588 shell am instrument -w -e boosterCapture ring -e class com.example.citygame.design.ScoreGainPresentationTest com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
& $adb -s emulator-5588 shell am start -S -W -n com.cosmicpickle.citychain/com.example.citygame.design.GamePrototypeActivity --ez scoreBar true --el score 3300 --es theme notebook --ei previewOrientation 1
```

Для остальных тем подставить light или dark. Тест сохраняет dark-short.png в каталоге score-gain-issues внешнего хранилища приложения.
