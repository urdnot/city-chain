# ukrainian-city-catalog Specification

## Purpose

Обеспечивает воспроизводимый украинский игровой каталог на основе текущей русской выборки без изменения русских и английских игровых данных.

## Requirements

### Requirement: Russian baseline and identity
UK-импорт MUST ограничиваться уникальными cityId зафиксированного RU-каталога, связывать источники по geonameid и не вводить новый порог населения. Baseline и исходники MUST фиксироваться версиями и SHA-256.

#### Scenario: Outside baseline
- **WHEN** в GeoNames найден пригодный UK-вариант города, отсутствующего в RU-baseline
- **THEN** город не добавляется в UK; совпадение имени с другим городом не объединяет их идентичность.

### Requirement: GeoNames admission
Импорт MUST принимать только пригодные `uk`-варианты: historic исключается всегда, colloquial разрешается только PPLC/PPLA; только PPLC/PPLA игнорируют даты. Для остальных кодов любая непустая дата исключает вариант. Флаги MUST иметь допустимый формат; нормализация и последняя буква обязательны.

#### Scenario: Different administrative levels
- **WHEN** PPLA и PPLA2 имеют разговорное датированное имя без historical-флага
- **THEN** пригодный вариант PPLA допускается, вариант PPLA2 отклоняется; исключение не расширяется на PPLA2–5 или PPLCD.

### Requirement: Translation fallback admission
Если нет ни одного пригодного GeoNames UK-варианта, импорт MUST использовать сохранённый TSV переводов RU→UK. review_status MUST быть информационным: draft, approved, пустое и произвольное значение допускаются одинаково. Импорт MUST NOT переписывать статусы или вызывать переводчик.

#### Scenario: Rejected direct names
- **WHEN** все найденные GeoNames uk-строки отклонены, а TSV содержит допустимый перевод со статусом draft
- **THEN** используется перевод, прошедший структурную, ссылочную и языковую проверку.

#### Scenario: Direct source wins
- **WHEN** существует хотя бы один пригодный GeoNames UK-вариант
- **THEN** для этого города используются только пригодные GeoNames UK-варианты, без добавления переводов из TSV.

### Requirement: TSV integrity and variant errors

TSV MUST содержать geonameid, ru_name_id, ru_display_name, uk_display_name, review_status. Ошибка структуры MUST прерывать публикацию. Строки исключённых ID MUST пропускаться с отчётом до проверки RU-ссылок. Для остальных ID неверная ссылка MUST прерывать публикацию. Недопустимое UK-имя MUST пропускаться с причиной. При отсутствии пригодных имён MUST исключаться только UK-представление с отчётом.

#### Scenario: Invalid translation
- **WHEN** TSV содержит backtick в uk_display_name, но корректные ID и RU-текст
- **THEN** этот вариант пропускается с причиной, другие пригодные варианты того же города сохраняются.

#### Scenario: Stale source reference
- **WHEN** для города вне списка исключений ru_name_id не принадлежит geonameid или ru_display_name отличается от baseline
- **THEN** сборка завершается ошибкой до подключения каталога.

#### Scenario: Translation references an excluded city
- **WHEN** корректные строки переводов ссылаются на явно исключённый город, отсутствующий в русской базе
- **THEN** все такие строки отмечаются в отчёте и не создают город или имя
- **AND** исходный TSV сохраняется без изменений

### Requirement: Deterministic canonical names and IDs
Импорт MUST детерминированно выбирать одно основное имя и объединять одинаковые UK-ключи только внутри города. GeoNames-порядок: preferred DESC, short ASC, alternateNameId ASC. TSV-порядок: перевод RU canonical, ru_name_id ASC, UK-key ASC, UK-display ASC. UK nameId MUST быть стабильными и не пересекаться с RU/EN.

#### Scenario: Alias collision
- **WHEN** два RU-алиаса переведены в один UK-key у одного города
- **THEN** сохраняется один детерминированный UK-вариант с provenance обоих источников; такой же ключ другого города остаётся отдельным.

### Requirement: Ukrainian familiarity and difficulty
UK MUST рассчитывать familiarityRank формулой fr-v4-pplc-bonus с текущими весами и бонусом PPLC=0.5, единственным центром Киев и порогами difficulty 0.675 / 0.4585. Готовые RU/EN-ранги MUST NOT копироваться в UK.

#### Scenario: Difficulty boundaries
- **WHEN** UK-ранг равен 0.675, 0.4585, 0.288127 или меньше 0.288127
- **THEN** сложности равны 1, 2, 3 и 3 соответственно; параметры и список центров сохраняются для повторного расчёта.

### Requirement: Ukrainian country names
UK-названия стран MUST выбираться по country-names-v1 на дату 2026-11-12: исключить historic, некорректные/истёкшие/будущие периоды; preferred DESC, short DESC, colloquial ASC, alternateNameId ASC. Отсутствие перевода MUST отражаться в отчёте, не исключая города.

#### Scenario: Missing country translation
- **WHEN** для страны UK-города нет пригодного uk-названия
- **THEN** country_names не получает вымышленную UK-запись; игра использует доступное EN-название той же страны, а при его отсутствии — код страны, не исключая город.

### Requirement: Preserve and qualify the combined catalog
Подключаемый каталог MUST сохранять RU/EN записи, ID, ранги, имена стран и языковые политики; UK-описатель, хеши и manifest MUST соответствовать фактическому содержимому. Неуспешная проверка MUST предотвращать публикацию и включение UK.

#### Scenario: Reproducible addition
- **WHEN** повторно собирается UK с теми же входами и конфигурацией
- **THEN** UK-данные и решения отчётов совпадают, RU/EN строки и scoped metadata совпадают с baseline; общий manifest и версия отражают новый пакет.
