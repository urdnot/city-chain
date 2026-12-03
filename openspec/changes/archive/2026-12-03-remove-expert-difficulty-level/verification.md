# Проверка трёх уровней

## Воспроизведение

Из корня проекта в PowerShell с JDK Android Studio. Каталоги pair и new должны отсутствовать. До замены сохранить исходную пару ru-en-uk-stage21-v1 в build/three/old. Использовать прежние снимки GeoNames, обе таблицы исправлений, профили и дату 2026-11-12.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$w = "build/three"
New-Item -ItemType Directory -Force $w | Out-Null
.\gradlew.bat :catalog-tool:installDist
$bin=".\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat"
$env:JAVA_OPTS="-Xmx4g"
$src=@('--cities','geo-names/cities5000.txt','--alternate-names','geo-names/alternateNamesV2.txt','--country-info','geo-names/countryInfo.txt')
& $bin build --languages ru,en --profile-config catalog-tool/language-profiles.properties @src --catalog-version three-ru-en-v1 --output-dir "$w/pair" *> "$w/pair.log"
if ($LASTEXITCODE) { throw 'RU/EN import failed' }
& $bin add-ukrainian --input "$w/pair/cities-ru.sqlite" @src --translations codex-artifacts/uk-catalog-correction-missed-populated-cities.tsv --model catalog-tool/model-uk.properties --centers catalog-tool/cultural-centers-uk.tsv --catalog-version ru-en-uk-three-levels-v1 --output-dir "$w/new" *> "$w/uk.log"
if ($LASTEXITCODE) { throw 'UK import failed' }
& $bin validate --input "$w/new/cities-ru.sqlite"
```

## Сравнение

SHA-256 исходной базы 79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71.
SHA-256 собранной базы 93c892313d737373f679d80c2528524d2a33c6b5e0add5d8fd094de9460f7a62.

Проверены integrity_check и foreign_key_check. SQL EXCEPT в обе стороны по всем столбцам cities, country_names и city_names после замены difficulty на min(3,difficulty) в эталоне вернул ноль отличий. Это сохраняет выборки по языку, первой букве и каноничности. Распределение совпало с design.md. Перенесены 58 223 канонические записи. Всего 46 082 города, 101 379 канонических записей и 67 368 алиасов.

## Независимая проверка выборок

Для каждого предельного класса сравнили множества (language, firstLetter, cityId) по каноническим именам. Easy совпадает со старым Easy (1 008 записей), Medium со старым Medium (8 170), Hard со всем прежним каталогом (101 379). Определения индексов совпадают. Количества включают отдельные языковые представления одного города.

## Сборка и локальные тесты

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :game-core:test :console-game:test :catalog-tool:test :catalog-tool:catalogSanityTest :console-game:installDist --offline
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --offline
'/exit' | & .\console-game\build\install\console-game\bin\console-game.bat
openspec validate remove-expert-difficulty-level --strict
```

Пройдены 157 тестов app, 180 game-core, 24 console-game, 63 catalog-tool (включая 3 catalogSanityTest) и 16 отдельного проекта измерения поиска. Консоль загрузила базу и сделала первый ход. Команда validate подтвердила ru-en-uk-three-levels-v1. SQLite и манифест из debug APK побайтно совпали с assets. Размер базы 28 864 512 байт. SHA-256 манифеста a80b6c298613db8b7c994ba00bc72a11cb571e9a890efc231eb2e5671ffb32e2.

## Обновление на Standard API 24

На временном эмуляторе запущен старый debug APK, распакована старая база, выбран украинский каталог и прежний максимальный уровень. Перед обновлением сохранены тетрадная тема и QAOLD с 9999 очками. Установка через adb install -r без очистки данных сохранила язык, тему и результат в обеих таблицах. ReleasePersistenceTest#verifyUpdateAndNoSessionResume подтвердил Hard и после перезапуска. PublishedCatalogRuntimeTest проверил все языки и количества кандидатов для девяти сочетаний. В no_backup/catalog появилась копия с новым SHA рядом со старой.

## Чистая установка

После отдельной установки с пустыми данными меню показало English и Easy. В первом предварительном прогоне тест меню искал русскую подпись на английском экране. Теперь он использует ресурсы текущего языка. Реальные каталоги проверены на старте, поиске и подсказках. Воспроизводимые сценарии исчерпания и продолжения используют управляемые данные.

Итоговый набор из 72 успешно пройденных Android-тестов запускался следующей командой после установки обоих debug APK.

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s emulator-5554 shell am instrument -w -e class 'com.example.citygame.session.MenuActivityTest,com.example.citygame.session.AndroidGameRuntimeTest,com.example.citygame.session.PaidHintCatalogTest,com.example.citygame.session.GameRealCatalogTest,com.example.citygame.data.catalog.PublishedCatalogRuntimeTest,com.example.citygame.data.catalog.CatalogCompatibilityTest,com.example.citygame.data.catalog.CatalogAdaptersTest,com.example.citygame.data.catalog.CatalogLifecycleTest,com.example.citygame.data.catalog.ReducedEnglishCatalogTest,com.example.citygame.data.catalog.MultilanguageCatalogTest,com.example.citygame.data.settings.SettingsStorageTest,com.example.citygame.session.MenuScreensTest,com.example.citygame.design.MainMenuPresentationTest,com.example.citygame.design.LandscapeMenuPresentationTest,com.example.citygame.session.CompletionActivityTest#hardContinuationLeavesDurableSettingsAndFreshGameOnOriginalDifficulty,com.example.citygame.session.CompletionActivityTest#levelOutsideContinuesHardDuringRecreationWithoutSaving,com.example.citygame.session.CompletionActivityTest#fullWinBackUsesNameAndKeyboardHasPriority,com.example.citygame.session.CompletionActivityTest#paidHintRestoresFieldAndChargesActualPriceBeforeManualConfirmation,com.example.citygame.session.CompletionActivityTest#exhaustedHintPreservesDraftAndSession,com.example.citygame.data.catalog.CatalogRepositoryTest' com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```

Проверки ограничены выбранным набором на Standard API 24. Полную матрицу устройств, физический телефон, релизную подпись и измерение производительности в эту проверку не включали.
