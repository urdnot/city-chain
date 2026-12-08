# Каталог городов

## Текущий выпуск ru-en-uk-no-districts-v1

SQLite и манифест используют версию 3. Для EN, RU и UK класс определяется по неокруглённому рейтингу. При F ≥ 0.675 это 1, при 0.4585 ≤ F < 0.675 это 2, иначе 3. В моделях редактируются difficulty.easy и difficulty.medium. Сложный режим охватывает все города. Описания прежних этапов ниже относятся к их собственным снимкам.

В выпуске 45 778 объектов. RU содержит 34 609 городов и 35 611 имён, EN — 31 503 и 97 199, UK — 34 609 и 34 951.

Запускайте импорт из корня проекта. По умолчанию все языки используют catalog-tool/city-exclusions.tsv. Для другого пути передайте --city-exclusions на каждом этапе. Файл UTF-8 содержит заголовок geonameId и reason через табуляцию, затем уникальные положительные ID и причины. Для отключения фильтра оставьте один заголовок. Исключение действует на все имена указанного ID. После изменения файла пересоберите пару с начала в новом каталоге. Добавление и замена языка проверяют SHA-256 и количество записей в метаданных исходной базы.

Сверяйте city-exclusions-report.tsv обоих этапов. В каждой строке указана причина и количество пропусков по источникам, включая нули. Для текущих 304 исключений пропущено 13 дополнительных русских имён и 196 строк украинских переводов. Исходные дополнения сохраняются.

Для пересборки используйте зафиксированные локальные источники и дату 2026-11-12. После installDist выполните build --languages ru,en с language-profiles.properties, затем add-ukrainian с полученной парой и прежним TSV. Проверьте результат командой validate и заменяйте SQLite и манифест одновременно.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$w = "build/no-districts"
New-Item -ItemType Directory -Force $w | Out-Null
.\gradlew.bat :catalog-tool:installDist
$bin=".\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat"
$env:JAVA_OPTS="-Xmx4g"
$src=@('--cities','geo-names/cities5000.txt','--alternate-names','geo-names/alternateNamesV2.txt','--country-info','geo-names/countryInfo.txt')
& $bin build --languages ru,en --profile-config catalog-tool/language-profiles.properties @src --catalog-version ru-en-no-districts-v1 --output-dir "$w/pair" *> "$w/pair.log"
if ($LASTEXITCODE) { throw 'RU/EN import failed' }
& $bin add-ukrainian --input "$w/pair/cities-ru.sqlite" @src --translations codex-artifacts/uk-catalog-correction-missed-populated-cities.tsv --model catalog-tool/model-uk.properties --centers catalog-tool/cultural-centers-uk.tsv --catalog-version ru-en-uk-no-districts-v1 --output-dir "$w/new" *> "$w/uk.log"
if ($LASTEXITCODE) { throw 'UK import failed' }
& $bin validate --input "$w/new/cities-ru.sqlite"
```

## Подготовка исходников GeoNames

Для обновления самих исходников выполните из корня проекта следующую команду. При воспроизведении текущего выпуска пропустите скачивание.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\geo-names\scripts\download-geonames.ps1
```

Загрузчик не требует `JAVA_HOME` и получает четыре TXT в `geo-names/` по соседнему `sources.json`. Каждый запуск заново скачивает и перезаписывает все файлы; параметр `-Force` не нужен. При прерывании записи прежний TXT может быть повреждён — после устранения ошибки повторите команду. Выгрузки GeoNames обновляются, поэтому для воспроизведения старого импорта нужен отдельно сохранённый снимок исходников. Пути команд импорта остаются прежними; сборка приложения и импорт не запускают загрузчик автоматически, готовый SQLite-каталог не заменяется.

## Граница опубликованного каталога

Приложение, консоль и benchmark принимают текущий schema2/format2 пакет с RU/EN/UK и актуальными профилями. Промежуточные RU/EN файлы и исторические входы нужны отдельным offline-командам: их reader и frozen профили находятся только в `catalog-tool/compat`. Они не регистрируются в production ядре и не попадают в APK. Обновление выпуска того же игрового контракта не требует фиксированного SHA прежнего файла; проверки схемы, хешей и содержимого сохраняются.

## Украинский язык — этап 21

Из корня проекта после `:catalog-tool:installDist` (PowerShell, JAVA_HOME указывает на JDK):

```powershell
& .\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat add-ukrainian --input app/src/main/assets/catalog/cities-ru.sqlite --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --translations codex-artifacts/uk-catalog-correction-missed-populated-cities.tsv --model catalog-tool/model-uk.properties --centers catalog-tool/cultural-centers-uk.tsv --catalog-version ru-en-uk-stage21-v1 --output-dir build/catalog-stage21
```

`add-ukrainian` требует baseline с RU и без UK. После подключения UK исходный baseline для воспроизведения нужно брать из сохранённой предыдущей версии, а выходной каталог всегда должен быть новым. Все RU/EN-строки и scoped metadata сравниваются до публикации. GeoNames uk имеют приоритет; иначе используется TSV независимо от review_status. Источники, модель и центр Киев фиксируются хешами. Отчёты `uk-name-decisions.tsv`, `uk-city-coverage.tsv`, `uk-import-summary.json`, `country-name*.tsv` находятся рядом с SQLite.

