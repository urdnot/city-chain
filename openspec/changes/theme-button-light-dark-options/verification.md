# Проверка theme-button-light-dark-options

Дата: 2026-11-23. Реализация завершена; визуальное утверждение пользователем ещё не получено. Изменение не архивировано.

## Результат

- T переключает одну общую тему на меню, рекордах и игре; диалоги наследуют её.
- Выбор хранится отдельным `theme_mode` в существующем DataStore. Игра/команды/каталог от темы не зависят. Запись последовательная, оптимистичная, с тихой ошибкой и защитой от старых эмиссий.
- Тема восстанавливается до первого основного экрана. Проверен полный force-stop/новый процесс: dark восстановлен; после проверки на эмуляторе возвращён light, исходные UK / Medium сохранены.
- Чёрный/белый и серые инвертируются, `#B3261E` сохранён. Размеры/шрифты/отступы не зависят от темы.
- LocalContentColor явно задаётся для игрового экрана; фон верхнего уровня покрывает область под status bar. Цвет системных значков настроен отдельно для Activity и Dialog.

## Автоматические проверки

| Набор | Итог |
| --- | --- |
| AppearanceSettingsTest | 5/5 |
| CitiesPaletteTest | 2/2 |
| ImeCacheRepositoryTest | 4/4 |
| SettingsPreferencesTest | 4/4 |
| SettingsRepositoryTest | 10/10 |
| EnglishResourcesTest, UkrainianReadinessTest | 2/2 |
| ThemeActivityTest, ThemePresentationTest, API 24 | 5/5 |
| Адресная регрессия меню/рекордов/игры/диалогов, API 24 | 6/6 |
| Повтор allScreensKeepBoundsAndDialogInheritsAppearance, API 36 | 1/1 |

Итого: 27 JVM + 11 уникальных Android-проверок; одна Android-проверка дополнительно повторена на телефоне. Пропусков и ошибок в окончательных прогонах нет. Debug, debugAndroidTest и release собираются. Проверка OpenSpec `--strict` проходит. Полная квалификация каталога и несвязанные игровые/IME-матрицы не запускались.

Сценарии новых UI-тестов: точное равенство Rect до/после переключения, фокус/реальная открытая IME/выделение/черновик/сессия/кэш высот, сохранение прокрутки истории, RU/EN/UK при fontScale 1.5, ландшафт, переключение во время Starting без второй операции, наследование темы диалогом, пересоздание Activity, видимость белого счёта на чёрном фоне.

Выбранные существующие UI-тесты:

- MainMenuPresentationTest: referenceOrderAndEqualWidthsAndReachableReady, minimumTouchTargetsAndHeading.
- HighScoresPresentationTest: tenRowsFitAndColumnsAlign, headerAndRowsHaveAccessibleSemantics.
- GamePresentationTest: baselineGeometryAccessibilityAndDistinctCallbacks.
- CompletionDialogPresentationTest: phasesExposeStatusAndOnlyAllowedActions.

## Команды и журналы

Рабочий каталог — корень проекта; перед Gradle задан `JAVA_HOME=C:/Program Files/Android/Android Studio/jbr`.

```text
gradle :app:testDebugUnitTest --tests '*AppearanceSettingsTest' --tests '*CitiesPaletteTest' --tests '*SettingsPreferencesTest' --tests '*ImeCacheRepositoryTest' --tests '*SettingsRepositoryTest' --tests '*EnglishResourcesTest' --tests '*UkrainianReadinessTest' :app:assembleRelease --console=plain
gradle :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s emulator-5554 shell am instrument -w -r -e class com.example.citygame.session.ThemeActivityTest,com.example.citygame.design.ThemePresentationTest com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
openspec validate theme-button-light-dark-options --strict
```

Журналы находятся в `build/design-previews/theme-button-light-dark-options/`: `final-build.log`, `build-ui.log`, `build-ui-tests.log`, `android-tests-final.log`, `regression-ui.log`, `phone-test.log`, `unit-summary.json`, `restart-check.json`. Первоначальные промежуточные журналы сохранены; первоначальный неверный тест ожидал контраст красного ниже 3:1, затем исправлен на фактическое ограничение для обычного текста 4.5:1.

## Снимки и среды

Эмулятор `CityGame_Manual_Standard_API24`: 786×1704 px, 320 dpi, fontScale 1.0; ландшафт 1704×786. В локальной Compose-проверке RU/EN/UK установлен fontScale 1.5, системная настройка шрифта не менялась. Итерация 002. `preview-metadata.json` содержит размеры и параметры снимков.

Папка `build/design-previews/theme-button-light-dark-options/`:

- `production-menu-light.png`, `production-menu-dark.png`, `production-dark-after-restart.png` — основной экран установленного приложения на эмуляторе, UK / Medium; проверка сохранения темы.
- `production-game-light.png`, `production-game-dark.png` — настоящий игровой экран с подключённым каталогом, UK.
- `theme-preview/` — светлые/тёмные пары меню, рекордов, игры без IME и с IME, редактируемого диалога, landscape; снимки RU/EN/UK fontScale 1.5. Используются изолированные тестовые данные, а не пользовательские рекорды.
- `phone-preview/` — пары меню/рекордов/игры/диалога на Samsung SM-A256B, API 36, 1080×2340, 450 dpi. Для визуальной оценки игровых экранов предпочтительны production-пары: отдельные инструментальные снимки API 24 содержат артефакты захвата слоёв app bar; на ручном захвате production и телефоне они не воспроизводятся.

Системные значки осмотрены на API 24 и API 36. На телефоне запускались только изолированные fixture-хосты, пользовательские настройки/рекорды не записывались. Исходный APK восстановлен и сверен SHA-256: `869751172932fd60cb7b6d971627527986192a6581a95c678174d877a3c63e09`. Тайм-аут, навигация, поворот, клавиатура и анимации телефона не менялись; прочитанные масштабы анимаций до/после — 1.0.

## Принятые ограничения

- Красный #B3261E на чёрном имеет контраст **3.21:1**. Для крупной неослабленной буквы это проходит 3:1, для обычного текста ошибок не проходит 4.5:1; затухание предыдущего элемента также уменьшает контраст. Пользователь явно выбрал сохранить точный цвет. Полное соответствие WCAG AA не заявляется.
- Приложение не меняет тему сторонней клавиатуры. Системный стартовый splash до чтения DataStore не входит в смену оформления. API 24–25 сохраняет чёрный фон navigation bar ради читаемых светлых значков.
- Визуальное утверждение остаётся за пользователем; автоматические проверки не заменяют его.
