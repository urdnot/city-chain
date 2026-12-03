# Результат reduce-english-catalog-size

Дата: 2026-11-18. Подключена поставка `english-min15000-v1`, schema2/format2, языки ru,en.
Допуск EN: population>=15000 OR PPLC OR EN difficulty=1. Модели, центры, пороги сложности,
правила имён, IDs и приложение вне поставки каталога не менялись. Исправление освобождения памяти сохранено.

## Данные и полное сравнение

| Выборка | Города | Имена | Алиасы | Названия стран | Сложности 1 / 2 / 3 / 4 |
|---|---:|---:|---:|---:|---|
| EN до | 69931 | 174507 | 104576 | 245 | 315 / 2480 / 20042 / 47094 |
| EN после | 34211 | 101800 | 67589 | 244 | 315 / 2479 / 14989 / 16428 |
| RU до и после | 33401 | 34428 | 1027 | 244 | 375 / 2674 / 9956 / 20396 |

Общий cities union: 48934. Исключено 35720 ранее допущенных EN cityIds, включая 1052 PPLA.
Все 241 PPLC и все 315 easy сохранены. Ниже 15000 сохранены 40 уникальных городов;
у всех 40 одновременно признаки PPLC и easy, без двойного учёта.

Полный двусторонний EXCEPT по всем колонкам дал 0 для RU city_names, country_names,
cities всех RU cityIds, RU descriptor/config/count metadata; для EN — полное совпадение
новых имён с old subset по всему OR-предикату и переводов стран с фактическими targets.
Union IDs и атрибуты совпали полностью. Модель/центры/rules/import policy EN не изменились.
Встроенные integrity, foreign keys, schema, ranges, language counts и recomputation модели успешны.

Доказательства и полные списки: [сравнение](evidence/semantic-comparison.txt),
[удалённые города](evidence/removed-baseline-en.tsv), [столицы](evidence/retained-capitals.tsv),
[easy](evidence/retained-easy.tsv), [исключения ниже порога](evidence/retained-below-population.tsv),
[счётчики](evidence/en-input-counters.json).
Различающиеся счётчики относительно прежнего full-import отчёта: [counter-differences.json](evidence/counter-differences.json).

Source inventory 70015: ниже порога 35793, независимо допущены по population 34222,
по PPLC 241, по easy 315; unique eligibility 34262. Из них 51 без пригодных имён.
35753 source cityIds не прошли population policy, на 33 больше удалений из старого EN:
эти 33 уже отсутствовали из-за имён. Raw en присутствует у 22378, отсутствует у 47637,
исходное покрытие не сузилось вместе с выборкой. Полные source exclusion/provenance/priority
отчёты находятся в `catalog-tool/build/catalog/english-min15000-v1/en/`.
В консольном выводе full build PPLC238/241 относится к первому профилю RU, а не EN;
EN PPLC241/241 подтверждён отдельно.

## Идентичность и размеры

| Файл | До, байт | После, байт | Уменьшение |
|---|---:|---:|---:|
| SQLite | 34041856 | 22618112 | 11423744 (33,6%) |
| Release unsigned APK | 25489398 | 20031666 | 5457732 (21,4%) |
| SQLite внутри ZIP APK, compressed | 16328092 | 10870315 | 5457777 |

Baseline DB SHA256: `9d3fb6b60a77c4c7fc601b882e5335c3ffe2081419476e86e0fed730bae65e78`.
Candidate/active DB: `bdf6a3127c0aad00c1ce78bd8e774379fcaa23b9cae3d061d9032f457b3969b6`.
Baseline manifest: `f5edcea025ad0759c0b27ae9f0b12d88ad2ac09cd069969e4b57fe80a1704eb7`.
Active manifest: `e88b8c56e1ac561b3fab56cde1e648092f500dcc0570d38f5a6e29712711fcee`.
Release unsigned APK: `d40b6378aae21d350ecfbc7beafa90ebe6abd6d00d22bf28aff020d431a79ce7`.

Исходники совпадают с baseline:
- cities SHA256 `f2f686ab023a9424073644fe2dd5ccdcbb1073cd290c5ffeb955819080fb98b4`;
- alternateNamesV2 SHA256 `44ac5d6dd00dacefa71406af51a1d59d3c1c557c337852a149f074f86dfaa423`.

