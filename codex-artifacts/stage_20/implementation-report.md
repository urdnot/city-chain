# Этап20 — общая основа дополнительных языков

Реализовано изменение `establish-multilanguage-foundation`. Production availability остаётся `[ru]`. Коды uk/en/es известны, но реальные правила, переводы, культурные центры и данные этих языков не подключены. Синтетический q/x/z-профиль существует только в test source sets.

Ядро получает языковые зависимости явно; интерфейс использует ресурсы и presentation-профиль; настройки языка сохраняются оптимистично через существующую очередь. Каталог и три его потребителя понимают format2 с языковыми descriptors/counts, сохраняя прежние RU-вызовы. SQLite DDL и игровые правила не менялись. Подробности: language-profiles.md, presentation-and-settings.md, catalog-format.md и gate-a-report.md.

## Gates и проверки

Gate A закрыт на исходной RU-базе:151 core tests,86 app JVM tests,36 native tests. Последующий тест позднего события языка увеличил итог app JVM до87. Системная локаль эмулятора en-US, текст приложения русский. Контрольные обычные/тесные снимки находятся в build/stage_20/screenshots.

Gate B проверен на новой поставке и общем synthetic fixture:

| Проверка | Итог | Доказательство в build/stage_20 |
|---|---|---|
| game-core, включая независимый coreOnly |153 tests,0 failures/errors|logs/core-only-final.log|
| app JVM |87 tests,0 failures/errors|logs/final-related-checks.log; app/build/test-results|
| catalog-tool |48 tests,0 failures/errors|logs/scoped-reports-tests.log; catalog-tool/build/test-results|
| console-game |21 tests,0 failures/errors|logs/final-related-checks.log|
| standalone benchmark |14 tests,0 failures/errors|logs/benchmark-final-tests.log|
| Android catalog/runtime/settings/records |41 tests passed,42.435s|logs/catalog-native-retest.txt|
| Android synthetic selected-view engine start |2 related tests, repeated after strengthening integration assertion|logs/synthetic-engine-native.txt|
| Debug/AndroidTest/Release builds |passed|logs/final-related-checks.log; logs/synthetic-engine-native-build.log|
| lintDebug + release vital lint |passed; no errors|app/build/reports/lint-results-debug.xml; logs/final-related-checks.log|
| CLI distributions, help, catalog validate |passed; VALID multilanguage-foundation-ru-v1|logs/final-cli-distributions.log; final-cli-validation.txt; console-help.txt; benchmark-help.txt|
| OpenSpec strict validation / diff whitespace |passed|final validation recorded during completion|

Команды используют JAVA_HOME `C:\Program Files\Android\Android Studio\jbr` и --max-workers=2. Основные вызовы: `:app:testDebugUnitTest :app:lintDebug :app:assembleRelease :catalog-tool:test :console-game:test`, отдельно `-PcoreOnly=true :game-core:test` и `-p benchmarks/exact-and-fuzzy-search test installDist`. Длительный exact/fuzzy benchmark не запускался. Короткий PreparationProbe измеряет только подготовку, отдельно от запросов.

В lint остаются предупреждения о версиях зависимостей/AGP/target, прежних unused color resources, конструкторе тестового View и двух заранее описанных, пока не включённых названиях языков. Предупреждение о динамической локали устранено: language splits отключены, чтобы офлайн-выбор языка не зависел от языка устройства или дополнительного скачивания ресурсов. Осталось прежнее предупреждение Material3 о deprecated topAppBarColors API; его внешний вид этим этапом не менялся.

## Соответствие requirements

