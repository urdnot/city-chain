# Проверка разделителя

5 декабря 2026 года. Единственный эмулятор CityGame_Manual_Standard_API24, Android 7.0, 786 × 1704, 320 dpi.

Прошли четыре теста CitiesPaletteTest и один инструментальный тест ThemeActivityTest. Собраны оба debug APK. Команды после настройки JDK и установки APK для запуска инструментального теста приведены ниже.

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest --tests "*CitiesPaletteTest" :app:assembleDebug :app:assembleDebugAndroidTest
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s emulator-5588 shell am instrument -w -e class "com.example.citygame.session.ThemeActivityTest#dividerFollowsThemeAcrossScreensAndRotation" com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```

На [снимке меню](divider-notebook.png) линия толщиной 1 dp (2 px) видна до обоих краёв. Цвета слева направо в пяти равномерно расположенных точках — #86B9E6, #4E7BA6, #173E68, #4E7BA6, #86B9E6. При переключении тем границы заголовка, кнопки и линии остались прежними. Светлый и тёмный градиенты совпали с прежними значениями с допуском 3 единицы на канал.

Проверены также «Об игре», рекорды и игра в портрете, после [поворота в альбомную ориентацию](divider-landscape.png) и после возврата. Цвета измерялись в пределах панели приложения без системной навигации.