Все config snapshots и hashes доступны в metadata активного manifest и соседних ru/en
model.properties/cultural-centers.tsv кандидатной поставки. Production configs не изменены,
кроме отдельного en.minPopulation=15000 в language-profiles.properties.

## Проверки и воспроизведение

С JAVA_HOME=`C:/Program Files/Android/Android Studio/jbr`:

```powershell
.\gradlew.bat :catalog-tool:test --tests '*EnglishPopulationTest' --tests '*EnglishImportTest' :catalog-tool:installDist --max-workers=2 --console=plain
$env:CATALOG_TOOL_OPTS='-Xmx1536m'
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages ru,en --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version english-min15000-v1 --output-dir catalog-tool/build/catalog/english-min15000-v1
.\gradlew.bat :console-game:test --tests '*ConsoleCatalogTest.realAssetComposition' :app:verifyCatalogAsset :app:assembleRelease :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=2 --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.defaultAssetRelease' :installDist --max-workers=2 --console=plain
```

Full import выполнен ровно один раз; для повторения нужна новая output/version.
Небольшой JVM pack проверяет границы14999/15000/15001, независимые capital-not-easy /
noncapital-easy / оба / ни один, PPLA, fallback5000, пригодность имён, алиасы/IDs/ranks,
RU isolation, country targets, raw coverage, PriorityAudit, invalid configs и metadata,
legacy без optional keys, repack, неизменный пересчёт EN/RU и отказ изменённых EN model/centers до публикации.
Producer/consumer tests, asset guard и release build прошли. Lint: 0 errors, 25 warnings;
посторонние предупреждения не исправлялись. Standalone benchmark собран и загрузил asset;
80 поисковых замеров не запускались. Root и standalone Gradle выполнялись последовательно.
Завершающая адресная проверка `:catalog-tool:test --tests '*EnglishPopulationTest' --tests '*MultilanguageCatalogTest' :catalog-tool:installDist`
также прошла: population metadata применяется только к настоящей EN import policy,
старый синтетический профиль не получает новую семантику, а cutoff0 не блокирует смену модели без фильтра.

Один Android test `ReducedEnglishCatalogTest.reducedViewsStartAndReleaseWithAllExceptions`
выполнен на единственном использованном устройстве emulator-5554/API24 x86_64, Android7.0.
Физический телефон отсутствовал в adb. Установка debug APK и test APK через install -r;
DataStore/TOP10 не очищались, системные настройки не менялись. Проверены London, Adamstown
(population46, cityId4030723, capital/easy), отсутствие Alliance5693164 (8522, difficulty3)
в exact/identity lookup, gameplay и полном наборе AI, counts, engine Start, close, затем RU Москва/Start/close.
После обоих close ownsPayload=false, cached views=0, closed lookup отклоняет обращения.
Тест успешен: 1 test, 29,67с. [Полный вывод](evidence/android-smoke.txt), [измерения](evidence/android-smoke.json).

Max heap256МиБ. EN open21,281с, heap при open86161344 байт (82,17МиБ);
RU open7,177с, heap57475984 байт (54,81МиБ). GC между фазами не вызывался;
heap после close не обязан немедленно уменьшаться, освобождение проверялось по ownership/cache.
Это debug/instrumentation на эмуляторе; сравнивать скорость с прежним телефоном нельзя.
Полная memory campaign, UI/IME/screenshots/glyph/TalkBack/device matrix не повторялись.

## Активация и откат

После нулевого сравнения совместно заменены `app/src/main/assets/catalog/cities-ru.sqlite`
и `catalog-manifest.json`. Обновлены только связанные version/SHA/EN-count pins Android,
console и benchmark. Небольшая committed legacy fixture не пересоздавалась.

Baseline pair и unsigned APK сохранены в `build/reduce-english-catalog-size/baseline.sqlite`,
`baseline-manifest.json`, `baseline-release-unsigned.apk`; сравнивающая Java-утилита и build logs
находятся там же. Для отката вернуть согласованную baseline DB/manifest пару и собрать APK,
сохранив исправление catalog-memory-free-issue; либо использовать прежнюю подписанную сборку.
Устанавливать поверх, без удаления приложения. При новом импорте не перезаписывать опубликованную папку.
Обновлённый unsigned release находится в `app/build/outputs/apk/release/app-release-unsigned.apk`;
старый `app-release-local.apk` не является результатом этой сборки и не обновлялся.

OpenSpec strict validation выполнена. Архивация — отдельное действие после просмотра результата.
