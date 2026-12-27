# Spec Delta

## ADDED Requirements

### Requirement: Anonymous session ending

В приложении SHALL отсутствовать ввод имени игрока для рекордов, его подсказки, ошибки проверки, подтверждение и показ имён на таблицах. Игровые названия городов, ввод и Unicode-правила города MUST сохранять прежнее поведение.

#### Scenario: All completion types
- **WHEN** открыт любой из трёх диалогов на RU, EN или UK
- **THEN** поля ника, клавиатуры для ника и сообщения о сохранении именной записи нет; подтверждение не зависит от имени или очков

## REMOVED Requirements

### Requirement: Primary action follows the raw draft

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Unicode name validation at confirmation

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Inline errors and retry

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Width-bounded names

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Platform Unicode support with readable legacy scores

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.