Повторный расчёт только UK, без изменения RU/EN:

```powershell
& .\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat recalculate --input app/src/main/assets/catalog/cities-ru.sqlite --languages uk --profile-config catalog-tool/language-profiles.properties --catalog-version uk-rerank-v2 --output-dir build/uk-rerank-v2
```

UK-имена стран импортируются отдельно; при отсутствии украинского названия история использует английское, затем countryCode. Английский fallback не записывается как украинский перевод. Подключать DB, manifest и build qualification вместе; откат выполняется той же парой и списком готовых языков, без сброса рекордов и настроек.

Для явной редакторской коррекции GeoNames UK предусмотрен пустой `catalog-tool/name-overrides-uk.tsv` (alternateNameId, cityId, displayName, reason) и необязательный `--name-overrides <файл>`. Без этой опции corrections не применяются, metadata содержит `source_overrides_sha256=none`. Неизвестные ссылки прерывают сборку; исправленное имя проходит те же флаги/даты/UK-проверки. Переводы TSV редактируются в собственном источнике.

## Основа нескольких языков — этап20

DDL остаётся schema2; новая поставка использует manifest format2 и `language.<code>.*` metadata. Реальный production-профиль пока только ru. Полный контракт, legacy-совместимость, структура отчётов и атомарность описаны в [catalog-format.md](../codex-artifacts/stage_20/catalog-format.md).

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :catalog-tool:installDist --max-workers=2
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages ru --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version ru-next --output-dir build/catalog/ru-next
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat recalculate --input app/src/main/assets/catalog/cities-ru.sqlite --languages ru --centers catalog-tool/cultural-centers.tsv --model catalog-tool/model.properties --catalog-version ru-recalculated --output-dir build/catalog/ru-recalculated
```

Пути output должны быть новыми. Для эквивалентного RU-build дата стран зафиксирована 2026-11-12; источник/модель/центры/overrides должны совпадать с baseline. `.properties` содержит отдельные пути и дату для каждого выбранного кода, optional `<code>.algorithmVersion`; отсутствие модели/центров не заменяется русскими. Нельзя смешивать --profile-config со старыми опциями конфигурации. Старые RU-вызовы остаются совместимыми; для mixed-пересчёта требуется --languages. Конфиги новых реальных языков не созданы.

Новая упаковка без реимпорта: `repack --input <sqlite> --catalog-version <new> --output-dir <new-dir>`. Она сохраняет строки трёх таблиц, добавляет scoped metadata/counts и parent SHA/version. Старые имена/ранги не исправляются. В пересчёте сохраняются immutable snapshots/hash/provenance конфигов и незатронутых языков; output публикуется атомарно после validate. Частичные каталоги остаются только в явно помеченной incomplete-папке.

## Текущий формат: схема v2 и названия стран

Подключён выпуск `multilanguage-foundation-ru-v1` (format2; parent `pplc-bonus-v1`) (fr-v4-pplc-bonus): 244 русских названия стран, без пропусков.

Текущие build-вызовы дополнительно требуют `--country-info geo-names/countryInfo.txt`
и `--country-names-as-of 2026-11-12`. Эта дата задаётся явно, а не берётся из часов
компьютера; дата скачивания источников остаётся `unknown`, если она неизвестна.
Только коды окончательной cities и язык ru попадают в country_names.

Для дополнения существующей базы **без переимпорта городов и пересчёта рангов**:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat enrich-countries `
  --input app/src/main/assets/catalog/cities-ru.sqlite `
  --country-info geo-names/countryInfo.txt `
  --alternate-names geo-names/alternateNamesV2.txt `
  --country-names-as-of 2026-11-12 `
  --catalog-version countries-next --output-dir catalog-tool/build/catalog/countries-next
```

Выходная папка должна быть новой. Операция читает v1/v2 и публикует v2 после
двустороннего сравнения всех строк cities/city_names. Вход неизменён. Структурная
ошибка оставляет только incomplete-папку, не заменяя выпуск. Один потоковый
проход большого alternateNames хранит только маленький набор country-кандидатов.
Отбор: действующее неисторическое имя, затем preferred, short, отсутствие
colloquial, меньший alternateNameId. Используются полные candidate/coverage TSV.
Отсутствие ru не удаляет города; английские записи не импортируются, резерв — код.

`recalculate` сохраняет country_names и её provenance; v1 остаётся v1, v2 — v2.
Хеши alternateNames для городов и стран раздельные: enrich не переписывает старый
source_names_sha256 городов. Аудит PPLC/PPLA при enrich заново не выполняется.
Ниже сохранены команды и результаты предшествующих этапов; для нового build
к ним необходимо добавить два country-параметра, указанные выше.

Отдельная JVM-утилита создаёт SQLite для игры из уже скачанных файлов
`geo-names/cities5000.txt` и `geo-names/alternateNamesV2.txt` в корне проекта.
Android SDK и эмулятор не нужны. Для сборки нужна JDK 21 и Gradle Wrapper;
первая сборка может получать зависимости. Сам импорт работает локально.

## Сборка и выпуск

Из корня проекта в PowerShell (путь к JDK можно заменить своим):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :game-core:test :catalog-tool:test :catalog-tool:installDist
$root = (Get-Location).Path
$bin = Join-Path $root 'catalog-tool/build/install/catalog-tool/bin'
& "$bin/catalog-tool.bat" build `
  --cities "$root/geo-names/cities5000.txt" `
  --alternate-names "$root/geo-names/alternateNamesV2.txt" `
  --centers "$bin/cultural-centers.tsv" --model "$bin/model.properties" `
  --name-overrides "$bin/name-overrides.tsv" `
  --catalog-version stage3-v1 --output-dir "$root/catalog-tool/build/catalog/stage3-v1"
