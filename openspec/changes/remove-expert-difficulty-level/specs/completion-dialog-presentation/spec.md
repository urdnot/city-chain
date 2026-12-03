## MODIFIED Requirements

### Requirement: Actions preserve dialog specific meaning
Оформление MUST сохранять цели и события этапа 13: Exit имеет «Отмена», LevelWin — «Продолжить», FullWin не имеет действия возобновления. Касание вне окна и Back без IME SHALL выполнять действие соответствующего сценария, а не общую отмену.

#### Scenario: Exit targets and cancellation
- **WHEN** Exit открыт стрелкой/Back либо крестиком и пользователь подтверждает или отменяет его
- **THEN** подтверждение использует прежнюю цель Menu либо CloseApp, а отмена/outside/Back без IME возвращают ту же игру без записи

#### Scenario: Continue level victory
- **WHEN** в LevelWin выбраны «Продолжить», outside или Back без IME
- **THEN** та же партия продолжается на Hard без записи и без изменения сохранённой сложности новой игры

#### Scenario: Full victory dismissal
- **WHEN** в FullWin нажаты primary, outside или Back без IME
- **THEN** используется текущее имя для предусмотренной попытки записи/пропуска и выхода в Menu; терминальная партия не возобновляется

### Requirement: Existing completion behavior and accessibility remain intact
Изменения SHALL сохранять фильтр имени, цели выхода, Hard-продолжение, сценарный outside/Back, retry-primary и отдельную «Выйти». Действия MUST иметь targets ≥48dp и доступные имена. Ожидание и модальные размеры MUST NOT менять сохранённую IME-базу игры.

#### Scenario: Existing decision and return paths
- **WHEN** пользователь после нового handoff редактирует имя, отменяет/продолжает либо повторяет/покидает ошибку
- **THEN** выполняется прежнее сценарное действие без дублирования записи, фон не принимает игровые действия во время completion, а возврат сохраняет сессию/историю/score/draft и действующую портретную/ландшафтную IME-политику
