# Design

## Context

Мотивация — proposal.md. EnglishImporter сейчас сохраняет полный валидный source inventory,
вычисляет EN difficulty для population admission, затем обрабатывает main asciiname и aliases.
RU использует другой Importer. MultilanguageCatalogTool объединяет языковые города, а страны
выбирает по фактическим targets каждого языка. Это позволяет ограничить EN без удаления RU.

Baseline: `english-min15000-v1`, SHA256 `bdf6a3127c0aad00c1ce78bd8e774379fcaa23b9cae3d061d9032f457b3969b6`.
Read-only отбор разрешённых кодов по нему дал EN31717 cities/97444 names/65727 aliases,
difficulty315/2435/13593/15374,244 country names; union47424. Удаляется2494 EN cityId
и4356 имён. Из2494 городов984 остаются для RU;1510 EN-only строк покидают общий cities.
RU baseline33401/34428/1027/244, difficulty375/2674/9956/20396.

Опубликованных main specs нет. Предыдущее population-изменение предполагает сохранение
типов при выполнении population/PPLC/easy: новая allowlist добавляет самостоятельное AND,
не меняя population policy. Ручной TSV русских предложений не является источником каталога.

## Goals / Non-Goals

**Goals:** новый первичный feature-фильтр EN, сохранение остальных значений и RU, проверяемая
политика/отчётность, одна квалифицированная сборка и подключение.

**Non-Goals:** классифицировать города по смыслу названия, исправлять PPL/PPLA разметку,
добавлять исключения населения для PPLCD, менять name/letter/model policies, схемы или UI.

## Decisions

### 1. Фиксированный список только в EN admission

Зафиксировать в catalog-tool одну политику с точным набором
`PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD`. Применять её только к настоящему EN importer,
а не RU или синтетическому профилю старых тестов. CLI/config расширять необязательно:
пользователь запросил один конкретный набор, а не настройку произвольных фильтров.

После структурной проверки source строки сохранить её в общем inventory, затем первым
семантическим решением проверить featureCode. Запрещённые города не передавать в RankingModel,
population admission или подготовку main/aliases. Структурные ошибки исходника по-прежнему
обрабатываются валидатором; «первое правило» не требует разбирать повреждённые поля без проверки.

Итоговый допуск:
`allowedFeatureCode AND (population>=15000 OR featureCode=PPLC OR EN difficulty=1) AND usableNames`.
Пороги, fallback5000, EN модель/центры и source-order canonical/ID правила не менять.
PPLCD разрешён как тип, но не добавляется в isPriorityCity или population exemption:
его статус, разговорные имена и dates обрабатываются прежними правилами.
Даже minPopulation0 не отменяет feature-фильтр нового EN импорта.

### 2. Документ правила и совместимость metadata

Во время apply добавить `## 0. Первичный отбор по featureCode` сразу после заголовка
en_import_rules.md, до прежнего §1. Указать восемь кодов, исключение всех остальных,
действие только на EN, последующие population/name rules и обновить ссылки §2/§6/§7.
Это обеспечивает буквальное расположение правила в начале без перенумерации всей документации.
README обновить в пределах нового поведения. Сейчас меняются только OpenSpec artifacts.

Предлагаемые дополнительные поля полной metadata карты/manifest:
- `language.en.feature_policy_version=allowed-feature-codes-v1`;
- `language.en.allowed_feature_codes=PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD`.

Они не становятся обязательными CatalogLanguages.fields. Database.validate проверяет
парность, известную версию, точное каноническое значение списка и отсутствие EN names,
связанных с кодом вне allowlist. Проверка относится к EN join, не ко всем cities.
Отсутствие обоих ключей означает legacy; один ключ/неизвестная версия/повреждённый список
отклоняются до публикации. EN_IMPORT_POLICY_VERSION остаётся прежней политикой имён/ID,
population metadata сохраняется отдельно. Обновлять validators Android/console ради новых
optional полей не требуется, если существующие readers уже допускают такие ключи.

Repack и recalculate сохраняют полную карту metadata входа. Нельзя автоматически добавлять
новую feature policy при repack/recalculate legacy без фактического отбора. Старое ограничение
recalculate изменённой EN модели на population-filtered каталоге сохраняется. Смена состава
allowlist требует full build из источников, не адресного пересчёта рангов.

### 3. Отчётность без потери source inventory

Не удалять source IDs из census: raw English присутствие и source.missing_en_cities считаются
по всем прежде валидным source cities. Для текущего снимка raw missing47637 сохраняется.
Отдельно хранить причины admission; новый код отказа `cities.unsupported_en_feature_code`.
В полном excluded-en-cities.tsv добавить featureCode; для feature-отказа difficulty можно
оставить пустой с явным смыслом «не вычислялась», не подставлять фиктивный уровень4.
Feature rejection предшествует population/no_usable_en и не увеличивает их counters.

