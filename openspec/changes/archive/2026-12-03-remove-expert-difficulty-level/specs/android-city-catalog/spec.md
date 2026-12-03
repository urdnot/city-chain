## REMOVED Requirements

### Requirement: Streaming AI candidate access
**Reason**: Сценарии прежнего контракта ссылались на четвёртый режим. Проверки перенесены в требование для трёх режимов.
**Migration**: Streaming AI candidate access for three profiles.

## ADDED Requirements

### Requirement: Streaming AI candidate access for three profiles
AI-источник SHALL выдавать только canonical-города языка с difficulty <= порогу и нужной первой буквой; при первом ходе буква не ограничивается. Обход MUST быть последовательным без списка всех результатов, сортировки или повторного запроса на used ID. Использованные ID исключает существующий planner.

#### Scenario: Three profiles and initial move
- **WHEN** запрошены пороги 1/2/3 с заданной буквой либо без неё
- **THEN** наборы совпадают с эталонными, содержат каждый подходящий ID один раз и не содержат алиасы как отдельные варианты

#### Scenario: Used cities do not trigger retries
- **WHEN** среди строк есть использованные ID или использованы все подходящие города
- **THEN** один обход обслуживает выбор; допустимый город либо null определяет planner без повторного SQL-запроса