& "$bin/catalog-tool.bat" validate --input "$root/catalog-tool/build/catalog/stage3-v1/cities-ru.sqlite"
```

Все пути передаются явно; launcher можно вызывать из любой папки. `--help`
показывает команды. Успех — код 0, ошибка — код 1. Каждый output-dir должен
быть новым. При ошибке папка `.incomplete-*` остаётся для диагностики и не
считается выпуском. Входные файлы не изменяются. Выходы в build/ не включаются
в Git; скачанные исходники утилита не дублирует.

## Настройка и пересчёт

В `bin/` рядом с launcher находятся редактируемые UTF-8-файлы:

- `cultural-centers.tsv`: language, centerId, name, latitude, longitude,
  разделённые табуляцией, с заголовком. Начальные ru-центры: Москва, Краснодар,
  Владивосток. Можно менять координаты, добавлять и удалять центры; для ru
  должен остаться хотя бы один. centerId уникален внутри языка.
- `model.properties`: веса, радиус Земли, масштаб расстояния, опорные
  значения населения, статусы и пороги сложности. Синтаксис `ключ=число`,
  комментарии начинаются с `#` или `!`. Дубли и неизвестные ключи отвергаются.
  Новые `status.CODE` допустимы. Веса неотрицательные, сумма 1; статусы [0,1].
  Пороги строго упорядочены. Значения NaN/Infinity запрещены.
- `name-overrides.tsv`: необязательные исправления существующих ru-имён,
  столбцы alternateNameId, cityId, displayName, reason. Не добавляет переводов
  или городов, не отменяет языковые правила/исторические флаги. Неизвестные ID,
  повторы и пустая причина — ошибка. Пример поставляется пустым с заголовком.

Исходные версии настроек находятся в корне catalog-tool/. Повторный installDist
может восстановить их значения в bin/; сохраняйте ручные настройки отдельно
или редактируйте исходные версии до сборки.

Стандартная модель v4: `B=clamp(.35*S+.20*D+.45*P,0,1)`,
`F=B+0.5*(1-B)` только для PPLC, иначе `F=B`;
`D=exp(-dMin/1800)`, haversine R=6371 км,
`P=clamp(ln(N/5000)/ln(2000),0,1)`.
S: PPLC=1, PPLA=.75, PPLA2=.50, PPLA3=.35, PPLA4=.30, PPL=.25,
остальные (включая PPLA5) = .25. Берётся ближайший центр языка.
Difficulty v4: 1 [0.675,1]; 2 [0.4585,0.675); 3 [0.288127,0.4585); 4 [0,0.288127).
Классификация по исходному Double, без округления.

История v3: пороги 0.6/0.4585/0.288127 заменили прежние 0.4/0.1 согласно `correct-difficulty-ranges`.
Калибровка выполнена по базовому stage3-v1: канонические ru-имена сортируются
по убыванию familiarityRank, по одному на город, без алиасов. После первых
595 городов (F>=0.6) границы выбраны после позиций 2995 и 12995.
Распределение: 595 / 2400 / 10000 / 20396 городов. На других данных оно может
измениться: квоты автоматически не поддерживаются, одинаковые F не разделяются.
Выпуск с этими порогами: `build/catalog/stage3-difficulty-v1/cities-ru.sqlite`;
его создают командой recalculate из stage3-v1 с новым catalog-version.
Исторические базы и отчёты stage3-v1/v2 описывают прежние настройки.

После изменения центров или модели выпустить новую базу:

```powershell
& "$bin/catalog-tool.bat" recalculate `
  --input "$root/catalog-tool/build/catalog/stage3-v1/cities-ru.sqlite" `
  --centers "$bin/cultural-centers.tsv" --model "$bin/model.properties" `
  --catalog-version stage3-v2 --output-dir "$root/catalog-tool/build/catalog/stage3-v2"