Публиковать source totals, feature-pass/rejected counts и разбивку исключённых по кодам;
admitted_by_population/capital/easy относятся только к прошедшим feature-проверку.
Population-retained-below отчёт содержит только фактически допущенные города. CountryImport
продолжает обрабатывать страновые ru/en records независимо от городского фильтра.
PriorityAudit остаётся полным и reconciled, без pending; при необходимости описать новую
причину в reasonText. PPLC/PPLA по определению в списке, их прежнее поведение не меняется.

### 4. Свежая сборка и сравнение перед подключением

Сохранить baseline DB/manifest и hashes. Из тех же cities5000.txt, alternateNamesV2.txt,
countryInfo.txt, RU overrides и language configs построить одну новую совместную поставку
`english-feature-codes-v1` в новой папке. Не выполнять DELETE только в активном asset:
будущий build должен воспроизводить результат. Полный EN rebuild без соответствующего RU
прохода необязателен архитектурно, но существующий совместный builder уже сохраняет RU точно.

Обязательные сравнения по всем колонкам в обе стороны:
- RU city_names/country_names и cities всех RU IDs; все RU descriptor/config/count metadata;
- new EN city_names = baseline EN rows JOIN cities WHERE featureCode IN allowlist;
- new cities = baseline RU IDs union оставшиеся EN IDs, с прежними атрибутами;
- EN country_names = прежние переводы фактических retained EN targets;
- модель/центры/name/letter policies, rank/difficulty/IDs оставшихся EN без изменений.

Подтвердить counts из Context, полные списки удалённых2494 EN IDs и их кодов,
сохранение241 PPLC и315 easy, отсутствие forbidden EN names, неизменные input/config hashes.
Полные built-in integrity/schema/ranges/model recomputation также обязательны.
Если baseline изменился, явно зафиксировать новый вход и пересчитать ожидания;
не активировать несовпавшую поставку. Counts не заменяют full-value diff.

После успешной квалификации совместно заменить asset cities-ru.sqlite и matching manifest;
schema2/format2, readiness ru,en остаются прежними. Обновить существующие version/SHA/count pins
в EnglishAcceptanceTest, ReducedEnglishCatalogTest, CatalogLifecycleTest, ConsoleCatalogTest
и BenchmarkTest, сохранив смысл проверок. Старые маленькие fixtures не пересоздавать без причины.

### 5. Проверки только по изменению

Маленький mixed fixture проверяет каждый разрешённый код (включая отсутствующий в production
PPLCD), запрещённые PPLX/PPLH/PPLQ и прочие/неизвестные коды; большой population и easy
не обходят feature policy. Одна общая RU+EN запись с запрещённым кодом подтверждает RU retention.
Проверить aliases, ID/rank identity, feature reason priority, raw coverage, country targets,
optional metadata malformed/legacy, repack/recalculate preservation и синтетический профиль.
Существующие EnglishImport/EnglishPopulation tests переиспользовать, не повторять их матрицы.

После одного полного build — полный semantic diff, asset guard, адресные JVM consumer tests,
сгруппированные release build/lint. Standalone benchmark тестировать загрузкой asset без80
поисковых замеров; root и standalone Gradle запускать последовательно из-за общего game-core build.
Один адресный Android smoke на одном доступном устройстве: counts и разрешённый город,
отсутствие выбранного запрещённого ID в EN exact/identity lookup, gameplay и AI, сохранение
того же ID в RU если он общий; EN/RU engine Start и close, payload/cache освобождаются.
Установка поверх без очистки настроек/рекордов и изменений системных настроек телефона.
Не повторять UI/IME/TalkBack/screenshots/device matrix или full memory campaign.

## Risks / Trade-offs

- Общая таблица содержит запрещённые для EN коды из RU → проверять language-scoped имена,
  не вводить глобальное ограничение cities.featureCode и не удалять общие города.
- Easy exception обходит allowlist из-за скобок → отдельное первое AND, fixture с easy PPLX.
- Ранний фильтр искажает raw coverage → отдельный source inventory, source counters до admission.
- Разметка PPL/PPLA не гарантирует юридический статус города → исполняется конкретный набор
  кодов; дополнительная семантическая очистка остаётся отдельной задачей.

## Migration Plan

Сначала кандидат и нулевые diff, затем одна согласованная замена DB/manifest. Новая version/hash
использует существующий installer/lifecycle. Пользовательские хранилища не мигрируются.
Записать hashes, counts, before/after SQLite/APK размеры, команды и результаты в implementation-report.md
рядом с change. Откат — сохранённая согласованная baseline пара и соответствующая сборка,
с сохранением исправления catalog-memory-free-issue. Архивация отдельно после просмотра.
