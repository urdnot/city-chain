# Design

## Context

Мотивация и рамки — proposal.md. Принятый asset: english-stage22-v1, SHA256 9d3fb6b60a77c4c7fc601b882e5335c3ffe2081419476e86e0fed730bae65e78. Он объединяет RU и EN в одном cities-ru.sqlite, schema2/format2. EnglishImporter сейчас рассматривает все валидные source cities; MultilanguageCatalogTool собирает объединение городов и уже вычисляет country target codes отдельно по языкам. CLI загружает конфиги через ImportLanguageProfile; явного ограничения населения пока нет.

Read-only проверка текущей SQLite по population>=15000 OR PPLC OR EN difficulty=1 дала EN34211 canonical cities/101800 names/67589 aliases. EN difficulty:315/2479/14989/16428; EN target countries=244; union cities=48934. Сохраняются все241 PPLC и все315 easy cities. Исключения возвращают40 городов ниже порога: все40 одновременно PPLC/easy, поэтому добавляются один раз. PPLA исключаются1052. Это ожидания данного baseline, не универсальные counts будущих исходников. RU baseline:33401 cities/34428 names/1027 aliases/244 countries, difficulty375/2674/9956/20396.

CatalogLanguages.fields — фиксированный обязательный набор provenance-полей. Repack/recalculate сохраняют полную metadata-карту, а descriptor содержит только обязательные поля. Android/console/benchmark уже выбирают язык; в тестах есть pins версии/SHA/EN count, которые потребуется обновить. Исправленный lifecycle закрытых каталогов сохраняется.

## Goals / Non-Goals

**Goals:** воспроизводимое ограничение EN с независимыми исключениями PPLC и difficulty1, точное сохранение RU и оставшихся EN-строк, компактная совместная поставка с доказательствами совпадения и безопасным подключением.

**Non-Goals:** ручное DELETE только в asset, отдельная SQLite на каждый язык, изменение source population, дополнительные исключения кроме PPLC/easy, новый способ выбора canonical, перерасчёт баланса или изменение архитектуры загрузки. Исправления runtime памяти из catalog-memory-free-issue не откатываются.

## Decisions

### 1. Порог является параметром импорта EN

Добавить en.minPopulation=15000 в catalog-tool/language-profiles.properties и провести параметр через Main/ImportLanguageProfile к EnglishImporter. Значение — неотрицательный Long; отсутствующий параметр означает legacy0 для старых fixtures/configs, но production-конфиг явно содержит15000. Отрицательные/нечисловые/overflow значения отклоняются до публикации. RU не получает нового фильтра: ненулевой порог для RU отклоняется, RU configs не редактируются.

Не путать eligibility с population.min=5000 в ranking model. Последний нормирует существующую формулу и остаётся5000. Модель v4, bonus0.5, пять EN-центров, difficulty thresholds и rules versions не меняются. Для оставшихся cityIds ранги, сложности, IDs и все имена должны совпасть с baseline.

После чтения source population применяется прежний fallback5000. Перед eligibility для source city вычислить RankingModel.calculate(city,"en") по переданному EN snapshot: допуск = population>=minPopulation OR featureCode==PPLC OR calculatedDifficulty==1. EN-модель нужно явно передать в EnglishImporter из ImportLanguageProfile, не подставлять RU-модель и не выводить сложность из населения/статуса вручную. Сначала рассчитать показатель для решения, затем готовить main/aliases; финальная запись ранга использует ту же модель. Вычисления не меняют модель или значения rank/difficulty, а только порядок принятия решения.

Оба исключения независимы даже при полном пересечении ниже порога в текущем baseline. В тесте нужны capital-not-easy и non-capital-easy с контролируемой fixture моделью, без изменения production-конфигов. PPLA не является отдельным исключением; он проходит при population>=minPopulation или difficulty1. Решение относится ко всему cityId; пригодность имён и source-order canonical/dedup сохраняются. Если пригодных имён нет, ни столица, ни easy-статус не оправдывают создание непригодного имени. RU/EN строки разделены языком; исключение EN не удаляет RU.

### 2. Исходное покрытие и новая причина исключения различаются

Сохранить отдельный полный inventory валидных source cityIds для raw en presence, даже если часть не проходит population. В том же source pass считать raw en до population-фильтра; 47637 raw missing остаётся прежним исходным фактом. Не запускать повторное чтение alternateNames для каждого отчёта.

