# Spec Delta

## ADDED Requirements

### Requirement: Durable anonymous completion

Подтверждённое завершение SHALL сохранять признак окончательного выхода без имени до необратимых действий. Подтверждение MUST использовать один актуальный снимок партии и штатную однократную запись статистики. Повторный запуск приложения SHALL доводить уже подтверждённое завершение до конца без создания именных записей.

#### Scenario: Confirmed and interrupted exit
- **WHEN** пользователь подтверждает выход, процесс прерывается до или после сохранения статистики
- **THEN** восстановление завершает ожидающую операцию, не добавляет дубликатов статистики и не предлагает продолжить законченную партию

#### Scenario: Upgrade with old party payload
- **WHEN** после обновления читается ранее сохранённая активная партия либо партия с подтверждённым завершением и старым необязательным именем
- **THEN** активная партия доступна для продолжения, подтверждённая корректно завершается по новому правилу, старый ник отбрасывается и не переносится в статистику

#### Scenario: Cancel or continue
- **WHEN** игрок отменяет Exit либо продолжает LevelWin
- **THEN** признак подтверждённого завершения отсутствует, партия остаётся доступной и статистика не записывается

## REMOVED Requirements

### Requirement: Every completion dialog has optional initially empty name

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Empty name exits without storage

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Nonempty name retains Latin length validation

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Nonempty confirmation saves only qualified scores

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Dismiss actions have dialog specific record semantics

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Confirmed payload and record receipt prevent duplicates

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Save failure keeps current dialog and result

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.

### Requirement: Durable records do not persist sessions

**Reason**: Именные таблицы рекордов и ввод ника выводятся из приложения.

**Migration**: Использовать текущий сценарий завершения и статистику согласно end-session-dialogs.
