# Реализация apostrophe-in-normalization-ru-rules

Дата: 2026-11-18. Реализованы правила RU/EN, совместимость загрузчиков и документация. Каталог не пересоздавался и не переподключался.

## Поведение

- U+0027, U+2019 и U+02BC приводятся к ASCII `'`. Пробелы вокруг убираются как вокруг дефиса; повторы и крайние разделители сохраняются при наличии букв.
- Исходное отображение имени и UTF-16 диапазон игровой буквы сохраняются. Апостроф пропускается при выборе игровой буквы.
- `John's`, `Johns`, `John-s`, `John s` имеют разные точные ключи. Поиск без апострофа может дать обычную нечёткую подсказку, но дополнительного точного алиаса не возникает.
- Текущие профили: `russian-apostrophe-v2`, `english-apostrophe-v2`. Известные `russian-stage2-v1`, `english-stage22-v1` сохранены только для точной проверки persisted данных. Неизвестные и смешанные пары версий отвергаются.
- Android, console и benchmark сначала проверяют каждую сохранённую строку по storage-профилю, затем создают единственный текущий lookup из displayName. Второй legacy lookup не создаётся; освобождение payload/cache сохранено.
- Offline validation использует metadata. Старый unversioned RU-only build явно остаётся legacy; новые versioned format2 fixtures используют v2. Проверки политики EN работают для обеих известных версий, не захватывая synthetic profile.

## Проверки

JAVA_HOME: `C:/Program Files/Android/Android Studio/jbr`. Все Gradle-вызовы выполнялись последовательно, с `--max-workers=2 --console=plain`.

1. `./gradlew.bat :game-core:test --tests '*ApostropheLanguageTest' --tests '*Russian*Test' --tests '*EnglishLanguageTest' --tests '*GameLanguageProfilesTest'` — 27 тестов, успешно. Проверены glyphs, separators, locale, NFC/NFD, ranges, registry, exact/fuzzy и история движка.
2. `./gradlew.bat :catalog-tool:test --tests '*ApostropheCatalogTest' --tests '*EnglishImportTest' --tests '*EnglishPopulationTest' --tests '*EnglishFeatureTest' --tests '*MultilanguageCatalogTest' :console-game:test --tests '*ApostropheCatalogTest' --tests '*ConsoleCatalogTest' --tests '*MultilanguageCatalogTest'` — 7 producer и 10 console тестов, успешно. Только маленькие временные fixtures, включая повреждённый stored key.
3. `./gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.apostropheProjectionRejectsCorruptStoredKey' --tests '*BenchmarkTest.defaultAssetRelease' --tests '*MultilanguageCatalogTest'` — 4 теста, успешно; полный бенчмарк из 80 поисков не запускался.
4. `./gradlew.bat :app:verifyCatalogAsset :app:assembleRelease :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest` — успешно. Release APK собран; Android smoke выполнялся на debug/test APK.
5. Эмулятор `emulator-5554`, API 24, heap limit 256 MiB. Установка обоих APK через `adb install -r`, без очистки данных и изменения системных настроек. Семь адресных Android fixture-тестов успешно: current RU/EN, legacy EN, aliases, stored key corruption, диапазоны, отмена подготовки, cache/close и synthetic profile. Вывод: [android-small-tests.txt](evidence/android-small-tests.txt).
6. Один real-asset EN/RU smoke успешно: EN 31717 cityIds, RU 33401, engine Start/close; обе фазы `payload_owned_after_close=false`, `cached_views_after_close=0`. Пример EN: `Ch’u`, cityId 1814757, storage `chu`, working `ch'u`; все три glyph-варианта найдены exact. Рабочие версии v2, storage версии v1. Данные и измерения: [android-smoke.json](evidence/android-smoke.json). Время открытия debug на этом эмуляторе: EN ~27.79 с, RU ~9.30 с; это проверка совместимости, не сравнительный performance benchmark.
7. `git diff --check` и `openspec validate apostrophe-in-normalization-ru-rules --strict` — успешно.

## Неизменность каталога

Все 11 SHA-256 совпадают: [до](evidence/before-hashes.json) и [после](evidence/after-hashes.json). Проверены DB, manifest, три исходных GeoNames-файла, модели, культурные центры, language profiles и overrides.

- DB: `31542829191c5418c3432cbd2ffb9bb626244e50d755593100e25b077a157dab`.
- Manifest: `d74b4a80201e8c5f9e164b1cb5b9a0011bfdbd59f66499df74a5489f44b77e85`.
- Поставка остаётся `english-feature-codes-v1`. Committed fixtures и pins не менялись.

## Ограничения и сопутствующие результаты

Полный production import/repack/recalculate, UI/IME/TalkBack matrix и memory campaign не выполнялись. Новые ранее исключённые города и алиасы появятся только после отдельного импорта.

При первоначальном слишком широком выборе тестов обнаружены два существующих несоответствия, не связанные с апострофами и оставленные без изменений:

- JVM `CountriesTest.enrichmentPreservesGameRowsAndRecalculationPreservesCountries` передаёт текущий multilingual asset в RU-only enrichment, который вызывает `.single()` для языковых descriptors.
- Android `CatalogSnapshotTest.completeAssetSnapshot` ожидает устаревшую поставку `multilanguage-foundation-ru-v1`, хотя активна `english-feature-codes-v1`. В первом Android-прогоне прошло 8 из 9 тестов, включая реальный EN/RU smoke; единственное падение — это устаревшее ожидание. Полный вывод сохранён в [android-tests.txt](evidence/android-tests.txt). Затем только семь связанных маленьких fixture-тестов прошли отдельно; real-asset smoke повторно не запускался.

Поэтому результат означает успешность указанного адресного набора, сборки и проверки совместимости, а не всех тестов проекта. Начальные ошибки компиляции нового тестового fixture и настройки Gradle test-фильтра исправлены до итоговых успешных прогонов.
