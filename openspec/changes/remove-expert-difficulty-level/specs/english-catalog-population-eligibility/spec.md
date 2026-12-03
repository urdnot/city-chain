## MODIFIED Requirements

### Requirement: English admission includes the population boundary

Английская поставка MUST допускать пригодный город, если population>=15000 OR featureCode=PPLC OR английская difficulty=1. Решение MUST относиться к canonical и всем aliases cityId. Ровно15000 MUST проходить фильтр; прежний population fallback сохраняется. Статус PPLA сам по себе MUST NOT обходить порог.

#### Scenario: Boundary and administrative status
- **WHEN** пригодные не-PPLC города со сложностью2–3 имеют population14999,15000,15001
- **THEN** первый полностью отсутствует в EN, два остальных допущены
- **AND** это правило действует и для PPLA сложности2–3

#### Scenario: Capitals and easy cities are independent exceptions
- **WHEN** ниже порога есть столица PPLC со сложностью2, не-столица со сложностью1 и столица со сложностью1
- **THEN** все три города допущены вместе со всеми пригодными aliases
- **AND** пересечение исключений не дублирует город, а сложность берётся из EN-модели, не из RU

#### Scenario: Exceptions do not bypass valid names
- **WHEN** столица либо лёгкий город не имеет ни одного пригодного EN-имени
- **THEN** прежние проверки имён исключают его с причиной; новые имена ради исключения не создаются

#### Scenario: Missing source population
- **WHEN** существующее правило импорта заменяет отсутствующее или недопустимое население значением 5000
- **THEN** допуск EN определяется тем же правилом: PPLC или difficulty1 сохраняется при пригодном имени, иначе город исключён
- **AND** RU обрабатывает его по прежним правилам

### Requirement: Removed cities cannot survive as English aliases


Исключённый cityId MUST отсутствовать в EN canonical, aliases, exact/fuzzy кандидатах, показателях и AI-выборке. Наличие другого допущенного одноимённого cityId MUST оставаться штатной неоднозначностью. Русские имена этого cityId MUST сохраняться, если они были в принятой RU-выборке.

#### Scenario: A shared city falls below the English boundary
- **WHEN** не-PPLC город с EN difficulty2–3 и RU/EN именами имеет population=10000
- **THEN** все его EN-имена и показатели исключены, а русские имена, aliases и показатели сохранены
- **AND** поиск и AI на EN не возвращают этот cityId даже через алиас
