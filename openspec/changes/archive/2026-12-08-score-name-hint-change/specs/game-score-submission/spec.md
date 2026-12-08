# Spec Delta

## MODIFIED Requirements

### Requirement: Every completion dialog has optional initially empty name

Exit, LevelWin и FullWin SHALL показывать текущий счёт Long, очищаемое поле и основное действие независимо от попадания в TOP 10. Каждый новый сценарий MUST начинаться с пустого значения и тусклой локализованной подсказки из completion-dialog-presentation. Подсказка SHALL оставаться только отображаемым текстом. Подпись и действие кнопки SHALL следовать score-player-names.

#### Scenario: New dialog of each kind
- **WHEN** открывается новый Exit, LevelWin или FullWin
- **THEN** поле пустое, видна подсказка на языке интерфейса, ошибки пустоты нет, а готовая кнопка позволяет выйти без записи рекорда и без отдельного диалога

#### Scenario: Recreation preserves edited name
- **WHEN** Activity пересоздаётся в том же открытом сценарии
- **THEN** набранное имя сохраняется, подсказка его не заменяет, следующий новый сценарий начинается с пустым полем
