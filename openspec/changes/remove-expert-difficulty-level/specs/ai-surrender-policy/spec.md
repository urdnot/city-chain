## MODIFIED Requirements

### Requirement: Both surrender thresholds are mandatory
При разрешённой проверке система SHALL рекомендовать добровольную сдачу на Easy, Medium и Hard только при одновременном достижении порогов очков и правильных ходов. Приложение MUST брать обе положительные величины из game_rules.xml. Штатные пары для Easy, Medium и Hard равны 6600/17, 9900/25 и 16500/41 соответственно.

#### Scenario: Developer changes one difficulty
- **WHEN** разработчик меняет только пару Easy в game_rules.xml на 7000/18 и пересобирает приложение
- **THEN** при разрешённой проверке Easy принимает 7000/18, но отклоняет 6999/18 и 7000/17
- **AND** остальные режимы сохраняют свои правила, включая пропуск повторной сдачи в продолженной партии

#### Scenario: Exact thresholds
- **WHEN** добровольная проверка разрешена и переданы Easy/6600/17, Medium/9900/25 или Hard/16500/41
- **THEN** решение равно добровольной сдаче

#### Scenario: Score alone is insufficient
- **WHEN** очки равны или превышают порог, но число правильных ходов на один меньше порога соответствующего режима
- **THEN** решение равно продолжению игры

#### Scenario: Moves alone are insufficient
- **WHEN** число ходов равно или превышает порог, но очки на один меньше порога режима
- **THEN** решение равно продолжению игры

#### Scenario: Values above both thresholds
- **WHEN** очки и правильные ходы превышают оба порога
- **THEN** решение остаётся добровольной сдачей

### Requirement: Valid progress values
Политика SHALL принимать неотрицательный Long-счёт и неотрицательное число правильных ходов. Некорректные отрицательные входы MUST отклоняться явной ошибкой аргумента, включая Hard и отключённую проверку.

#### Scenario: Negative progress
- **WHEN** передан отрицательный счёт или отрицательное число правильных ходов
- **THEN** вызов завершается ошибкой аргумента, не решением о сдаче

#### Scenario: Initial progress
- **WHEN** переданы нулевые счёт и число правильных ходов
- **THEN** добровольная сдача не рекомендуется

## REMOVED Requirements

### Requirement: Expert disables voluntary surrender
**Reason**: Изменилось число режимов и поведение верхнего уровня.
**Migration**: Использовать Continued play disables voluntary surrender.

## ADDED Requirements

### Requirement: Continued play disables voluntary surrender
После продолжения выигранной партии движок SHALL играть на Hard без повторной добровольной сдачи независимо от очков и ходов.

#### Scenario: Same difficulty before and after victory
- **WHEN** на обычном Hard достигнуты 16500 очков и 41 правильный ход
- **THEN** ИИ предлагает продолжение
- **AND** после выбора продолжения ИИ сразу ищет ответ на Hard и больше не сдаётся по порогам, даже если исходный режим тоже Hard
