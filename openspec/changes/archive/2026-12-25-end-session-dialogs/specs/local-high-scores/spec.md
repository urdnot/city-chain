# Spec Delta

## ADDED Requirements

### Requirement: Retired named leaderboard storage

Приложение SHALL удалить локальные общую и личную таблицы рекордов, включая стартовые и пользовательские записи и их служебные подтверждения. Новая версия MUST прекращать создание, чтение и запись именных таблиц и их данных. Игровые очки и самостоятельная статистика сохраняются.

#### Scenario: Upgrade from a previous installation
- **WHEN** новая версия впервые запускается с существующей базой именных результатов
- **THEN** удаляется только эта база с её вспомогательными файлами, статистика, личные лучшие значения, настройки и сохранённая партия сохраняются
- **AND** повторный запуск и прерывание удаления безопасны, база не создаётся заново

#### Scenario: Clean installation and completed game
- **WHEN** приложение устанавливается с нуля, игрок заканчивает партию, очищает достижения и снова запускает приложение
- **THEN** именная база и начальные записи не появляются, статистика и её очистка работают

## REMOVED Requirements

### Requirement: Fixed starter records

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: One combined leaderboard

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Qualification uses the combined board

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Valid names and scores

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Atomic save and pruning

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Duplicate names are separate records

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Failures never look like empty success

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Durable independent record storage

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Read and observe committed snapshots

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Independent personal top ten

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Preserve general scores on upgrade

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.
