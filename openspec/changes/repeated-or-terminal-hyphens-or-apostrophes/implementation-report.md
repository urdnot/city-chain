# Результат repeated-or-terminal-hyphens-or-apostrophes

Дата: 2026-11-18. Правила реализованы, EN повторно импортирован; новая поставка **english-separators-v3 подключена**, адресная приёмка пройдена.

## Правила и совместимость

После прежней проверки символов и glyph/space нормализации ключ теряет все крайние дефисы/апострофы. Внутренние соседние повторы каждого вида схлопываются отдельно: А--’’Б → а-'б, А-'-Б → а-'-б. Display/playedName/ranges и прежние игровые буквы сохраняются. RU backtick не добавлялся, EN backtick по-прежнему удаляется. Строки только из разделителей остаются ошибкой.

Current profiles: russian-separators-v3 / english-separators-v3. Известные storage v1/v2 неизменны; неизвестные пары отвергаются. Consumers проверяют старый disk key старым профилем, затем создают один current lookup; при совпадении рабочих ключей сохраняются обе исходные display identities. Полные старые/новые индексы одновременно не строятся. EN family recognition включает v3 и исключает synthetic profile; прежние validators/import/replace-english используют этот dispatch без отключения проверок.

## Source reimport и сравнение

Один EN-only source build в english-separators-en-source-v3 из прежних GeoNames/configs; затем replace-english в english-separators-v3. RU повторно не импортировался. Baseline english-apostrophe-v2 сохранён; все13 hashes sources/configs/TSV/baseline совпали.

| Выборка | Города | Имена до → после | Алиасы до → после | Сложности 1 / 2 / 3 / 4 |
|---|---:|---:|---:|---|
| EN | 31717 | 97831 → 97734 | 66114 → 66017 | 315 / 2435 / 13593 / 15374 |
| RU | 33401 | 34428 → 34428 | 1027 → 1027 | 375 / 2674 / 9956 / 20396 |

Общий union47424, по244 названия стран каждого языка; EN241 PPLC, RU238 PPLC. Двустороннее сравнение всех RU строк/атрибутов/metadata дало ноль отличий. Все cities, country_names и уникальные EN cityId/rank/difficulty совпадают. EN cityIds не добавлены и не удалены.

225 ключей изменились; у8 существующих строк изменился canonical flag, с пересечением —227 изменённых строк. 97 имён объединены по новым ключам; новых representative IDs нет. Для каждого удаления source provenance содержит merged и retainedId, чей current key равен cleanup прежнего ключа. Для оставшихся строк разрешены только изменения key/canonical; другие колонки совпали. Формула известности, пороги, города, date/feature/population/source order policies не менялись.

[Полный diff](evidence/en-name-diff.tsv), [семантическое сравнение](evidence/semantic-comparison.json), hashes [до](evidence/before-hashes.json) и [после](evidence/after-hashes.json). Read-only compare_catalogs.py проверяет эти инварианты; старый source provenance берётся из сохранённого english-apostrophe-en-source-v2 build report.

Новый DB SHA256: 749bd0c0419da36bf7b871576cdbab559fe08934b886d2d19900e02ab8c27d34.
Manifest SHA256: 54f343dffe18cbb4571661823ba5e2fd5a6af25737b53a0e20eefbe19e5c2e14.
RU storage остаётся russian-stage2-v1; EN storage/current v3. Schema2/format2 и filename cities-ru.sqlite сохранены.

## Команды и откат

JAVA_HOME=C:/Program Files/Android/Android Studio/jbr; CATALOG_TOOL_OPTS=-Xmx1536m. Gradle root и standalone выполняются последовательно.

```powershell
.\gradlew.bat :game-core:test --tests '*SeparatorLanguageTest' --tests '*ApostropheLanguageTest' --tests '*Russian*Test' --tests '*EnglishLanguageTest' --tests '*GameLanguageProfilesTest' :catalog-tool:test --tests '*ApostropheCatalogTest' --tests '*EnglishReplacementTest' --tests '*EnglishImportTest' --tests '*EnglishPopulationTest' --tests '*EnglishFeatureTest' :console-game:test --tests '*ApostropheCatalogTest' --tests '*MultilanguageCatalogTest' :catalog-tool:installDist --max-workers=2 --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.apostropheProjectionRejectsCorruptStoredKey' --tests '*MultilanguageCatalogTest' --max-workers=2 --console=plain
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages en --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version english-separators-en-source-v3 --output-dir catalog-tool/build/catalog/english-separators-en-source-v3
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat replace-english --input build/repeated-or-terminal-hyphens-or-apostrophes/baseline.sqlite --english-input catalog-tool/build/catalog/english-separators-en-source-v3/cities-ru.sqlite --catalog-version english-separators-v3 --output-dir catalog-tool/build/catalog/english-separators-v3
```

Core и producer tests прошли. В новом console collision fixture первоначальный INSERT скопировал уже занятый unique stored key; исправлено создание fixture с временным отличающимся ключом, затем console tests и installDist прошли. Production validation не ослаблялась. Benchmark small fixtures прошли для v1/v2 storage и current v3.