Причина cities.below_min_population применяется только при population ниже порога, non-PPLC и EN difficulty2–4. Full excluded-en-cities.tsv содержит cityId, source line/name, population, threshold, EN difficulty и решение. Отдельно сохранить полный retained-below-population.tsv с признаками keptByCapital/keptByEasy для сохранённых ниже порога; оба признака могут быть true. PriorityAudit должен описывать причину и reconcile с новым EN: все пригодные PPLC сохраняются, PPLA могут отсеиваться. Строки не должны оставаться pending в audit.

Отчёт разделяет: source cities ниже порога до исключений; допуск по population/PPLC/easy; города без пригодных имён среди допущенных;35720 исключённых cityIds из ранее принятого EN. Счётчики имеют разные основания. Для статистики достаточно трёх независимых признаков и отдельного уникального total: не суммировать пересекающиеся множества. Перечень удалений и исключения фиксируются полностью:40 сохранённых ниже порога cityIds, их пересечение capital/easy=40, удалённых PPLC=0, PPLA=1052.

### 3. Явная policy metadata без несовместимой миграции

Записывать дополнительные ключи language.en.min_population и language.en.population_policy_version=minimum-population-capital-easy-v1 в полную metadata-карту и manifest/quality report. Версия явно задаёт исключения PPLC/difficulty1. Не делать ключи обязательными CatalogLanguages.fields для всех языков: это ломает legacy fixtures/RU descriptor. При наличии ключей CatalogDatabase.validate требует корректной пары, известной версии, валидного числа и отсутствия EN names, нарушающих весь OR-предикат; совпадение difficulty с EN-моделью проверяется существующей recomputation. Отсутствие обоих ключей — legacy без cutoff. Прежняя проектная minimum-population-v1 не публиковалась и не означает новую политику исключений.

Существующая EN import_policy_version продолжает описывать имена/ID; их семантика не меняется. Repack сохраняет eligibility metadata. Recalculate с той же EN-моделью/центрами или только для RU сохраняет её и city sets. Изменение модели/центров EN может перевести ранее исключённый малый город в easy; из урезанной БД восстановить его невозможно. Поэтому для этой политики при изменении EN model/centers hashes адресный recalculate должен до публикации требовать полный rebuild из источников, а не молча выдавать неполный набор easy-городов. Изменение cutoff также требует полного rebuild. Текущая публикация использует production15000 и прежнюю модель.

### 4. Одна полная сборка с неизменным RU

Один MultilanguageCatalogTool.build ru,en из локальных cities5000.txt, alternateNamesV2.txt, countryInfo.txt с прежними RU/EN model/centers/overrides/as-of2026-11-12. Выход — новая отдельная папка, version english-min15000-v1. Строить свежую SQLite с индексами, а не оставлять неуплотнённые страницы после ручного DELETE. Schema2/format2 и путь asset не меняются.

Union строится из фактически допущенных языковых городов; city без EN остаётся при наличии RU. Никаких изменений population/featureCode/координат общих RU cityIds. CountryImport.finish получает фактический набор стран каждого языка: RU244 строки сохраняются, EN244 переводов ожидаются для текущего снимка. Удаление дополнительных EN country names не меняет RU country_names и русские подписи стран; правила fallback не переписываются.

Альтернатива «фильтровать только runtime AI» не уменьшает asset или human lookup и нарушает требование исключения cityId. Альтернатива «однократно вырезать asset» без изменения импортного конфига теряет фильтр при следующем build. Новый CLI для общей фильтрации готовых БД не нужен: достаточно существующего воспроизводимого build.

### 5. Квалификация и подключение одной пары

Перед запуском сохранить текущий asset/manifest и SHA как локальный baseline, не менять исходный файл на месте. Если активная поставка к apply отличается от указанного baseline, сначала пересчитать ожидания и явно отразить изменение входа, не подменять критерии молча.

До активации обязательны встроенная validation с recomputation модели и полный двусторонний EXCEPT diff:
- old RU city_names = new RU city_names; old RU country_names = new RU country_names;
- old cities для RU cityIds = new cities для тех же IDs; RU descriptor/config hashes/counts не меняются;
- new EN city_names = old EN city_names JOIN old cities WHERE (population>=15000 OR featureCode='PPLC' OR old EN difficulty=1) по всем колонкам;
- cityId set и атрибуты нового union равны old RU IDs ∪ old EN IDs с тем же OR-предикатом; нет orphan rows или нарушителей полного правила;
- прежние множества всех241 PPLC и всех315 EN difficulty1 cityIds полностью сохранены со всеми именами/значениями, без двойного учёта пересечений.