| Requirement | Реализация и проверка |
|---|---|
| Language identity uses stable codes |GameLanguage.code/fromCode; GameLanguageProfilesTest; SettingsPreferencesTest; availability отделена от entries|
| Gameplay dependencies belong to the selected language |GameLanguageProfile/Registry; normalizer/letter contracts; SelectedLanguageTest; synthetic Android/JDBC fixture; mismatch tests|
| Session language is immutable |engine config/profile pinning; ContinueExpert synthetic test; rotation/input regressions; lateLanguageSelectorEventCannotChangeLiveSessionOrWritePreferences|
| Russian behavior remains equivalent |прежние RU Unicode/ё/NFC/ranges/exact/fuzzy/score/AI/surrender regression; semantic data diff=0|
| Interface and new game share one selection |coordinator selectedSettings; AppRoot scoped language/profile; factory opens selected view; immediate Start tests|
| Selection is immediate and persistence is asynchronous |FIFO intent queue; bounded selectors; rapid switching, delayed writes/emissions/errors, return-menu/new-owner tests|
| Saved language has a safe fallback |stable key language; missing/wrong-type/unknown/unavailable→ru; no write-on-read; independent fields/storage tests|
| User-facing text is localizable |default RU resources, GameStrings scoped context, CompletionError semantic cases; native exact strings/parameters/actions/IME/cursor tests and literal allowlist|
| Font readiness is explicit |presentation registry; unchanged RU Russo One; injection test; reproducible glyph audit and U+02BC limitation|
| Durable game contracts stay shared |общий TOP10/Latin12; существующие preference/height keys; отсутствие session storage;87 JVM + native settings/records tests|
| Cities are the union of admitted language data |generic stream routing/import; source IDs retained; shared city2 and city3 without RU in one common fixture|
| Names and indicators are isolated by language |per-language canonical/alias/rank/difficulty; cross-language key collision; independent exact/fuzzy/AI and selected-B recalculation|
| Missing city and country translations have distinct behavior |selected names only, no Russian city fallback; one country batch selected/en; existing selected/en/code/«—» tests retained|
| Metadata and counts describe each language |shared CatalogLanguages/count contract; format2 parser; invalid version/hash/file/counts, canonical/orphan/DDL tests; explicit legacy branch|
| Import policies are explicit per language |versioned scoped profiles/overrides/country dates; per-language audits/count distributions; historic/colloquial/period RU rules preserved; unsupported CLI profile publishes nothing|
| Recalculation targets explicit language data |separate models/centers/config hashes; explicit selected set; source read-only; selected-B leaves A/names/cities; missing centers/failure never publish|
| Consumers load the requested language consistently |same synthetic fixture bytes in Android, console, standalone benchmark; cache SHA/language/rules/norm; selected-only preparation and SQL AI language binding|
| Stage twenty ships equivalent Russian data |separate repack + independent generic full import; all three semantic tables equal; asset/manifest and pinned expectations updated together|
| Catalog replacement preserves user data and live readers |legacy live-view upgrade, separate SHA files, worker/cancel/close tests, settings/record durability, release -r smoke, no uninstall/clear|

## Русская поставка и эквивалентность

Новый catalog_version `multilanguage-foundation-ru-v1`; generator catalog-tool-5, schema2/format2/fr-v4-pplc-bonus. Parent `pplc-bonus-v1`. SHA новой БД `533ec948352a0bfe4b1e090341a556bfdbe5bbd104102123d75f10276469d9f0`; parent SHA `80f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9`.

Repack проверяет SQLite EXCEPT в обе стороны до публикации. Дополнительно verify-semantic-catalogs.cjs сравнил полные отсортированные строки: cities33401/33401, city_names34428/34428, country_names244/244 — все equal=true. Ранги, сложности, IDs, normalized keys, UTF-16 ranges, canonical/alias flags и страны совпадают. Counts canonical33401/aliases1027 и распределение375/2674/9956/20396 сохранены. Пороги0.675/0.4585/0.288127 и PPLC bonus0.5 не менялись.

Независимый generic build из тех же local geo-names sources, model.properties, cultural-centers.tsv, name-overrides.tsv и country date2026-11-12 также дал нулевой semantic diff (generic-final-semantic-diff.json). Дата скачивания источника осталась unknown. Проверенные явный и прежний RU recalculate CLI-вызовы дали тот же semantic результат (recalculate-semantic-diff.json, legacy-cli-semantic-diff.json). Известные GeoNames ограничения, включая неполное PPLC/PPLA coverage и прежние названия стран, не исправлялись: full build показывает PPLC238/241 и PPLA3221/3476.

Активирована именно отдельная repack-поставка, а не побочный результат нового импорта/перебалансировки. Исходная БД сохранена в baseline. Инструкция отката и правила live readers: app/docs/catalog-activation-multilanguage-foundation.md.

## Размер и подготовка

| Метрика | Baseline | Итог |
|---|---:|---:|
| SQLite bytes |7,614,464|7,524,352|
| SQLite compressed bytes в QA APK |3,557,925|3,537,310|
| QA release APK bytes |12,669,789|12,714,845|
| Preparation median,ms |1071.073|1096.575|
| Retained heap median,bytes |37,838,912|41,878,264|

