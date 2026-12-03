## MODIFIED Requirements

### Requirement: Gameplay metadata identity and validity
Система SHALL предоставлять сохранённые difficulty и familiarityRank по cityId/языку в контексте версии каталога. ID MUST быть непустым, difficulty — целым 1–3, rank — конечным в [0,1]. Метаданные MUST не вычисляться из свойств города во время выбора или расчёта очков.

#### Scenario: Shared metadata for aliases
- **WHEN** для canonical-имени и алиаса запрашиваются показатели одного cityId/языка
- **THEN** возвращается одна и та же сохранённая пара difficulty/rank

#### Scenario: Missing metadata
- **WHEN** для cityId текущего снимка метаданные отсутствуют
- **THEN** доступ явно сообщает отсутствие данных, не подставляя нулевой rank или лёгкую сложность

#### Scenario: Invalid prepared metadata
- **WHEN** подготовка эталонного каталога получает пустой ID, difficulty вне 1–3, NaN или rank вне [0,1]
- **THEN** подготовка отклоняется явной ошибкой данных

## REMOVED Requirements

### Requirement: Explicit mode limits
**Reason**: Сценарии прежнего контракта ссылались на четвёртый режим. Проверки перенесены в требование для трёх режимов.
**Migration**: Three cumulative AI difficulty limits.

## ADDED Requirements

### Requirement: Three cumulative AI difficulty limits
Система SHALL отображать Easy/Medium/Hard в максимальный difficulty города 1/2/3 соответственно. Набор AI MUST включать уровни <= порогу. Режим AI MUST не ограничивать человеческий поиск.

#### Scenario: Three nested candidate sets
- **WHEN** каталог содержит по городу каждой сложности и запрашиваются наборы всех режимов
- **THEN** Easy получает уровень 1, Medium — 1–2, Hard — 1–3

#### Scenario: Human access remains unrestricted
- **WHEN** человек на Easy ищет допустимый город уровня 3
- **THEN** профиль AI не исключает этот город из существующего человеческого поиска
