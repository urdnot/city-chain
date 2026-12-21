# Проверка порядка страниц достижений

`CityGame_Manual_Standard_API24` (`emulator-5554`), Android API 24, 786 × 1704 px, 320 dpi, системный масштаб шрифта 1,0. Сборка `:app:assembleDebug :app:assembleDebugAndroidTest` прошла.

На эмуляторе прошли все 33 выбранных инструментальных теста (`OK (33 tests)`). В прогон вошли `HighScoresPresentationTest`, `AchievementResetTest`, три сценария `MenuActivityTest` и затронутые сценарии `MenuScreensTest`, `CompletionActivityTest` и `GameApprovedSnapshotTest`.

Проверены заголовки, содержимое и позиции точек для RU, EN и UK, свайпы в обе стороны, выбор точек касанием и клавиатурой, сохранение выбранной страницы при повороте и смене темы. При повторном входе из меню выбрана статистика. Тесты также проверили отображение обеих таблиц и сохранение выбранной страницы при очистке.

Снимки сделаны в портрете на тестовых данных русской версии в тёмной теме.

1. [Статистика](verification/01-statistics.png)
2. [Личные](verification/02-personal.png)
3. [Общие](verification/03-overall.png)
