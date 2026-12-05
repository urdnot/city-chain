## REMOVED Requirements

### Requirement: First voluntary surrender precedes candidate selection
**Reason** Проверка двух порогов заменена одной.

**Migration** Применять Score check before candidate selection в той же фазе.

## ADDED Requirements

### Requirement: Score check before candidate selection
До первой победы движок SHALL проверять текущий счёт перед выбором ответного города. После продолжения на Hard он MUST сохранять победу и исходную цель, не предлагать повторную сдачу и вести полный счёт.

#### Scenario: Threshold reached
- **WHEN** на Easy перед ответом получено не менее 6 600 очков
- **THEN** зафиксирована победа уровня с выбором завершения или продолжения, без поиска кандидатов и вызова генератора выбора города

#### Scenario: Below target
- **WHEN** счёт меньше цели
- **THEN** применяется обычный поиск с прежними правилами исчерпания городов

#### Scenario: Balance crosses the target again
- **WHEN** после продолжения штраф опустил счёт ниже цели, затем игрок снова достиг цели
- **THEN** победа сохраняется, ИИ отвечает на Hard без повторного предложения, в итог и рекорды передаётся фактический счёт
