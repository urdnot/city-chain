## MODIFIED Requirements

### Requirement: Current published catalog contract
Android-приложение и консоль MUST принимать опубликованный каталог только со schema_version=3, format_version=3 и уникальным набором языков ru/en/uk. Для каждого языка MUST присутствовать полный совместимый описатель, counts и текущие rules/normalization версии; модель — fr-v4-pplc-bonus.

#### Scenario: Current three-language catalog
- **WHEN** подключается согласованный RU/EN/UK пакет с актуальными описателями и успешной проверкой данных
- **THEN** каталог доступен для новой игры на каждом из трёх языков; порядок языков в интерфейсе остаётся прежним.

#### Scenario: Partial package is not a published release
- **WHEN** приложение или консоль получает одноязычный, двухъязычный либо содержащий дополнительный неподдерживаемый язык пакет
- **THEN** вход отклоняется как несовместимый, даже если запрошенный язык присутствует; остальные данные не подменяются fallback-каталогом.

### Requirement: Reject obsolete versions explicitly
Production-потребители MUST отклонять schema 1 и 2, отсутствующий/старый format_version, исторические пары правил и неизвестные версии. Они MUST NOT подставлять актуальную schema или выбирать новый нормализатор для имён старой версии ради допуска файла.

#### Scenario: Legacy envelope
- **WHEN** каталог schema 1, прежняя пара schema 2/format 2 либо старый RU-envelope без format_version поступает в production loader
- **THEN** загрузка завершается контролируемой ошибкой несовместимости до создания игровой сессии.

#### Scenario: Obsolete name rules
- **WHEN** RU/EN/UK описатель содержит устаревшую или неизвестную rules/normalization пару
- **THEN** пакет отклоняется, а имена не перенормализуются для обхода ошибки.
