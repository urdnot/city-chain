## REMOVED Requirements

### Requirement: Both surrender thresholds are mandatory
**Reason** Минимальная длина цепочки больше не участвует в решении.

**Migration** Использовать Score threshold determines voluntary surrender. Сохранить статистику ходов отдельно.

### Requirement: Turn integration contract without lifecycle changes
**Reason** Минимальная длина цепочки больше не участвует в решении.

**Migration** Использовать Score threshold determines voluntary surrender. Сохранить статистику ходов отдельно.

## ADDED Requirements

### Requirement: Score threshold determines voluntary surrender
При разрешённой проверке политика SHALL рекомендовать сдачу тогда и только тогда, когда текущий счёт достиг положительного порога исходной сложности из game_rules.xml. Шкала MUST использовать тот же порог. Минимум ходов, его настройки и аргумент политики удаляются. Решение само по себе не меняет сессию, историю, победителя или рекорды.

#### Scenario: Boundary for every difficulty
- **WHEN** цель равна 6 600 на Easy, 9 900 на Medium или 16 500 на Hard
- **THEN** при T−1 добровольной сдачи нет даже при длинной цепочке, при T и T+1 она есть даже при одном принятом ходе

#### Scenario: One configured target
- **WHEN** разработчик меняет только Easy на 7 000
- **THEN** знаменатель и граница сдачи Easy равны 7 000, остальные цели и начальные рекорды неизменны. Неположительная цель отклоняется при загрузке

## MODIFIED Requirements

### Requirement: Explicit disablement after continuation
Политика SHALL принимать явное разрешение добровольной проверки. При отключённой проверке система MUST не рекомендовать сдачу даже при превышении порога очков. Признак передаётся вызывающей стороной; политика не создаёт состояние продолжения.

#### Scenario: Continue after victory
- **WHEN** после продолжения переданы Easy, score=7000 и отключённая добровольная проверка
- **THEN** решение равно продолжению игры

### Requirement: Deterministic decision without time or random inputs
Решение SHALL зависеть только от режима, суммарных очков и разрешения проверки. Ориентиры длительности 10/15/25 минут MUST не становиться условием по таймеру. Политика не запрашивает время, случайность или каталог.

#### Scenario: Same input across calls
- **WHEN** один и тот же корректный набор входных данных передан повторно после паузы
- **THEN** возвращается то же решение без обращения к часам, случайности или источнику кандидатов

### Requirement: Valid progress values
Политика SHALL принимать неотрицательный Long-счёт. Некорректные отрицательные входы MUST отклоняться явной ошибкой аргумента, включая Hard и отключённую проверку.

#### Scenario: Negative progress
- **WHEN** передан отрицательный счёт
- **THEN** вызов завершается ошибкой аргумента, не решением о сдаче

#### Scenario: Initial progress
- **WHEN** передан нулевой счёт
- **THEN** добровольная сдача не рекомендуется

### Requirement: Continued play disables voluntary surrender
После продолжения выигранной партии движок SHALL играть на Hard без повторной добровольной сдачи независимо от очков и ходов.

#### Scenario: Same difficulty before and after victory
- **WHEN** на обычном Hard достигнуты 16500 очков
- **THEN** ИИ предлагает продолжение
- **AND** после выбора продолжения ИИ сразу ищет ответ на Hard и больше не сдаётся по очкам, даже если исходный режим тоже Hard