```

TSV GeoNames для пересчёта не нужны. Обновляются оценки всех канонических имён
и алиасов, метаданные модели и версии. ID, имена, буквы и исходные факторы
остаются прежними. Исходная база открывается read-only, через VACUUM INTO
создаётся согласованная копия; обновления транзакционные. Возврат — выбрать
файл предыдущего выпуска. Новая нормализация/написания требуют build.

## Импорт и качество

Рассматривается весь cities5000, включая города с населением менее 5000.
Положительное население сохраняется, пустое/некорректное/нулевое/отрицательное
заменяется на 5000 и попадает в population-fallbacks.tsv. Координаты должны
быть конечными и допустимыми; код страны — две заглавные латинские буквы.
featureCode сохраняется исходным и не ограничен известными модели кодами.

alternateNames читается потоком: только `ru` для городов рассматриваемого файла.
Historic исключается для всех городов. Для точных featureCode `PPLC` и `PPLA`
принимаются colloquial и игнорируются оба поля from/to, включая прошедший `to`
или некалендарный текст. Для остальных кодов (включая PPLA2/PPLA3/PPLA4)
colloquial и любые непустые from/to по-прежнему исключаются. Short допустим.
Невалидные ID/флаги, неподдерживаемые символы и отсутствие игровых букв
не становятся допустимыми из-за статуса столицы. Имена других языков не переводятся.
Например, «Ереван» (from=1936, historic=false) допускается, а «Эривань»
(historic=true, to=1936) исключается как историческое название.
Нормализатор и игровые буквы берутся из game-core. Канонический выбор:
preferred, затем не-short, затем меньший alternateNameId; одинаковые ключи
объединяются только внутри города. Омонимы разных городов остаются.
Город без пригодного ru-имени исключается. Повторные ID и некорректный UTF-8
прерывают запуск; ошибки отдельных полей учитываются с причиной.

В выпуск входят:

- `cities-ru.sqlite`, `database.sha256`;
- `quality-report.json`, краткий `quality-report.md`;
- снимки `model.properties`, `cultural-centers.tsv`, при build — использованный
  `name-overrides.tsv`, если он передавался;
- `population-fallbacks.tsv`, `applied-name-overrides.tsv`.

Новые build-выпуски дополнительно содержат полные UTF-8 отчёты:

- `priority-city-exclusions.tsv`: все отклонённые ru-кандидаты PPLC/PPLA и все
  отсутствующие приоритетные города. `entityType=name|city`, `outcome=excluded|merged`;
  `merged` означает объединение одинакового нормализованного ключа, а не отказ.
  `retainedNameId` указывает сохранённого представителя. Исходные ID/имя/страна/код,
  флаги preferred/colloquial/historic, from/to, файл/строка, reasonCode и русская
  причина сохраняются даже для отклонённого алиаса включённого города.
- `priority-city-coverage.tsv`: каждая распознаваемая строка PPLC/PPLA из cities5000
  до валидации атрибутов, included/canonical, исходные и принятые/объединённые/
  отклонённые ru-строки. Причины отсутствия: ошибка города `cities.bad_*`,
  `no_ru_candidates` (русских строк нет), `all_ru_candidates_rejected` (русские
  строки есть, но все исключены). Их конкретные причины находятся в первом файле.

Причины имён: `names.historic`, `names.bad_fields`, `names.bad_id`, `names.bad_flags`,
`names.invalid_name`, `names.no_playable_letter`, `parent_city_rejected`.
`duplicate_normalized_key` используется только для merged. Некорректные строки
без определимой связи/языка остаются в общей диагностике и не приписываются
выдуманному городу. Population fallback не считается отсутствием города.

У этих TSV нет лимита в 100 примеров. Заголовок создаётся и для пустого файла.
Строки стабильно упорядочены по featureCode/числовому cityId (с fallback на raw ID),
городу/источнику/строке. В значениях экранируются `\\` → `\\\\`, таб → `\\t`,
CR → `\\r`, LF → `\\n`; обратное чтение — посимвольно с разбором этих четырёх
escape-последовательностей, без цепочки неоднозначных replace. Схемы старых TSV
не меняются. В JSON `priority_audit_files` содержит SHA-256 полных файлов.

`priority_coverage` в JSON и раздел markdown/вывод build показывают source/included/
missing отдельно PPLC/PPLA и в целом. `source=included+missing`, для ru-строк
`ru_candidates=accepted_names+merged_names+rejected_names`. Полное покрытие городов
возможно при непустом файле отклонённых исторических алиасов. Структурно валидный
review-кандидат с `coverage_complete=false` сохраняется для разбора; это не означает,
что задача включения всех PPLC/PPLA уже достигнута.

Новая политика build — `import_policy_version=pplc-ppla-current-v1`, генератор —
`catalog-tool-2`; schema остаётся 1, модель — fr-v3. Отсутствие import_policy_version
в старых выпусках означает прежнюю политику, их validate сохраняется. Recalculate
сохраняет происхождение политики, не переимпортирует имена и не создаёт покрытие
исходных TSV из одной SQLite: отчёт явно указывает evaluated=false.

Первый отдельный кандидат для проверки предполагается в
`catalog-tool/build/catalog/pplc-ppla-review-v1/`. Каждый повтор получает свободный
новый номер/версию. Пример после сборки launcher из корня проекта:

```powershell
chcp 65001 > $null
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
./gradlew.bat -PcoreOnly=true :game-core:test :catalog-tool:test :catalog-tool:installDist
& './catalog-tool/build/install/catalog-tool/bin/catalog-tool.bat' build `
  --cities 'geo-names/cities5000.txt' --alternate-names 'geo-names/alternateNamesV2.txt' `
  --centers 'catalog-tool/cultural-centers.tsv' --model 'catalog-tool/model.properties' `
  --name-overrides 'catalog-tool/name-overrides.tsv' `
  --catalog-version pplc-ppla-review-v1 --output-dir 'catalog-tool/build/catalog/pplc-ppla-review-v1'
