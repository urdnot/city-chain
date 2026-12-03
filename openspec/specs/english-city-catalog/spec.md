# english-city-catalog Specification

## Purpose

Задаёт происхождение английских имён, проверяемое покрытие источников, отдельную модель известности и совместную офлайн-поставку без изменения принятой русской выборки.

## Requirements

### Requirement: English views include the main ASCII name and eligible Latin aliases

Для каждого source city система MUST пытаться включить asciiname как основной display и пригодные латинские альтернативы разных языков. Они MUST проходить единые en-правила и сохранять cityId/происхождение. Иные письменности и служебные записи MUST исключаться; отдельная транслитерация MUST NOT добавляться скрыто.

#### Scenario: A city lacks an English record
- **WHEN** cityId не имеет явного en, но имеет пригодный asciiname
- **THEN** он присутствует в English view с основной записью и учитывается как main fallback, а не как исключённый город
- **AND** существующая RU-запись сохраняется

#### Scenario: Other source languages and unsupported records
- **WHEN** допустимая латинская альтернатива помечена fr или не имеет языка, а соседние строки содержат кириллицу или link/URL
- **THEN** латинская форма может участвовать в en-игре с сохранённым source language, а неподдержанные/служебные строки исключены с причиной
- **AND** ru/uk/es интерфейсы и правила от этого не активируются

### Requirement: Names containing digits are excluded as whole records

Основное asciiname и любое альтернативное имя с цифрами MUST исключаться целиком с причиной. Цифры MUST NOT удаляться для создания ключа. Город MUST сохраняться при наличии другого пригодного имени; если таких имён нет, он MUST исключаться из EN с отдельной причиной.

#### Scenario: A numeric main name has a usable alias
- **WHEN** asciiname равно Al Qusais 1, но существует допустимая альтернатива без цифр
- **THEN** основное имя исключено, а город сохранён с canonical, выбранным среди допустимых имён по общему правилу
- **AND** ключ al qusais не создаётся путём удаления цифры

#### Scenario: Numeric aliases and a city without usable names
- **WHEN** альтернативное имя содержит цифры либо все имена города содержат цифры
- **THEN** соответствующие имена исключены и отражены в отчёте
- **AND** при отсутствии других пригодных имён город не входит в EN, но его RU-записи не меняются

### Requirement: English admission checks historical status and active periods


Для EN historic MUST исключаться; разговорные MUST допускаться только для PPLC/PPLA. Истёкшие, будущие и некорректные периоды MUST исключаться для всех feature codes на зафиксированную дату. RU-политика MUST сохраняться без изменений.

#### Scenario: Periods apply to capitals too
- **WHEN** альтернативы PPLC и обычного города имеют прошлые, будущие, активные или некорректные периоды относительно2026-11-12
- **THEN** в en активные допустимы, истёкшие/будущие/некорректные исключены; пустые границы не создают ограничения
- **AND** RU сохраняет прежние исключения PPLC/PPLA; historic исключён независимо от периода

### Requirement: Canonical choice follows preferred English source order

Для каждой допущенной пары cityId/en MUST быть ровно один canonical: первый пригодный preferred-en по порядку исходного файла, иначе пригодный основной asciiname. isShort/ID MUST NOT заменять source order. Совпадение canonical key с основной записью MUST назначать флаг ей без создания дубля.

#### Scenario: File order wins and duplicates merge
- **WHEN** несколько preferred-en имеют обратный числовой ID порядок, а первый совпадает по ключу с основным asciiname
- **THEN** canonical key выбирается по исходной строке, сохраняется основная запись; merge provenance связывает обе исходные формы
- **AND** остальные уникальные ключи — aliases; одинаковый ключ другого cityId не объединяет города

#### Scenario: No usable main or preferred English name
- **WHEN** основное имя непригодно и preferred-en нет
- **THEN** первая пригодная альтернатива по source order становится диагностируемым fallback canonical
- **AND** если пригодных имён вообще нет, город исключается из EN с причиной; непригодный canonical не создаётся ради счётчика

### Requirement: Source identity remains traceable across game languages

