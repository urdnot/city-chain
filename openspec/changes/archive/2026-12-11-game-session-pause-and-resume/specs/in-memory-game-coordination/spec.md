## MODIFIED Requirements

### Requirement: ViewModel retains RAM only

ViewModel SHALL удерживать координатор и партию при пересоздании Activity в том же процессе. Новый владелец MUST открывать Menu и предлагать продолжение для пригодного снимка DataStore.

#### Scenario: Configuration recreation
- **WHEN** Activity пересоздана с сохранением её ViewModelStore
- **THEN** используется тот же координатор/снимок, без второго Start и повторного открытия партии

#### Scenario: Fresh owner
- **WHEN** создан новый ViewModelStore без прежнего RAM-владельца
- **THEN** возвращаются настройки/рекорды из их источников, а сохранённая партия загружается в игру только по команде продолжения
