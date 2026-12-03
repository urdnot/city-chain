## MODIFIED Requirements

### Requirement: Dismiss actions have dialog specific record semantics
Касание вне окна и Back без IME SHALL игнорировать имя и не сохранять в Exit/LevelWin. В FullWin они MUST использовать текущее имя так же, как кнопка подтверждения. Объявление победы, recomposition и фон SHALL NOT сами создавать запись.

#### Scenario: Cancel exit or continue level victory
- **WHEN** при введённом имени пользователь касается снаружи или нажимает Back без IME в Exit либо LevelWin
- **THEN** имя не сохраняется; Exit возвращает игру, LevelWin продолжает на Hard

#### Scenario: Full win outside with name
- **WHEN** в FullWin введено допустимое непустое имя и пользователь касается снаружи либо нажимает Back без IME
- **THEN** предпринимается та же атомарная запись, что по кнопке, с текущим именем/score и целью Menu

#### Scenario: Passive lifecycle changes
- **WHEN** победа объявлена, UI перерисован или приложение ушло в фон без подтверждающего действия
- **THEN** записи нет, сам переход в победное состояние не выполняет save

### Requirement: Save failure keeps current dialog and result
Техническая ошибка записи или ошибка валидации MUST оставлять имя/score и тот же диалог с явной ошибкой, без ложного ухода. SHALL быть доступны повтор либо исправление/очистка. Отмена/продолжение SHALL сохранять семантику текущего диалога.

#### Scenario: Retry or clear after failure
- **WHEN** save завершился exception или invalid input
- **THEN** частичной записи нет, можно исправить имя и повторить либо очистить его и подтвердить выход без записи; активная партия до успеха не завершена

#### Scenario: Exit and LevelWin failure dismissal
- **WHEN** после ошибки пользователь отменяет Exit либо выбирает продолжение/dismiss в LevelWin
- **THEN** Exit возвращает ту же игру, LevelWin продолжает на Hard, без записи

#### Scenario: FullWin failure dismissal
- **WHEN** после ошибки в FullWin пользователь снова подтверждает кнопкой/outside/Back без IME
- **THEN** выполняется новая сериализованная попытка с текущим именем; при пустом имени запись пропускается, терминальная партия не возобновляется

### Requirement: Durable records do not persist sessions
Committed рекорды SHALL переживать свежий запуск, а сессия, диалог и введённое имя MUST NOT восстанавливаться после нового процесса. Последние настройки новой игры SHALL не меняться от записи или продолжения на Hard.

#### Scenario: Fresh owner
- **WHEN** после подтверждённого выхода создаётся новый владелец приложения
- **THEN** открывается Menu без партии с прежними настройками, а TOP 10 содержит реально сохранённую запись

#### Scenario: Process death during save
- **WHEN** процесс уничтожен во время записи
- **THEN** новый запуск показывает только committed данные без частичной таблицы, восстановления сессии или автоматического повтора save