Для отката вернуть согласованные build/repeated-or-terminal-hyphens-or-apostrophes/baseline.sqlite и baseline-manifest.json в assets, вернуть прежние pins и пересобрать приложение, сохранив legacy validation. Baseline unsigned APK также сохранён. Settings/TOP10 не очищать. Повторные builds требуют новых output/version.

Pending update-import-rules-for-ru-catalog не изменён; его backtick/manual TSV/feature filter не реализованы. Перед его будущим apply требуется согласование спецификации с separator rules. Архивация отдельно после review.

## Подключение и итоговые проверки

Активные assets cities-ru.sqlite/catalog-manifest.json заменены после полного сравнения, их hashes соответствуют данным выше. Отдельные legacy fixtures не переписывались. Связанные version/SHA/count pins Android/console/benchmark актуализированы; production UI/AI/engine алгоритмы не менялись.

- Core:30 адресных тестов, успешно (SeparatorLanguageTest, ApostropheLanguageTest, Russian language/parser/session/invariants и EnglishLanguageTest/GameLanguageProfilesTest).
- Producer:5 адресных тестов, успешно (ApostropheCatalogTest с EN merge/provenance, EnglishReplacementTest, EnglishImportTest, EnglishPopulationTest, EnglishFeatureTest). [Первый сгруппированный вывод](evidence/targeted-jvm-tests.txt) включает последующее падение новой console fixture; [исправленная console проверка и installDist](evidence/loaders-final.txt) успешны:4 маленьких console loader tests.
- Benchmark fixtures:3 теста успешно, [вывод](evidence/benchmark-fixtures.txt); затем отдельный default-asset loader:1 тест успешно, [вывод](evidence/benchmark-real-asset.txt). Полные80 поисковых замеров не выполнялись.
- Console real-asset:1 тест успешно, verifyCatalogAsset/assembleRelease/lintRelease/debug/test APK успешны; [вывод](evidence/release-and-consumer.txt). Lint0 errors/25 существующих warnings.
- Android: `OK (2 tests)`, [вывод](evidence/android-tests.txt). Один маленький loader test перебрал5 storage-профилей (EN v1/v2/v3, RU v2/v3), включая разные persisted canonical/alias keys, совпадающие в current lookup; display identities/ranges, current session version, corruption rejection, неизменность файла и close/cache проверены. Один real-asset EN/RU smoke выполнен на emulator-5554/API24/Android7 x86_64, heap limit268435456. [JSON](evidence/android-smoke.json).

В real-asset smoke `'Abasan al Kabirah` (cityId281165, nameId1000000281165) сохранил исходный display, получил key `abasan al kabirah`; проверены чистый ввод и варианты с крайними дефисами/тремя апострофами. First range1..2, last17..18 относятся к исходной строке. EN31717/97734, RU33401/34428; current v3 обоих языков, RU storage v1. Проверены exceptions прежних feature/population rules, engine Start/close; обе фазы payload_owned_after_close=false/cached_views_after_close=0, закрытый lookup отклоняет обращения.

Установки debug/test APK через adb install -r, без uninstall/clear и без изменения системных настроек. Телефон не использовался, DataStore/TOP10 не очищались. Debug open на эмуляторе: EN29.058с (включая копирование нового asset), RU8.830с. Эти времена диагностические, не сравнение release performance; ownership/cache подтверждают освобождение ссылок, не немедленный запуск GC.

Дополнительные команды из корня проекта:

```powershell
.\gradlew.bat :console-game:test --tests '*ConsoleCatalogTest.realAssetComposition' :app:verifyCatalogAsset :app:assembleRelease :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=2 --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.defaultAssetRelease' --max-workers=2 --console=plain
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -r -e class com.example.citygame.data.catalog.ApostropheCatalogTest,com.example.citygame.data.catalog.ReducedEnglishCatalogTest com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
```

| Артефакт | До, байт | После, байт | Разница, байт |
|---|---:|---:|---:|
| SQLite | 21622784 | 21639168 | +16384 |
| Release unsigned APK | 19478042 | 19480650 | +2608 |
| SQLite в APK, compressed | 10316522 | 10319125 | +2603 |

[Размеры и hash APK](evidence/sizes.json). Содержимое SQLite внутри нового APK сверено с активным asset hash. Физический размер SQLite не обязан уменьшаться пропорционально числу имён: поставка формируется заменой строк и metadata в копии baseline. Новый unsigned release APK: app/build/outputs/apk/release/app-release-unsigned.apk, SHA25682c87ba2841cc8d880d4b49abf9a94ba8f96952d56701ba8a0df1d0dcfe7a23d. На эмулятор для instrumentation устанавливался debug, release собран отдельно; локально подписанный release, если есть, этим запуском не пересоздавался.

`git diff --check` и `openspec validate repeated-or-terminal-hyphens-or-apostrophes --strict` пройдены. Полный project test, UI/IME/TalkBack/device/memory matrix не запускались. Результат относится к указанному адресному пакету; unrelated устаревшие тесты не исправлялись.