& './catalog-tool/build/install/catalog-tool/bin/catalog-tool.bat' validate `
  --input 'catalog-tool/build/catalog/pplc-ppla-review-v1/cities-ru.sqlite'
```

Схема/индексы, модель/центры и исходные TSV не меняются. Новая база не копируется
в app assets, не меняет manifest или default paths консоли/benchmark. При ошибке
в `.incomplete-*` остаётся `priority-city-exclusions.partial.tsv` с незавершёнными
записями `unresolved/audit_incomplete`; этот файл не является полным аудитом выпуска.

Отчёт показывает количества входов/выходов, причины исключения (до 100
примеров на причину), распределения букв, F по десятым долям и всех четырёх
сложностей, планы запросов, время и сумму пиков heap-пулов JVM (не RSS).
Счётчики кандидатов и городов не складываются как одна величина потерь.
В отчёте пересчёта входные TSV-счётчики нулевые: источники не читались.

Таблицы: `cities` с ID/страной/featureCode/координатами/населением;
`city_names` с canonical/алиасами, ключами, буквами, lastStart/lastEnd в
UTF-16 и оценками; `catalog_metadata` с версиями и происхождением. Lookup
по language/normalizedKey не уникален; уникален cityId/language/normalizedKey.
Поиск canonical использует частичный индекс, cityId — префикс уникального
индекса. Отдельного runtime-репозитория здесь нет.

validate проверяет схему/индексы, integrity_check/foreign_key_check, имена и
диапазоны по core, каноничность, оценки алиасов и повторный расчёт модели.
В metadata хранятся также тексты конфигурации для независимой проверки базы,
их SHA-256 и SHA-256 исходников. Неизвестная дата снимка обозначается unknown.
Текущая версия алгоритма fr-v4-pplc-bonus; fr-v3 поддерживается для прежних каталогов.
Настройки версионируются отдельными отпечатками.
Одинаковые входы дают одинаковые упорядоченные логические данные; бинарные
байты SQLite и время отчёта не являются критерием воспроизводимости.

Для независимого сравнения повторной полной сборки и пересчёта предусмотрена
проверка SQL-данных (не повторяет формулу или языковые правила):

```powershell
& "$env:JAVA_HOME/bin/java.exe" --class-path "$root/catalog-tool/build/install/catalog-tool/lib/*" `
  "$root/catalog-tool/VerifyRelease.java" `
  "$root/catalog-tool/build/catalog/stage3-v1" `
  "$root/catalog-tool/build/catalog/stage3-v1-repeat" `
  "$root/catalog-tool/build/catalog/stage3-v2" `
  "$root/catalog-tool/build/catalog/release-verification.json"
```

Повторный build запускается с той же версией и входами, но с новым
output-dir `stage3-v1-repeat`. Перед пересчётом для этой проверки измените
веса или центры; проверка требует фактически изменённых оценок. Она сравнит
все города/имена и стабильные metadata двух сборок, неизменяемые поля и
происхождение пересчёта, SHA-256 файлов выпусков и отсутствие WAL/journal.

## Просмотр крайних городов сложности

Три отдельных теста `CitiesDbHumanSanityCheckTest.difficulty1`, `difficulty2`
и `difficulty3` печатают по 50 городов с наибольшим и 50 с наименьшим
familiarityRank внутри соответствующей сложности. Используются canonical
ru-имена без алиасов, равные оценки упорядочены по cityId. В выводе есть
путь/версия базы, название, код страны, ID и сохранённая оценка без округления.

Подготовьте SQLite заранее. Стандартный путь от корня проекта:
`app/src/main/assets/catalog/cities-ru.sqlite`.
Сейчас это активный `pplc-ppla-review-v1`; SHA и версия печатаются перед выборками.
Из корня проекта в PowerShell с JDK 21:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty1' --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty2' --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty3' --console=plain
```

Другую базу можно выбрать явно (относительный путь — от корня проекта):

```powershell
.\gradlew.bat -PcoreOnly=true '-PcatalogDb=C:/path/to/cities-ru.sqlite' :catalog-tool:catalogSanityTest --console=plain
```

Задача выполняется при каждом вызове и показывает stdout успешных тестов.
Все списки доступны также в `build/reports/tests/catalogSanityTest/index.html`
и `build/test-results/catalogSanityTest/` внутри catalog-tool. Обычный `test`
эти три проверки не запускает. Если файл отсутствует, схема не подходит или
в уровне меньше 50 городов, запрошенный тест завершается ошибкой с причиной;
каталог автоматически не создаётся. База открывается только для чтения.
Оценка того, насколько естественно выглядят города, выполняется человеком;
assertions проверяют размер, уровень, уникальность и порядок выборок.

