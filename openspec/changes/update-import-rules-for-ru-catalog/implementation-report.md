# Результат update-import-rules-for-ru-catalog

Дата:2026-11-18. Полный RU-only source build и композиция выполнены; поставка **ru-feature-manual-names-v1 подключена**, адресная приёмка пройдена.

## Изменение импорта

Новая RU политика ru-feature-manual-v2 сначала допускает только PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD. Нормализация/registry/core не менялись: используется существующий russian-separators-v3. Непригодный вариант имени пропускается целиком с source/line/ID/display/reason; backtick не заменяется. TSV structure/UTF8/ID/asciiname ошибки остаются fatal. Исторические/датированные/разговорные правила GeoNames прежние, PPLC/PPLA льготы не расширялись.

ru.supplementalNames — отдельный дополнительный источник, overrides не подменены. GeoNames canonical приоритетен, затем manual. ID ручной записи стабилен:3_000_000_000_000+geonameid. Все2760 строк получили решение:2758 canonical,1 alias,1 skipped. Пропущен Олтинко`л, cityId601417, строка1931, U+0060 в UTF16 позиции7; RU кандидатов у города не осталось, EN сохранён. Тольятти482283 и Огбия10276592 включены с буквальным russian_name. Единственный manual alias дополняет пригодное GeoNames имя, импортированное по текущему профилю.

## Сравнение до активации

| Выборка | Города до → после | Имена до → после | Алиасы до → после | Сложности после 1 / 2 / 3 / 4 |
|---|---:|---:|---:|---|
| RU | 33401 → 34831 | 34428 → 35837 | 1027 → 1006 | 375 / 2645 / 10835 / 20976 |
| EN | 31717 → 31717 | 97734 → 97734 | 66017 → 66017 | 315 / 2435 / 13593 / 15374 |

EN city_names/country_names, cities для EN IDs и вся language.en metadata двусторонне равны. Сохранились244 страны каждого языка. Атрибуты всех общих cities и rank/difficulty оставшихся RU IDs неизменны. RU удалено1358 cityIds/1380 имён по feature filter, добавлено2788 cityIds. Новые имена:30 GeoNames,2759 manual; существующие оставшиеся строки полностью совпали, без изменений canonical/ключей. Один из30 новых GeoNames городов также имеет manual alias, поэтому числа добавленных городов и имён различаются. Общий union47424→46082: удалены1358 больше не нужных объектов и добавлены16 RU-only городов; остальные RU дополнения уже были в EN. Модели/центры/пороги не менялись.

19 hashes GeoNames/model/centers/overrides/TSV/core/baseline совпали. Единственное плановое изменение profile config — добавлен ru.supplementalNames; скрипт проверяет точный diff этого параметра, прежний config сохранён. Источники/ручной TSV не редактировались.

[Семантическое сравнение](evidence/semantic-comparison.json), [RU name diff](evidence/ru-name-diff.tsv), [RU city diff](evidence/ru-city-diff.tsv), [все решения TSV](evidence/supplemental-name-decisions.tsv), hashes [до](evidence/before-hashes.json)/[после](evidence/after-hashes.json). Скрипт compare_catalogs.py read-only; полные source reports находятся в catalog-tool/build/catalog/ru-feature-manual-source-v1/ru.

Новая поставка ru-feature-manual-names-v1, schema2/format2, filename cities-ru.sqlite. RU storage/current russian-separators-v3; EN storage/current english-separators-v3.

- DB SHA256:6574c889f71a7cbbf4f400f5dcd68fa877670df70e461e99edf0c94e0965afad.
- Manifest SHA256:00e2f681eb94577e80504e26f31819e4da5f94973107d9c96bcd7c4cb7774837.

## Проверки producer и команды

JAVA_HOME=C:/Program Files/Android/Android Studio/jbr, CATALOG_TOOL_OPTS=-Xmx1536m. Маленькие RussianImportTest (2 tests) и RussianReplacementTest (1 test) успешно проверили feature/type/content rejection, все manual решения, GeoNames priority/dedup/stable IDs, malformed input, reserved ID namespace, metadata half/unknown/legacy/repack/recalculate, композицию EN-only/shared/RU-only/new cities, source/config mismatch/corruption/conflict/rollback/existing output. Ранее в подготовке исправлены smart-cast компиляция и неверный ожидаемый range в новой fixture; production нормализаторы не менялись. Build-tool пересобран после уточнения текста quality report.

```powershell
.\gradlew.bat :catalog-tool:test --tests '*RussianImportTest' --tests '*RussianReplacementTest' --max-workers=2 --console=plain
.\gradlew.bat :catalog-tool:installDist --max-workers=2 --console=plain
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages ru --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version ru-feature-manual-source-v1 --output-dir catalog-tool/build/catalog/ru-feature-manual-source-v1
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat replace-russian --input build/update-import-rules-for-ru-catalog/baseline.sqlite --russian-input catalog-tool/build/catalog/ru-feature-manual-source-v1/cities-ru.sqlite --catalog-version ru-feature-manual-names-v1 --output-dir catalog-tool/build/catalog/ru-feature-manual-names-v1
```

Полный source import выполнен один раз. Built-in schema/index/FK/model/profile/count validation обоих пакетов и полное сравнение пройдены. Новый output не перезаписывает прежние каталоги, оба входа read-only.

## Откат и ограничения

Baseline DB/manifest/unsigned APK и profile config сохранены в build/update-import-rules-for-ru-catalog/baseline.sqlite, baseline-manifest.json, baseline-release-unsigned.apk, baseline-language-profiles.properties. Для отката вернуть согласованную DB/manifest пару и прежние pins, пересобрать; сохранённые runtime legacy/current профили поддерживают baseline. Settings/TOP10 не очищать. Повторные команды требуют новых output/version. Архивация отдельно после review.

TSV содержит предложенные русские переводы/транслитерации; лингвистическая экспертиза не выполнялась. EN source reimport, новый core/AI/UI и широкая UI/IME/TalkBack/device/memory матрица не входят в задачу.

## Подключение и интеграционные результаты

Проверенная DB/manifest пара заменена в app/src/main/assets/catalog. Version/SHA/count pins связанных Android/console/benchmark тестов и актуальные README обновлены. Изменения core/нормализации от предыдущего change сохранены:19-hash проверка включает шесть файлов core, они не менялись в этой задаче.

У маленького Android SmallCatalog fixture явно зафиксированы legacy RU v1/import policy: иначе она наследовала бы новый primary storage v3 при удалённых format2 descriptors. Исправлена именно совместимость этой fixture после новой поставки, старые unrelated ожидания полного каталога не переписывались. После этого отдельно пересобран только test APK.

```powershell
.\gradlew.bat :console-game:test --tests '*ConsoleCatalogTest.realAssetComposition' :app:verifyCatalogAsset :app:assembleRelease :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=2 --console=plain
.\gradlew.bat :app:assembleDebugAndroidTest --max-workers=2 --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.defaultAssetRelease' --max-workers=2 --console=plain
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -r -e class "com.example.citygame.data.catalog.CatalogSnapshotTest#independentMappingGolden,com.example.citygame.data.catalog.ReducedEnglishCatalogTest" com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
```

- Producer3 tests: успешно, [вывод](evidence/producer-tests.txt).
- Console real-asset1 test, asset guard/release/debug/test APK builds: успешно; lint0 errors/25 прежних warnings, [вывод](evidence/release-and-consumer.txt), [пересборка test APK](evidence/test-apk.txt).
- Standalone benchmark loader1 test: успешно, [вывод](evidence/benchmark-loader.txt). Root и standalone Gradle последовательно,80 замеров не запускались.
- Android2 tests: `OK (2 tests)`, [вывод](evidence/android-tests.txt). Одна маленькая legacy mapping fixture и один real-asset EN/RU smoke на emulator-5554/API24/Android7 x86_64, max heap268435456; [JSON](evidence/android-smoke.json).

Smoke проверил ручную Огбия10276592 с исходным display, key огбия, range4–5, Тольятти482283, отсутствие пропущенного RU имени Олтинко`л, исключённый RU PPLX Puxi11072148 и неизменный EN контроль с separator rules/exceptions. Counts EN31717/97734, RU34831/35837, Easy EN315/RU375. Оба storage/runtime профиля separators-v3; engine Start/close успешно, обе фазы payload_owned_after_close=false/cache0; закрытый lookup отвергает обращение. PPLC source coverage RU238/241 — прежнее неполное исходное покрытие, не регрессия; Android поле capitals для RU не рассчитывалось.

