# Design

## Context

Мотивация и подтверждённый scope — proposal.md. Пользователь разрешил правила и код для
RU/EN, прямо исключил изменение каталога. Схема2/format2 и поставка english-feature-codes-v1
остаются прежними. DB SHA25631542829191c5418c3432cbd2ffb9bb626244e50d755593100e25b077a157dab,
manifest SHA256d74b4a80201e8c5f9e164b1cb5b9a0011bfdbd59f66499df74a5489f44b77e85.

Наблюдаемое поведение:
- RussianNameParser распознаёт Letter/Space/Hyphen; апостроф недопустим. Normalizer
  схлопывает пробелы и убирает их вокруг дефиса, но оставляет повторные/крайние дефисы.
- EnglishCityNames удаляет punctuation и U+02BC. Поэтому John's даёт johns; игровые
  буквы уже выбираются только из a–z, с пропуском конечной x.
- Текущие профили russian-stage2-v1/english-stage22-v1 совмещают нормализацию и правила букв.
  Registry хранит один профиль на язык и строго сравнивает обе версии.
- Android CatalogSnapshot и ConsoleCatalogLoader готовят InMemoryPlayerCitiesLookup
  из displayName и строго сверяют его с persisted key/letters/ranges. CatalogDatabase.validate
  тоже перепроверяет displayName выбранным профилем. Это полезная защита, её нельзя удалять.

В действующей EN выборке2896 имён/1742 cityId содержат один из согласованных апострофов.
Их старые ключи удаляют символ. В RU таких сохранённых имён нет. Заменить EN normalizer
без совместимости означает сломать загрузку; оставить старый working key — сломать exact.

## Goals / Non-Goals

**Goals:** новые согласованные правила двух языков, честное версионирование, неизменный
каталог с проверкой прежней семантики и единым новым рабочим индексом.

**Non-Goals:** full import/repack/recalculate или переиздание asset, новые имена, aliases
без апострофа, уравнивание разделителей, новый fuzzy алгоритм, UI/AI/баланс/рекорды.
Не вводить универсальную платформу миграций произвольных языковых изменений: совместимость
покрывает конкретные известные пары legacy/current RU/EN и уже существующие synthetic profiles.

## Decisions

### 1. Точное правило символов

Поддержать именно согласованные U+0027 ASCII apostrophe, U+2019 right single quotation mark
и U+02BC modifier letter apostrophe. В key все три становятся U+0027; displayName неизменен.
В EN проверка этих символов должна идти до общего удаления punctuation и до трактовки
U+02BC как буквы. Backtick U+0060, левая кавычка U+2018 и прочая пунктуация не входят
в новую группу и сохраняют прежнее поведение своего языка.

Новая ветвь Separator/Apostrophe повторяет существующую семантику Hyphen:
- pending spaces перед символом отбрасываются; пробелы после него не вставляются;
- повторения не схлопываются; крайние символы сохраняются при наличии букв;
- пробелы около смешанной цепочки дефис/апостроф также убираются;
- строка только из разделителей не становится успешным именем.

Примеры: « А ’ Б »→а'б, А''Б→а''б, « ' А ' »→'а', «А - ’ Б»→а-'б;
латинские примеры симметричны. А'Б/А-Б/А Б/АБ и A'B/A-B/A B/AB остаются четырьмя
разными exact ключами. Fuzzy расстояние считается по новым ключам прежним алгоритмом,
поэтому различающиеся разделители могут давать fuzzy кандидата, но не exact fallback.

Парсеры продолжают хранить ranges исходной строки. Apostrophe не является игровой буквой.
RU по-прежнему пропускает ь/ъ/ы/й на конце, EN — x. Идемпотентность ключей, NFC/NFD,
развёртки латиницы и Locale.ROOT должны сохраняться. Для RU punctuation-only выдаёт
NoRussianLetters, для EN — NoGameLetters; поиск последней буквы не сканирует разделитель
как букву. Не расширять остальные допустимые письменности и символы.

### 2. Версии хранения и рабочей сессии различаются явно

Текущие профили получить новые пары rules/normalization identifiers:
`russian-apostrophe-v2` и `english-apostrophe-v2`. Изменение EN ключей несовместимо с прежней
семантикой, поэтому просто сохранить v1 и переинтерпретировать его нельзя.
Поддержать явные legacy RU v1 (апостроф запрещён) и legacy EN v1 (апостроф удаляется).
Их поведение проверяется отдельно, а не случайно зависит от default нового parser.

Registry должен различать default рабочий профиль языка и exact lookup профиля по полной
паре версий для хранения. Можно добавить отдельную таблицу поддерживаемых legacy-пар;
список доступных языков строится только по default профилям, без дубликатов RU/EN.
Unknown/mixed version pair отклоняется, без fallback к текущей версии. Synthetic profiles
сохраняют свой точный dispatch и не становятся настоящим EN по одному language.code.

Явный default GameLanguageProfiles.russian/english — current v2. Для чтения metadata всегда
выбирать storage profile по объявленной паре, включая старые unversioned RU catalogs:
их пара известна из legacy-контракта, а не из нового default.
CatalogLanguages.read сохраняет историческую проверку unversioned RU metadata.

### 3. Проверка persisted данных и одна runtime-проекция

В Android, console и benchmark отделить два этапа:
1. Проверить схему/metadata/hashes/counts и все persisted name ключи/буквы/ranges по storage
   profile из metadata. Существующие проверки целостности, rank, ID и canonical сохраняются.
2. Построить рабочие CatalogName/lookup ключи из неизменённых displayName current-профилем
   выбранного языка. Resolver и engine используют этот же профиль, а не storage v1.