SQLite меньше на90,112байт после независимой упаковки VACUUM INTO; удалённых игровых строк нет. APK больше на45,056байт, примерно0.36%. Обе QA-сборки используют один локальный Android debug certificate, но являются release с debuggable=false. Это проверочная подпись, не подготовка публикации в Google Play.

Один Windows/JBR21, -Xmx512m,3 отдельных JVM, тот же PreparationProbe.java и протокол GC/измерения. Финальные total1207.232/1096.575/1075.506ms, heap41855712/41878264/41880944. Медиана времени +2.38%; диапазоны пересекаются с baseline,3 запуска не дают основания обещать ускорение или SLA. Retained heap +4,039,352байта (+10.68%): benchmark loader теперь сохраняет country translations в City и rank в BenchmarkCity для согласованного чтения с остальными потребителями; прежний пробник этих данных не удерживал. Это изменение объёма удерживаемых данных JDBC-маппера, а не загрузка всех языков. Android PSS/peak heap этим пробником не измеряются.

Первый промежуточный прогон при параллельных проверках содержал выброс12.49s; raw preparation-final.jsonl сохранён. Сравнение выше использует повтор после остановки дополнительного эмулятора и завершения сборок, preparation-final-controlled.jsonl. Данные baseline/preparation.jsonl и metrics.json сохранены. Пробник вынесен в codex-artifacts/stage_20/PreparationProbe.java, glyph/semantic аудит также воспроизводимы скриптами рядом.

## Release smoke и среда

build/stage_20/apk/app-release-qa.apk, SHA `6002114c05991617ee5e63e7d139adfc76255db336bd05b9171db44e8a270f59`. Все160 payload entries совпадают с окончательным unsigned release (apk/payload-comparison.json); synthetic assets/classes отсутствуют, manifest languages=[ru]. APK подпись и debuggable=false проверены.

На выделенном API24 эмуляторе с en-US установлено поверх существующего приложения без очистки. Меню сохранило Среднюю сложность и Русский. После запуска: Вьентьян/Лаос, нужна н; через настоящую русскую IME введено Найробии; показана подсказка «Может это 'Найроби'?». Нажатие подсказки только подставило название, отдельное подтверждение приняло ход; AI ответил Изюм/Украина, счёт20, «Молодец!», новая буква м. Back сначала скрыл IME, затем открыл exit dialog; пустое имя + Сохранить и выйти вернуло в меню без записи. Крестик удалил task из недавних. Снимки/XML release-* и release-recents.txt сохранены. Первый снимок через3s застал Starting; готовность проверена отдельно. Первая попытка ввода без открытой IME не вводила текст; после явного открытия IME сценарий выполнен и проверен по UI XML.

Телефон не подключался, его настройки/данные не изменялись. Дополнительный emulator-5560 запускался из stage19_before_no_animation и остановлен без snapshot-save. Восстановлены786×1704/320dpi/font1.0/en-US; исходное hardware-IME значение1, а animation keys null/default подтверждены logs/emulator-restored.json. Existing emulator-5554 не управлялся; один финальный ADB inventory показал его offline после автоматического старта ADB server — причина не исследовалась в рамках этой задачи.

## Исправления проверок и границы

Первый synthetic core тест имел неверный random fixture для reservoir sampling; исправлен тест, алгоритм AI сохранён. Старый benchmark fixture был дополнен версиями правил и rank-колонкой, чтобы соответствовать общему контракту. Общий test Kotlin source set подключён через AGP kotlin.srcDir. Первый native B-прогон дал17 отказов из41 из-за SmallCatalog, наследовавшего format2 counts полной поставки; fixture теперь явно legacy с собственными counts, после чего41/41 прошли. В synthetic priority report добавлены документированные причины no_en_candidates и языковая область распределений. Эти отказы и последующие успешные прогоны сохранены в логах.

Полная матрица этапа19 не повторялась; проверялись затронутые контракты и release smoke. Глиф-аудит покрывает printable ASCII U+0020–007E, украинские специфические буквы и испанский набор; U+02BC отсутствует. Решение об апострофе/fallback обязательно до включения uk. Новые языки, дополнительные шрифты, исправления GeoNames, новая IME-компоновка и публикация не входят в результат этапа20.
