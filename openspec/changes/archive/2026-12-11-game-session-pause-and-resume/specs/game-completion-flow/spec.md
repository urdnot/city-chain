## MODIFIED Requirements

### Requirement: In memory lifecycle and existing gameplay are preserved

Recreation/фон SHALL сохранять сценарий и попытку без повторов, новый процесс MUST открывать меню с возможностью продолжить сохранённую партию. Старые результаты MUST NOT менять новую партию. Поиск, очки, история и работа IME SHALL сохранять прежнее поведение за исключением утверждённых переходов сложности/завершения.

#### Scenario: Recreation and fresh launch
- **WHEN** Activity пересоздаётся во время Continue/save/finalize либо запускается новый процесс
- **THEN** recreation сохраняет owner/имя/цель/попытку без новых действий, новый процесс открывает Menu с durable settings/scores без автоматического возобновления и автозаписи рекорда

#### Scenario: Regression after ordinary cancellation
- **WHEN** игрок отменил обычный Exit и продолжил ввод
- **THEN** работают scoped fuzzy, rank-подсказка с отдельным подтверждением, вся история с окном на два города; hint/Submit сохраняют открытую IME