Counts выше — дополнительные assertions, не замена сравнению значений. При ненулевом RU diff либо несовпадении EN subset кандидат не подключается. Новый difficulty distribution вычисляется из сохранённых difficulty; модель и границы не подгоняются. Сохранить source/config hashes, population exclusions, размеры SQLite/release APK до/после и итоговые counts в implementation-report.md change; точный выигрыш размера заранее не обещается.

После нулевых diff совместно заменить app/src/main/assets/catalog/cities-ru.sqlite и catalog-manifest.json. Readiness остаётся[ru,en], обычный build guard проверяет новую пару. Обновить только связанные pins в EnglishAcceptanceTest, CatalogLifecycleTest, ConsoleCatalogTest и BenchmarkTest. Маленькая legacy English fixture с profile threshold0 остаётся валидной; её не нужно пересобирать только из-за нового production cutoff.

### 6. Ограниченный пакет проверок

Одна небольшая mixed TSV fixture: population14999/15000/15001, малые capital-not-easy/non-capital-easy/capital-easy/non-capital-not-easy, PPLA с разным допуском, общий RU/EN город с aliases, EN-only orphan, fallback5000, raw en для исключённого города и страна без оставшихся EN-городов. Контролируемая fixture модель проверяет независимость исключений, production-файлы модели не меняются. В том же catalog JVM pack — CLI/profile validation, policy metadata, пересечения без дублей, IDs/ranks, RU integrity, сохранение metadata при repack/неизменной модели recalculate и отказ recalculate изменённой EN-модели с требованием full rebuild. Legacy0 fixture не дублирует importer suite.

После одной полной сборки и diff — сгруппированные release build/lint и только связанные tests/pins загрузчиков. Standalone benchmark вызывается адресным тестом либо help/compile без запуска80 замеров; Android и console используют тот же asset, не отдельные повторные импорты.

Один адресный Android smoke на одном доступном устройстве: открыть новый EN, проверить count/descriptor, известный оставшийся cityId, отсутствие выбранного исключённого ID в lookup/gameplay/AI, engine start, штатный close, затем RU start/контроль прежнего имени. Предпочтителен тот же телефон256МиБ для сопоставимого диагностического open time/heap, но новая полноценная memory campaign/пять фаз не требуются. Сохранение пользовательских DataStore/TOP10 и lifetime подтверждается существующими связанными контрактами, без очистки/переустановки с удалением данных. UI/IME/glyphs/layout не меняются: screenshots, TalkBack, повороты и полная матрица stage19/22 не нужны.

## Risks / Trade-offs

- Исключения PPLC/easy пересекаются → хранить оба признака, считать уникальные cityIds; текущие40 городов не превращаются в80.
- Easy определяется после фильтра и теряется малый non-capital → EN ranking до eligibility, тест независимых исключений.
- Новая EN-модель делает удалённые города easy → требование полного rebuild при изменении EN model/centers на filtered каталоге.
- Малые PPLA сложности2–4 исключаются → полный список1052 из текущего baseline; PPLA не получает неоговорённой льготы.
- Применение порога к ranking population.min изменит ranks RU/EN → отдельный eligibility config и полный retained-row diff.
- Raw missing-en сужается вместе с admitted inventory → считать исходное наличие до cutoff и отдельно публиковать reasons.
- Удаление общих городов повреждает RU → union всех допущенных языков и двустороннее сравнение RU до активации.
- EN всё ещё содержит много aliases → показать фактические размеры/prepare time без обещаний, не расширять эту задачу оптимизацией индекса.

## Migration Plan

Квалифицировать отдельный candidate, затем подключить DB/manifest одной согласованной поставкой и установить сборку поверх существующей при адресной проверке. Новый hash/version создаёт новую проверенную локальную копию; старые файлы не удаляются при жизни handles. User settings, TOP10 и выбор языка сохраняются. Откат — согласованная предыдущая DB/manifest/APK пара с baseline SHA, без отмены исправления освобождения памяти. Общий план и завершённые change artifacts не переписываются.
