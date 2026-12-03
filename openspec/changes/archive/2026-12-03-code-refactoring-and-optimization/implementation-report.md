# Выполнение рефакторинга

Дата: 2026-11-19. Контрольные хеши файлов зафиксированы в baseline-hashes.json. Детерминированные observations RU/EN/UK до изменений: `build/refactoring-before.tsv`; число обращений нормализатора при подготовке: `build/refactoring-work-before.tsv`. Набор включает exact/fuzzy кандидатов, порядок, playedName, canonicalKey и исходные ranges.

## Выполненные изменения

| Область | Что сделано | Основание |
|---|---|---|
| Core language profiles | Удалены четыре исторических профиля, константы их версий, legacy-флаги текущих RU/EN нормализаторов | Production использует только RU separators-v3, EN separators-v3, UK stage21/separators-v1 |
| Offline compatibility | Frozen реализации и legacy envelope reader перенесены в internal `catalog-tool/catalog/compat`; текущие версии CLI сохранены | Default legacy build, enrich/repack и прежние offline-входы действительно используются |
| Общий контракт | Добавлен PublishedCatalog для schema2/format2, ровно RU/EN/UK, текущих профильных пар и fr-v4 | Структурный reader format2 остаётся пригодным для промежуточных offline-пакетов; игровой допуск проверяется отдельно |
| Android | Удалены legacy manifest/counts branches, fr-v3 runtime whitelist и разведение storage/runtime profile; build qualification сверяет актуальные профильные версии | Единственный поддерживаемый опубликованный контракт, без постоянного allowlist одного SHA |
| Console/benchmark | Убраны подстановка schema_version=2, условные обходы таблицы стран/counts и преобразование старых профилей | Входы проходят PublishedCatalog до подготовки игры/измерений |
| Dead code | Удалены ScreenBar, import Activity в Theme, import GameStrings в SessionScreens, лишние импорты в Main/CatalogPackage/tests и два неиспользуемых локальных descriptor-значения | Поиск callers и компиляция; проверки наличия выбранного языка сохранены |
| Offline cleanup | Не перенесена ненужная separator-cleanup ветвь: все исторические offline-профили сохраняют исходные повторные разделители | Проверены все четыре конструктора; вспомогательный SeparatorCleanup удалён из compat |
| Локальная оптимизация | CanonicalKey переиспользуется для canonical display; descriptors повторно используются в пределах одной операции | Результаты поиска и проверки не меняются, глобального cache нет |

Нужные Preview, debug-прототипы, MenuRetry.WriteSettings, LastSymbolPolicy и обобщённый API registry сохранены: у них есть callers/контрактные тесты. Generic registry поддерживает offline-инъекции, но production не содержит зарегистрированных старых профилей. Настоящие исторические проверки теперь принадлежат OfflineCompatibilityTest; старые положительные runtime-тесты заменены явными отрицательными случаями и текущими fixtures.

Frozen offline parser сохраняет прежнюю семантику и локализован в инструменте; поэтому суммарное число строк репозитория не является метрикой этого изменения. Из runtime убраны исторические ветви, а offline-контракты и их проверки сохранены.

## Данные и эквивалентность

- Все шесть hashes из baseline-hashes.json повторно сверены: production SQLite/manifest, три исходника GeoNames и UK TSV не изменены.
- SQLite SHA: `79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71`, версия по-прежнему `ru-en-uk-stage21-v1`.
- observations-before.tsv и observations-after.tsv побайтно совпали: SHA `92bc9fcfd9bdd2dac5b7c56fbaace73fe2a12f1303e9f47135e51f26c2b63f7e`. Проверены exact/fuzzy кандидаты и порядок, playedName, normalized/canonical keys, буквы и исходные ranges.
- На выбранном малом наборе число normalizer-вызовов при построении lookup: RU 7→4, EN 7→4, UK 6→3; исходные данные — normalizer-work-before/after.tsv. Это диагностическое сокращение повторной работы, не оценка ускорения всей сессии.
- Изменены только тестовые SQLite/manifest в test-fixtures: они теперь имеют текущий опубликованный envelope и минимальный UK-view. Историческое имя файла english-stage22.sqlite сохранено; политика восстановления fixtures уточнена в README.
- Обычное обновление совместимого выпуска остаётся возможным. Старые файлы кэша не читаются как fallback; атомарное копирование, отмена и управление живыми views сохранены.

