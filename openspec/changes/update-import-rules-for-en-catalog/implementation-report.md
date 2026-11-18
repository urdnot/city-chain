# Результат update-import-rules-for-en-catalog

Дата: 2026-11-18. Подключена поставка **english-feature-codes-v1**, schema2/format2,
readiness ru,en, прежний filename cities-ru.sqlite.

## Что изменено

Первый EN semantic admission принимает только PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD.
Иные типы отсекаются до ranking/population admission/main/aliases. В source inventory они
сохраняются для исходного raw en coverage. В en_import_rules.md добавлен первый раздел0,
обновлены связанные ссылки и README. Модели/центры, name/letter/population policies,
ранги и сложности оставшихся городов, AI/UI и пользовательские хранилища не менялись.
PPLCD не получает нового population или colloquial/date исключения.

Optional metadata: language.en.feature_policy_version=allowed-feature-codes-v1,
language.en.allowed_feature_codes=PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD.
Валидатор проверяет EN join; наличие запрещённого для EN типа только в RU допустимо.
Legacy без новой пары читается по прежним правилам; repack/recalculate сохраняют политику
входа и не добавляют её legacy автоматически. Схемы/обязательные descriptor fields не менялись.

## Итоговая поставка

| Выборка | Города | Имена | Алиасы | Названия стран | Сложности 1 / 2 / 3 / 4 |
|---|---:|---:|---:|---:|---|
| EN до | 34211 | 101800 | 67589 | 244 | 315 / 2479 / 14989 / 16428 |
| EN после | 31717 | 97444 | 65727 | 244 | 315 / 2435 / 13593 / 15374 |
| RU до и после | 33401 | 34428 | 1027 | 244 | 375 / 2674 / 9956 / 20396 |

Общий union47424 города. Из EN удалено2494 cityIds/4356 имён;984 общих города остаются
для RU,1510 EN-only города исключены из cities. Сохранены все241 PPLC и315 easy.
[Полный список удалений с типами и RU retention](evidence/removed-en-cities.tsv).

Полное двустороннее сравнение всех колонок дало **0 расхождений**: RU имена/страны/атрибуты
всех RU IDs/RU descriptor-config-count metadata; EN retained names; union city attributes;
EN country targets; множества EN capitals/easy. Модель/центры/исходники сверены с baseline
и локальными файлами; EN равен прежнему subset восьми кодов без изменения значений.
Built-in integrity/schema/range/language/count checks и model recomputation прошли.
[Машиночитаемый результат](evidence/semantic-comparison.json).

Source inventory70015:64421 прошли тип,5594 исключены по featureCode. Это отличается
от2494 удалений из прежнего EN: остальные уже не проходили прежний population/name admission.
После feature-фильтра32682 отклонены по population,31739 допущены к именам,22 без пригодного
имени;31717 опубликованы. Raw en22378, missing47637 — прежние source counts сохранены.
[Полные счётчики](evidence/en-input-counters.json). Excluded-en-cities.tsv содержит featureCode,
новую причину cities.unsupported_en_feature_code и пустую difficulty для отсеянных до ranking.
Полные source exclusions/provenance/priority отчёты — catalog-tool/build/catalog/english-feature-codes-v1/en/.
Console full build показывает RU coverage первого профиля238/241 PPLC, не EN; EN241/241
подтверждён отдельно.

## Идентичность и размеры

Baseline DB SHA256: `bdf6a3127c0aad00c1ce78bd8e774379fcaa23b9cae3d061d9032f457b3969b6`.

Active DB: `31542829191c5418c3432cbd2ffb9bb626244e50d755593100e25b077a157dab`.

Active manifest: `d74b4a80201e8c5f9e164b1cb5b9a0011bfdbd59f66499df74a5489f44b77e85`.

Release unsigned APK: `772d450e2793f372149f5763394e16b7ec0882ac1bf1137406e6f1b2bd8105b6`.

| Файл | До, байт | После, байт | Уменьшение |
|---|---:|---:|---:|
| SQLite | 22618112 | 21774336 | 843776 (3.73%) |
| Release unsigned APK | 20031666 | 19642770 | 388896 (1.94%) |
| SQLite внутри APK (compressed) | 10870315 | 10481376 | 388939 (3.58%) |