Не переписывать normalizedKey в установленной SQLite, не подменять manifest metadata в памяти
новыми версиями, не отключать require и не считать «новый key не равен stored» повреждением,
когда stored сначала доказан корректным под своей объявленной legacy-версией.
Новые format2 fixtures с v2 metadata валидируются v2 и не требуют legacy-преобразования.

Не создавать одновременно два полных InMemoryPlayerCitiesLookup на реальном каталоге:
старые значения проверяются per-name без тяжёлого старого индекса; рабочий индекс строится один.
Централизовать выбор пары storage/current и сравнение там, где это устраняет дублирование,
но не добавлять общий механизм произвольного SQL rewriting.

Рабочая версия входит в session config/engine validation и cache identity наряду с hash
поставки и языком. Версия каталога и дисковое provenance остаются прежними. Android provider
не должен возвращать индекс с иной рабочей normalization/rules парой. close по-прежнему
отпускает payload и cache; исправление catalog-memory-free-issue сохраняется.
Console и benchmark получают current profile вместе с рабочими индексами/queries.

Ранее отброшенные RU имена и EN aliases восстановить из displayName оставшихся строк нельзя.
Рабочий индекс включает ровно сохранённые имена, сохраняет cityIds/canonical/aliases,
не создаёт implicit aliases без апострофа. Список кандидатов одного cityId обрабатывается
существующими правилами, а ключи разных cityId не объединяют города.

### 4. Offline-инструмент и документация без импорта активного каталога

CatalogDatabase.validate/repack/recalculate выбирают storage rules по исходной metadata.
Тестовая проверка legacy v1 должна по-прежнему ожидать johns; v2 — john's. Самих операций
repack/recalculate/full source build на production данных в этом change не выполнять.

Новые format2 builds с current RU/EN профилями должны писать соответствующие v2 версии.
Проверки ImportLanguageProfile/Database, определяющие настоящий EN сравнением с единственной
строкой ENGLISH_VERSION, расширить на известную production EN family v1/v2. Name import
policy и feature/population policies не меняются; synthetic EN не получает их автоматически.

Старый RU-only CLI path с unversioned metadata должен оставаться согласованным с v1:
использовать legacy RU профиль явно вместо изменившегося default. Не выпускать новые keys
под прежней metadata. Рекомендуемый versioned путь для будущего нового поведения — format2
через --languages. Достаточны маленькие fixtures; текущий asset не пересобирается.

Во время apply создать `codex-artifacts/apostrophe_normalization_rules.md` как текущий общий
контракт RU/EN с символами, примерами и совместимостью. Обновить en_import_rules.md:
апостроф сохраняется перед общей обработкой punctuation; разрешённый key включает ASCII '.
Документировать legacy storage versus current runtime в README затронутых consumers/tool.
Исторические stage2/stage22 и документы старой приёмки не переписывать как будто так было всегда.

### 5. Ограниченная проверка

Адресные core tests: три glyph варианта, повторы/края/смешанные separators, NoLetters,
отличие exact keys, идемпотентность, NFC/NFD ranges, текущие и legacy RU/EN, неизвестные версии.
Добавить fixture exact/fuzzy/engine с RU и EN апострофами и alias; проверить принятое имя
в истории, пропуск suffix букв и исходный диапазон подсветки. Существующие cases без апострофа
сохраняются. Не размножать тесты по всем комбинациям клавиатуры/поворотов/шрифтов.

Маленькие loader fixtures с корректными legacy EN apostrophe keys, ошибочным stored key,
v2 metadata и RU apostrophe names проверяют storage validation/current projection в JVM
и Android. Ни metadata, ни pins активного asset не обновляются. Тесты, сравнивавшие рабочий
profile version с disk metadata, разделить на правильные проверки обеих идентичностей.

Один адресный real-asset EN/RU smoke на одном доступном Android устройстве: существующее
EN имя с апострофом находится exact при трёх glyph вариантах; рабочий key сохраняет ',
настоящие stored keys остаются прежними; RU контроль, engine Start/close и освобождение
payload/cache. Проверить expected counts31717 EN/33401 RU. Только связанные Gradle tests,
release build/lint и benchmark loader без80 поисковых замеров; root/standalone builds
последовательны. Не выполнять full memory campaign или UI/IME/TalkBack matrix.

Сохранить SHA asset/manifest/source/config файлов до/после apply, исключить production
catalog-tool full build/repack/recalculate. Отчёт реализации включает hashes, команды,
результаты совместимости и ограничения, без обещания появления отсутствующих городов.

## Risks / Trade-offs

- Старая EN база и новый parser дают разные ключи → version-aware persisted validation и
  единственный current lookup, не удаление проверок и не скрытое изменение файла.
- «Все апострофы» не означает все похожие кавычки → ровно три согласованных code points;
  остальные punctuation policies не расширяются.
- Более строгий exact отличается от прежнего EN → Johns и John's теперь разные ключи;
  прежний fuzzy механизм может предложить исправление, implicit alias не добавляется.
- Апострофы на краях/повторы выглядят странно → сохраняются по явно выбранному поведению
  дефиса; это нормализация, а не новая проверка лингвистической корректности топонимов.
- Дополнительный индекс увеличит peak heap → не строить legacy lookup, проверять строки
  до единственной runtime-подготовки и сохранять доказанное освобождение payload.
- Код правил не добавляет исключённые города → отдельно оговорённое ограничение до будущего импорта.

## Migration Plan

Миграции данных нет. Поставляется код с v2 working profiles и поддержкой известной legacy
metadata; текущая SQLite/manifest неизменны побайтно. Пользовательские settings/TOP10 не
затрагиваются, сохранённых игровых сессий нет. При откате к прежнему коду тот же каталог
остаётся читаемым. Будущий полный импорт новых имён и переиздание каталога — отдельный change.