## Проверки

### JVM и сборка

- Core: 167 тестов, 0 ошибок, включая актуальные языковые правила, отрицательные legacy/missing-language случаи PublishedCatalog и контрольную эквивалентность lookup.
- Console: 24 теста, 0 ошибок, включая loader и реальные диалоги с текущими profile versions. Лог последнего прогона — `build/refactoring-final-jvm.log`.
- Catalog-tool: адресный набор CatalogTest, ApostropheCatalogTest, MultilanguageCatalogTest, English/RussianReplacementTest, UkrainianImportTest и CountriesTest прошёл; после удаления неиспользуемой offline cleanup ветви отдельно прошли 2 OfflineCompatibilityTest. Полного повторного импорта GeoNames не выполнялось. Логи: `build/refactoring-offline-console.log`, `build/refactoring-final-jvm.log`.
- Benchmark: все 16 коротких тестов прошли, включая текущий asset и отказ устаревшим версиям; installDist собран. Длинный benchmark скорости не запускался. Лог: `build/refactoring-benchmark-all-final.log`.
- App: связанный JVM readiness-тест прошёл, debug/release и AndroidTest APK собраны. Лог: `build/refactoring-android-build.log`.
- Проверен граф зависимостей: app зависит от game-core, а catalog-tool зависит от game-core; обратной зависимости нет. В game-core.jar нет offline classes; в release DEX нет compat namespace и строк четырёх исторических версий профилей. SHA SQLite внутри release APK совпал с исходным.
- `openspec validate code-refactoring-and-optimization --strict` и `git diff --check` прошли.

Команды запускались с JAVA_HOME `C:\Program Files\Android\Android Studio\jbr` и установленным Gradle 9.4.1. Прогоны группировались; повторы выполнялись после исправлений/ошибок. При одном параллельном запуске Kotlin daemon использовал fallback compilation; итоговая сборка успешна.

### Android

Среда: существующий CityGame_Manual_Standard_API24, emulator-5554, API 24, debug. Физический телефон и его настройки не использовались.

Адресно проверены CatalogSnapshotTest, CatalogLifecycleTest, ApostropheCatalogTest, MultilanguageCatalogTest и PublishedCatalogRuntimeTest — 18 сценариев. В первом прогоне прошли 17; completeAssetSnapshot содержал устаревшее ожидание для стран вне RU-view. После ограничения запроса соответствующим RU-набором этот тест прошёл отдельно (24.58 s). Результаты: `build/refactoring-android-tests.txt`, `build/refactoring-snapshot-final.txt`.

Проверены RU→EN→UK с release payload, shared verified file/независимые views, отказ старым/частичным пакетам и повреждённым именам, отмена подготовки, восстановление повреждённой копии, retry, single-flight, main-thread guards и установка нового current-выпуска рядом с живым предыдущим без изменения settings/scores sentinel-файлов. Полная матрица устройств и визуальная приёмка не нужны: макет и IME не менялись.

## Исправленные тестовые ожидания и границы

- Устаревшие pins версии/SHA приведены к уже подключённому UK-выпуску; production assets не перепаковывались.
- Тест, считавший UK неподдерживаемым, теперь использует действительно неподдерживаемый ES.
- В проверке стабильности импорта отделены семантические значения от sourceLine: при перестановке исходных строк provenance-позиции закономерно меняются.
- Положительные lifecycle fixtures моделируют два выпуска текущего контракта; старые schema/rules проверяются как отказ. Сохранены независимые проверки отмены, повреждения, ranges и пользовательских хранилищ.
- Не менялись импортные правила, AI/очки, состав/ранги каталога, UI/IME, DataStore или TOP10. Другие функциональные задачи и неподтверждённые кандидаты не включались в очистку. Конкретный выигрыш во времени старта и размере APK не заявляется.

Все 14 задач выполнены. Откат требует возврата кода и связанных fixtures/тестов; миграция или откат production каталога не нужны. Изменение не архивировано автоматически.
