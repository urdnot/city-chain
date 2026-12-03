# Аудит перед рефакторингом

Дата: 2026-11-19. Проверены зависимости production-исходников app/game-core/catalog-tool/console-game, смежные fixtures/тесты и потребитель метаданных в benchmarks/exact-and-fuzzy-search. Это статический аудит для конкретного изменения, не доказательство отсутствия любого возможного неиспользуемого символа во всём проекте.

## Согласованная граница

Production Android и консоль: schema 2 / format 2, RU+EN+UK и текущие правила. Будущая версия того же контракта допустима. Offline-инструменты могут использовать нужные каталоги одного/двух языков и исторические адаптеры; они не должны регистрировать такие профили в production runtime.

Текущий baseline: `app/src/main/assets/catalog/cities-ru.sqlite`, `ru-en-uk-stage21-v1`, SHA-256 `79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71`. Этот SHA используется для проверки неизменности данных в работе, а не как вечный runtime allowlist.

## Подтверждённые участки

| Участок | Наблюдение и потребители | Решение |
|---|---|---|
| app/ui/SessionScreens.kt: ScreenBar | Поиск `rg -n '\bScreenBar\b' app game-core catalog-tool console-game test-fixtures -g '*.kt'` даёт только объявление. Реальные экраны используют актуальные компоненты top app bar | Удалить функцию и ставшие лишними импорты |
| game-core/language/GameLanguageProfile.kt: legacyRussian/legacyEnglish, apostropheRussian/apostropheEnglish | Зарегистрированы в production как storageProfiles; legacyRussian также использует CatalogTool.build и syntheticCatalogProfiles | Удалить из production/core исторические определения; необходимые offline-реализации перенести в catalog-tool и обновить fixtures |
| RussianCityNameNormalizer/LetterRules, EnglishCityNames | Параметры preserveApostrophes/cleanupSeparators обслуживают старые профили; текущие профили используют новые правила | Упростить текущие классы после переноса offline-потребителей; не менять текущие правила |
| game-core/catalog/CatalogLanguages.kt | Ветка отсутствующего format_version принимает старый RU-envelope; fr-v3 присутствует в whitelist | В shared current reader оставить format2; исторический разбор и версионную политику перенести к нужным offline-командам |
| app/data/catalog/CatalogCompatibility.kt | Legacy parsing manifest, format2/else counts, legacy vs scoped provenance/counts | Удалить fallback при разборе опубликованного пакета, сохранить строгие проверки schema/hash/DDL/indices/FK/counts |
| app/data/catalog/CatalogInstaller.kt + CatalogSnapshot.kt | Одновременно storage/runtime profile; для текущего пакета это одна и та же точная пара. Старые опубликованные cache-файлы не используются как fallback | Упростить параметры профиля. Сохранить атомарное копирование, hash-addressed target, cancellation и lifetime |
| app/build.gradle.kts: verifyCatalogAsset | Есть ветка отсутствующего format_version с language=ru, хотя поставляется format2 RU/EN/UK | Убрать legacy-ветку; синхронизировать build/runtime контракт |
| console-game/ConsoleCatalogLoader.kt | Принимает schema 1/2, подставляет schema_version=2 для старого входа, условно загружает страны и counts | Только текущий опубликованный контракт, без подмены schema и обхода обязательных таблиц |
| benchmarks/exact-and-fuzzy-search/Catalog.kt | Подставляет schema_version=2 для старого каталога, использует shared reader | Обновить потребителя shared API и текущие fixtures; старый путь не маскировать преобразованием metadata |
| catalog-tool/CatalogTool.kt и Main.kt | Legacy default build реально использует legacyRussian; enrich-countries/repack/replace-* вызываются CLI; modern build и add-ukrainian используют промежуточные RU/EN пакеты | Не объявлять мёртвыми по отсутствию Android-вызовов. Сохранить нужные CLI-входы через изолированный offline compatibility слой |
| app/ui/theme/Theme.kt: import android.app.Activity; SessionScreens.kt: import GameStrings | Импорты без употребления соответствующего имени в файле | Удалить после локального подтверждения; не расширять это до замены самой темы |

## Сохраняемые участки

- GameReadyPreview/GameLargePreview вызываются средствами Compose Preview через аннотации. Отсутствие обычных Kotlin-вызовов не доказывает их бесполезность.
- MenuRetry.WriteSettings используется debug-прототипом MainMenuPrototypeActivity и LandscapeMenuPresentationTest. Не удалять как якобы неиспользуемое production-событие без отдельного решения о debug-инструментах.
- LastSymbolPolicy участвует в CityLetterRules и контрактном тесте RussianCityLetterRulesTest. Это не подтверждённый dead code; изменение абстракции не требуется.
- InMemory lookup/AI-store, synthetic profiles, debug activities, test hooks и CLI entry points являются используемыми точками входа. Учитывать manifests, source sets, аннотации и рефлексию до удаления.
- CitiesTopAppBar, MenuDesignTheme и текущая IME-компоновка используются. Удаление старого ScreenBar не меняет вид/поведение экранов.
- Проверки повреждённого файла, отмены, блокировок, close/release и файлового обновления — рабочее защитное поведение, а не legacy-совместимость.

## Ограниченная оптимизация

InMemoryPlayerCitiesLookup сначала вычисляет canonicalKey, затем повторно нормализует то же canonical display при создании CatalogName. Повтор можно убрать внутри одного объекта подготовки с сохранением всех проверок. CatalogSnapshot передаёт раздельные storage/runtime profile, а затем lookup снова разбирает имена: сначала устранить старое преобразование профилей; не вводить обход validateStoredName ради скорости.

CatalogManifest.descriptors — вычисляемый getter с повторным разбором метаданных/хешей конфигураций. Локальный reuse неизменяемого результата допустим после проверки текущих consumers; глобальный межкаталожный cache не нужен. Аудит не доказывает, что эти операции являются главным источником времени старта, и не обещает конкретный процент ускорения.

## Проверка при apply

Для каждого удаления сохранить запись «символ/ветка → причина → callers → изменение тестов → результат». Начальный перечень выше определяет границы; дополнительные кандидаты удаляются только при таком же подтверждении. Не удалять защищающие проверки или целые тесты лишь ради зелёного прогона. Устаревшие положительные сценарии переводятся в негативные либо в проверку offline-адаптера; текущие fixtures используют современные версии.