Телефон был подключён, но не использовался. На эмуляторе только install -r без uninstall/clear, без изменения системных настроек, settings/TOP10 не очищались. Для instrumentation установлен debug; release unsigned APK собран отдельно. Диагностическое debug открытие EN28.508с (включая установку новой копии), RU8.776с не является release performance benchmark. Освобождение подтверждено ownership/cache, не требованием немедленного запуска GC.

| Артефакт | До, байт | После, байт | Разница, байт |
|---|---:|---:|---:|
| SQLite | 21639168 | 21839872 | +200704 |
| Release unsigned APK | 19480650 | 19286582 | -194068 |
| SQLite в APK, compressed | 10319125 | 10124925 | -194200 |

[Размеры и APK hash](evidence/sizes.json). Содержимое DB внутри APK сверено с активным asset. Новый unsigned release APK: app/build/outputs/apk/release/app-release-unsigned.apk, SHA256257b4cc0f2277361861ee27983a3e2e53e2746ea38071e56039e138dc98e41ad. Физический SQLite вырос, сжатая запись уменьшилась; число имён не определяет степень ZIP-сжатия. Локально подписанный release APK, если есть, этим запуском не пересобирался.

`git diff --check` и `openspec validate update-import-rules-for-ru-catalog --strict` пройдены. Проверки относятся к указанному адресному пакету, а не ко всем тестам проекта. Sources/TSV/models/centers/baseline и готовая нормализация не изменены; profile config дополнен единственным согласованным параметром.