## Ограниченный пакет проверок

Producer: EnglishFeatureTest, EnglishImportTest, EnglishPopulationTest,
MultilanguageCatalogTest. Проверены все разрешённые коды, forbidden/unknown,
обход easy/населением, PPLCD без новых льгот, общий RU PPLX, aliases/ranks,
raw coverage/country targets, metadata malformed/half/legacy и preservation при repack/recalculate.
Fixtures маленькие; full import выполнен ровно один раз.

Consumer: ConsoleCatalogTest.realAssetComposition и BenchmarkTest.defaultAssetRelease,
asset guard, assembleRelease/lintRelease и компиляция debug/instrumentation APK прошли.
Lint завершён успешно (0 errors,25 существующих warnings). Root и standalone Gradle
выполнялись последовательно,80 поисковых замеров не запускались.

Команды с JAVA_HOME=C:/Program Files/Android/Android Studio/jbr:

```powershell
.\gradlew.bat :catalog-tool:test --tests '*EnglishFeatureTest' --tests '*EnglishImportTest' --tests '*EnglishPopulationTest' --tests '*MultilanguageCatalogTest' :catalog-tool:installDist --max-workers=2 --console=plain
$env:CATALOG_TOOL_OPTS='-Xmx1536m'
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages ru,en --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version english-feature-codes-v1 --output-dir catalog-tool/build/catalog/english-feature-codes-v1
.\gradlew.bat :console-game:test --tests '*ConsoleCatalogTest.realAssetComposition' :app:verifyCatalogAsset :app:assembleRelease :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=2 --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.defaultAssetRelease' --max-workers=2 --console=plain
```

Для повторного build выбрать новую output/version; опубликованная папка не перезаписывается.
Адресные version/SHA/count pins обновлены в Android/console/benchmark; committed legacy
fixtures, модели и игровые/UI production-модули не менялись.

## Android smoke

Один прогон ReducedEnglishCatalogTest на emulator-5554/API24, Android7.0 x86_64,
debug/instrumentation. Телефон, хотя доступен, не использовался; его системные настройки
и установленное приложение не менялись. На эмуляторе install -r обоих APK, без очистки
DataStore/TOP10 и изменений системных настроек.

Проверены London, Adamstown46 жителей (capital/easy), по-прежнему исключённый по населению
Alliance5693164 и новый feature-excluded Puxi11072148: EN exact/identity lookup/gameplay/AI
не возвращают Puxi, RU по ключу пуси сохраняет тот же ID и показатели. Проверены EN/RU counts,
engine Start/close, после закрытия ownsPayload=false/cache0, closed lookup отклоняет обращения.
[Вывод теста](evidence/android-smoke.txt), [runtime-измерения](evidence/android-smoke.json).

Max heap: 268435456 байт.

- en: open 27.759с, heap при open 83911936 байт; payload после close=false, cache=0.
- ru: open 7.276с, heap при open 58069672 байт; payload после close=false, cache=0.

Сборщик мусора между фазами принудительно не вызывался; освобождение подтверждено
по ownership/cache, не немедленным уменьшением heap. Эти диагностические времена
не являются benchmark release на телефоне. Широкая UI/IME/TalkBack/screenshots/device
matrix и full memory campaign не повторялись.

## Активация и откат

После нулевого diff совместно заменены app/src/main/assets/catalog/cities-ru.sqlite
и catalog-manifest.json. Baseline pair и unsigned APK сохранены в
build/update-import-rules-for-en-catalog/baseline.sqlite, baseline-manifest.json,
baseline-release-unsigned.apk. Там же build logs и read-only compare.py.
Откат: вернуть согласованную baseline DB/manifest пару и пересобрать приложение,
сохранив исправление catalog-memory-free-issue; обновлять установку поверх без удаления данных.

Новый unsigned APK: app/build/outputs/apk/release/app-release-unsigned.apk.
Старый app-release-local.apk этой задачей не пересоздавался. На телефон сборка не устанавливалась.
OpenSpec strict validation пройдена; архивация — отдельное действие после просмотра.