Основные записи и копируемые альтернативы MUST иметь стабильные непересекающиеся nameId, не меняя RU IDs или schema2. Каждый EN ID MUST связываться с source kind, исходным ID/языком/строкой и retained record при дедупликации. Коллизия MUST прекращать публикацию без произвольной перенумерации.

#### Scenario: The same source alternative belongs to two game views
- **WHEN** одна source-альтернатива участвует в RU и EN либо создаётся основное asciiname без alternateNameId
- **THEN** глобальный PK не нарушен, повторный импорт выдаёт те же IDs, а provenance позволяет восстановить source record

### Requirement: Missing English records are reported separately from exclusions

Отчёт MUST раздельно считать raw en presence, допуск asciiname, preferred-en/main/other canonical и полное отсутствие пригодных имён. MUST сохраняться missing-en TSV, source hashes, причины и PPLC/PPLA coverage. Отсутствие сырого en MUST NOT считаться исключением из EN-игры.

#### Scenario: Source snapshot coverage
- **WHEN** проверяется снимок с70015 городами и22378 cityIds с сырой en-записью
- **THEN** отчёт фиксирует47637 cityIds без единого en независимо от наличия пригодного asciiname
- **AND**47777/140 из прежнего flags/period аудита помечены историческими, а новая admission/нормализация и итоговые canonical/aliases считаются заново без двойного учёта

### Requirement: English country translations remain language scoped

Названия стран en MUST выбираться через countryInfo и явно en alternateNames по действующей политике стран. Правило всех латинских альтернатив относится только к городам. Target countries MUST соответствовать допущенным городам языка; при отсутствии en-перевода MUST сохраняться countryCode/«—» fallback.

#### Scenario: An English-only country code enters the union
- **WHEN** английские данные добавляют город страны, которой нет в RU city view
- **THEN** English country coverage учитывает эту страну, но принятая таблица RU country names не расширяется и не переименовывается

### Requirement: English familiarity uses an independent editable configuration

EN MUST иметь отдельные model/centers snapshots и hashes, fr-v4-pplc-bonus, bonus0.5 и начальные границы0.675/0.4585/0.288127. Начальные центры MUST быть London, New York, Los Angeles, Toronto, Sydney. Изменение/пересчёт en MUST NOT менять RU-модель, показатели или имена.

#### Scenario: Initial ranking and later recalculation
- **WHEN** готовится EN-поставка или явно пересчитывается en после правки его конфига
- **THEN** rank/difficulty определяются английскими центрами и параметрами, четыре уровня остаются1–4
- **AND** русские строки и параметры сохраняются; совпадение EN counts с русскими целевыми counts не требуется

### Requirement: The shipped union preserves the Russian semantic dataset

Новая поставка MUST содержать только подготовленные ru,en в schema2/format2, с согласованными descriptors/counts/hash/version. Полные RU имена, страны, показатели и cities для RU cityIds MUST совпадать с принятой версией. При ненулевом RU diff поставка MUST NOT активироваться автоматически.

#### Scenario: Validate and activate the candidate
- **WHEN** построен отдельный RU+EN candidate
- **THEN** встроенная проверка проходит, RU сохраняет33401 cities/34428 names/1027 aliases/244 countries и375/2674/9956/20396 по сложностям
- **AND** глобальный union может быть больше; asset, manifest и декларации готовности подключаются совместно

### Requirement: All consumers use the selected English dataset

Android, консоль и benchmark MUST понимать English descriptor и запрашивать только выбранные имена/показатели. Exact/fuzzy/AI и подписи стран MUST соответствовать одному en-view без RU fallback игрового имени. Подготовка невыбранных языков MUST NOT становиться обязательной.

#### Scenario: Read the mixed catalog
- **WHEN** потребители открывают один RU+EN каталог с language=en
- **THEN** город с пригодным asciiname доступен даже без сырого en; город без пригодных EN-форм отсутствует в English view, а язык/версии/показатели согласованы
- **AND** прежний ru-запрос сохраняет русские результаты и существующий lifetime contract