Источник: [GeoNames](https://www.geonames.org/),
[описание TSV](https://download.geonames.org/export/dump/readme.txt).
Данные GeoNames: [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
Известность — настраиваемая эвристика; корректность переводов ограничена
источником и ручными исправлениями. Датированные имена сейчас исключаются
консервативно, без календарной интерпретации границ.

## Модель v4 и пересчёт

Текущая генерация: algorithm_version=fr-v4-pplc-bonus, generator_version=catalog-tool-4.
База B вычисляется прежними весами 0.35/0.20/0.45; только PPLC получает
F=B+bonus.pplc*(1-B). Обязательный параметр bonus.pplc=0.5 находится в model.properties.
Пороги: 0.675 / 0.4585 / 0.288127, сравнение без округления.

validate выбирает формулу по metadata: fr-v3 использует прежний конфиг без bonus.pplc,
v4 требует этот ключ; неизвестные версии/ключи и некорректные результаты отвергаются.
recalculate читает старую модель для проверки входа, но выпускает новый v4-снимок.
Имена, страны, схема и индексы сохраняются. Родитель и source_catalog_sha256
указывают на непосредственный вход. Старый файл не перезаписывается.

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :catalog-tool:installDist
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat recalculate --input app/src/main/assets/catalog/cities-ru.sqlite --centers catalog-tool/cultural-centers.tsv --model catalog-tool/model.properties --catalog-version pplc-bonus-v1 --output-dir catalog-tool/build/catalog/pplc-bonus-v1
```

Команда предназначена для ещё не активированного исходника country-names-v1;
выходная папка должна быть новой. После активации для повторения используйте
сохранённую исходную БД и новый output-dir/version. GeoNames TSV для recalculate не нужны.

## English stage 22 (format 2)

`--languages ru,en --profile-config catalog-tool/language-profiles.properties` builds one union file with independent language views. Russian configuration and source admission stay unchanged. English uses `english-ascii-latin-source-order-v1`: consider every main asciiname, then Latin aliases from language-coded/untagged source rows; exclude service/link/post/airport records, other scripts, digits (whole name), historic, expired/future/malformed periods for all feature codes. Colloquial aliases are eligible only for PPLC/PPLA. Periods use inclusive year/month/day bounds and fixed 2026-11-12 from the EN configuration; empty endpoints are unbounded.

Canonical: first eligible preferred-en by original source line, otherwise main asciiname, otherwise first eligible alias with an explicit diagnostic. Deduplication is per city/en/key and retains the main record when present. Cities without any playable names are excluded and reported; missing raw en does not exclude a valid asciiname. No cross-script transliteration or separator-insensitive exact search is added.

IDs: B=1000000000000; EN main=B+cityId, EN alternate=2B+alternateNameId. Source IDs must be positive and less than B. RU IDs/schema 2 are preserved; collisions stop publication. Original source ID/language/line/display and merge target are in en/en-name-provenance.tsv. Other full reports: missing-en-source.tsv, excluded-en-cities.tsv, priority-city-coverage.tsv and priority-city-exclusions.tsv. Quality counters distinguish raw en coverage, main admission and canonical fallback. Country translations remain explicitly language-scoped; target codes come from each language's accepted cities.

English model-en.properties and cultural-centers-en.tsv are editable and independent; v4 bonus/thresholds stay .5 and .675/.4585/.288127. Centers: London, New York, Los Angeles, Toronto, Sydney. Recalculate changes only the selected language and preserves the other view. Paths below are relative to the project root; use a fresh output directory/version on every publication.

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :catalog-tool:installDist
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages ru,en --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version english-min15000-v1 --output-dir catalog-tool/build/catalog/english-min15000-v1
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat recalculate --languages en --profile-config catalog-tool/language-profiles.properties --input app/src/main/assets/catalog/cities-ru.sqlite --catalog-version english-adjusted-v2 --output-dir catalog-tool/build/catalog/english-adjusted-v2
```

Activation requires a zero full-value RU semantic diff against the previous asset and joint replacement of DB/manifest/readiness declarations. Existing user preferences and records are retained. Roll back with the previous coherent application/catalog pair, not just an RU-only DB under an enabled English selector.

## English population eligibility

Production `en.minPopulation=15000` is independent of model `population.min=5000`.
After the existing population fallback, compute difficulty using the EN model before admission:
`population >= minPopulation OR featureCode == PPLC OR EN difficulty == 1`.
PPLA has no separate exemption. Valid names remain mandatory; all retained aliases and IDs stay unchanged.
Absent minPopulation means legacy 0; negative/non-numeric/overflow values or nonzero RU cutoffs fail before publication.

Optional metadata `language.en.min_population` and `language.en.population_policy_version=minimum-population-capital-easy-v1`
is checked as a pair; absence of both retains legacy compatibility. Repack and same-model recalculation preserve it.
For filtered catalogs, changes to EN model/centers require a full source rebuild: recalculation cannot restore previously excluded easy cities.
RU-only recalculation leaves EN unchanged. Changing the cutoff also requires a rebuild.

`cities.source_below_min_population` counts feature-eligible source cities below the cutoff; admitted_by_population/capital/easy
are independent, overlapping flags. `cities.admitted_unique` counts eligibility decisions once, before name validity.
`cities.no_usable_en` counts admitted cities with no playable names; `cities.below_min_population` counts rejections.
`retained-below-population.tsv` lists only actually retained cities with population/difficulty/keptByCapital/keptByEasy.
`excluded-en-cities.tsv` lists every excluded city with the population decision or name failure.
Raw EN presence/missing reports use the complete valid source inventory before the filter, not the retained subset.

## English feature eligibility

The first EN admission rule accepts only PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD.
Other types are rejected before ranking, population admission and main/alias preparation, even if easy or populous.
After structural source validation, keep the complete inventory for raw-en coverage; the new full exclusion reason
is cities.unsupported_en_feature_code, with featureCode and an empty difficulty (not calculated).
Feature-pass counters precede population/name counters. Russian admission and shared RU rows remain unchanged.
PPLCD receives no new population or naming exemption. The name and population policy versions stay unchanged.
Optional metadata language.en.feature_policy_version=allowed-feature-codes-v1 and language.en.allowed_feature_codes
record the exact list. Validation scopes the constraint to EN names; absent optional keys retain legacy behavior.
Repack/recalculate preserve input feature metadata, without stamping legacy releases with a new policy.
Change the allowlist through a full source build. See codex-artifacts/en_import_rules.md §0.

## Current apostrophe profiles and legacy storage

Working rules are russian-apostrophe-v2 / english-apostrophe-v2. Supported apostrophes
U+0027/U+2019/U+02BC normalize to ASCII apostrophe as a separate, hyphen-like separator.
Storage validation chooses the exact rules/normalization pair declared in metadata;
legacy RU rejects apostrophes and legacy EN removes them. Loading a catalog validates
its persisted key/letters/ranges before preparing current keys from displayName in memory.
DB/manifest remain unchanged. Future current-profile imports use format2 with --languages;
the unversioned RU-only build explicitly keeps legacy semantics. See codex-artifacts/apostrophe_normalization_rules.md.

## Замена только английской выборки

После изменения правил апострофа EN можно повторно импортировать без RU-импорта.
`replace-english` принимает проверенный baseline format2 ru,en и проверенный EN-only
пакет с текущим профилем. Источники, модели/центры, даты и прочие политики должны
совпадать. Общие cities с отличающимися значениями и конфликты nameId отклоняются;
RU строки/descriptor/counts остаются неизменными. Оба входа read-only, output должен
быть новым. Не использовать общий current ru,en build, если требуется сохранить RU v1.

```powershell
$env:JAVA_HOME='C:/Program Files/Android/Android Studio/jbr'
.\gradlew.bat :catalog-tool:installDist --max-workers=2
$env:CATALOG_TOOL_OPTS='-Xmx1536m'
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages en --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version english-apostrophe-en-source-v2 --output-dir catalog-tool/build/catalog/english-apostrophe-en-source-v2
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat replace-english --input build/en-catalog-reimport-according-to-new-apostrophe-rules/baseline.sqlite --english-input catalog-tool/build/catalog/english-apostrophe-en-source-v2/cities-ru.sqlite --catalog-version english-apostrophe-v2 --output-dir catalog-tool/build/catalog/english-apostrophe-v2
```

Перед запуском сохранить текущую DB/manifest пару в baseline.sqlite и baseline-manifest.json
в указанной папке. Полная проверка diff предшествует замене assets. Повторять команды
с новыми output/version; опубликованные выходы не перезаписываются. Откат: вернуть
согласованную baseline пару и прежние release pins, пересобрать приложение. Пользовательские
DataStore/TOP10 не очищать, поддержку legacy storage/current runtime сохранять.

Активная поставка после EN reimport: `english-apostrophe-v2`, schema2/format2,
filename cities-ru.sqlite. EN31717 городов/97831 имя/66114 aliases; RU33401/34428/1027.
EN storage использует english-apostrophe-v2, RU сохраняет russian-stage2-v1.
Восстановлено388 прежде объединённых имён, одно имя объединено новым separator key;
города, показатели сложности/известности и названия стран не изменились.
Подробные hashes/diff/rollback: openspec/changes/en-catalog-reimport-according-to-new-apostrophe-rules/implementation-report.md.

## Ключи separator profiles v3

Current RU/EN: russian-separators-v3 / english-separators-v3. После проверки символов
и прежней унификации glyphs/пробелов крайние дефисы/апострофы удаляются, соседние
повторы каждого вида схлопываются отдельно. Display/ranges неизменны. V1/V2 storage
семантика сохранена; legacy ключ не сравнивается с current ключом. EN source build
дедуплицирует по v3; replace-english проверяет совместимость и сохраняет RU полностью.
Для нового повторного импорта использовать новые version/output-dir, baseline копировать
до сборки: english-separators-en-source-v3 → english-separators-v3 (команды те же,
что в разделе замены EN, с новыми version/path). Исходники/модели/пороги не менять.

Активная поставка после separator cleanup: english-separators-v3, EN31717 городов/
97734 имени/66017 aliases. RU storage33401/34428 не изменён. Новые runtime профили
RU/EN — separators-v3, EN disk profile — v3, RU disk — russian-stage2-v1.
Новые output/version: english-separators-en-source-v3 и english-separators-v3;
baseline для replace-english расположен в build/repeated-or-terminal-hyphens-or-apostrophes.
Полные команды/diff/rollback: openspec/changes/repeated-or-terminal-hyphens-or-apostrophes/implementation-report.md.

## Русская выборка: feature filter и ручные имена

Текущие новые RU builds используют ru-feature-manual-v2 и существующий профиль
russian-separators-v3. Первое правило — только PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD.
Подробно: codex-artifacts/ru_import_rules.md. ru.supplementalNames в profile-config
подключает TSV geonameid/asciiname/russian_name; GeoNames canonical имеет приоритет,
manual становится alias или canonical при отсутствии пригодного GeoNames имени.
Неподдерживаемый символ/no playable letter — skipped с причиной; структура/UTF8/ID/
asciiname mismatch — fatal. TSV не исправляется, все строки учитываются в отчёте.

```powershell
$env:JAVA_HOME='C:/Program Files/Android/Android Studio/jbr'
.\gradlew.bat :catalog-tool:installDist --max-workers=2
$env:CATALOG_TOOL_OPTS='-Xmx1536m'
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages ru --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version ru-feature-manual-source-v1 --output-dir catalog-tool/build/catalog/ru-feature-manual-source-v1
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat replace-russian --input build/update-import-rules-for-ru-catalog/baseline.sqlite --russian-input catalog-tool/build/catalog/ru-feature-manual-source-v1/cities-ru.sqlite --catalog-version ru-feature-manual-names-v1 --output-dir catalog-tool/build/catalog/ru-feature-manual-names-v1
```

Перед запуском сохранить согласованную baseline DB/manifest пару и unsigned APK в
build/update-import-rules-for-ru-catalog. Outputs должны быть новыми. replace-russian
проверяет source/model/date совместимость и общие cities, сохраняет все EN строки и
language.en metadata, обновляет primary RU provenance. Файлы inputs read-only.
Сначала полный diff и validation, затем замена assets парой. Откат: вернуть baseline
пару и прежние pins, пересобрать с прежней profile compatibility; settings/TOP10 не очищать.
Изолированные legacy RU-only build и старые storage profiles не получают feature filter
или manual source автоматически. EN importer/policies не меняются.

Активная поставка после RU refresh: ru-feature-manual-names-v1, RU34831 город/35837
имён/1006 aliases, EN31717/97734 полностью сохранён. Оба storage/current профиля —
соответствующий separators-v3. Из2760 ручных имён2758 canonical,1 alias,1 skipped.
Полный diff/hashes/команды/rollback: openspec/changes/update-import-rules-for-ru-catalog/implementation-report.md.
# Квалификация поставки и Android runtime

Полная проверка эталонной SQLite остаётся обязательной при подготовке/проверке новой поставки:
offline `CatalogDatabase.validate` проверяет сформированные данные, а Android
`CatalogQualification` в `androidTest` проверяет настоящий bundled asset через
`CatalogCompatibilityTest.realAssetAndManifest` и остальные отрицательные проверки схемы/связей.
В `realAssetAndManifest` также вызывается `CatalogQualification.validateStoredNames` для всех
RU/EN/UK-имён: сохранённые ключи, игровые буквы и диапазоны должны соответствовать именам.
При загрузке строк сессии эти производные повторно не вычисляются; простые проверки
полей сохраняются. Следующая фаза построения поисковых индексов остаётся прежней.
`CatalogSnapshotTest` проверяет отображение корректных данных, простые поля и новую границу
доверия; отказ неверным сохранённым производным проверяет `StoredNameQualificationTest`.

Для адресного Android-прогона используйте настроенное устройство и
`:app:connectedDebugAndroidTest` с фильтром
`-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.data.catalog.CatalogCompatibilityTest,com.cosmicpickle.citychain.data.catalog.ApostropheCatalogTest,com.cosmicpickle.citychain.data.catalog.CatalogSnapshotTest`.
Не заменяйте квалификацию одной `verifyCatalogAsset`: эта Gradle-задача подтверждает
байтовую идентичность/декларации, но не полную корректность эталона.

При запуске партии полная квалификация не повторяется. Android runtime проверяет размер,
SHA-256, поддерживаемые версии/профили и небольшую таблицу metadata; при повреждении
рабочей копии восстанавливает её из APK через проверенный временный файл. Непригодный
asset приводит к ошибке загрузки. Изменение этой политики не изменяет offline-валидацию
или содержимое каталога.

