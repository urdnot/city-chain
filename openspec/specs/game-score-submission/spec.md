# game-score-submission Specification

## Purpose

Обрабатывать необязательное имя в диалогах выхода и победы, сохраняя подходящий итоговый результат в единый TOP 10 перед уходом без повторных записей и без блокировки выхода при пустом имени.

## Applicability

The current name validation, display and empty-draft action follow score-player-names. Earlier Latin-only or fixed 12-character restrictions are superseded.

## Requirements

### Requirement: Every completion dialog has optional initially empty name
Exit, LevelWin и FullWin SHALL показывать текущий Long-score, очищаемое поле имени и «Сохранить и выйти» независимо от попадания в TOP 10. Новый сценарий MUST начинаться с пустого value и тусклой подсказки «Введите имя»; placeholder не является именем.

#### Scenario: New dialog of each kind
- **WHEN** открывается новый Exit, LevelWin или FullWin
- **THEN** имя пустое, видна подсказка «Введите имя», нет красной рамки ошибки пустоты, при готовом сценарии кнопка активна; отдельный no-save-диалог не используется

#### Scenario: Recreation preserves edited name
- **WHEN** Activity пересоздаётся в том же открытом сценарии
- **THEN** набранное имя сохраняется, не очищается и не заменяется placeholder; следующий новый сценарий вновь начинается пустым

### Requirement: Empty name exits without storage
Пустое имя MUST означать отказ от записи, а не ошибку валидации UI. Подтверждение SHALL завершать по цели сценария без обращения к хранилищу рекордов. Доступность такого выхода SHALL NOT зависеть от загрузки или ошибки TOP 10.

#### Scenario: Exit without a name
- **WHEN** игрок подтверждает пустое имя в Exit или LevelWin либо подтверждает FullWin кнопкой/outside/Back без IME
- **THEN** проверки/записи рекордов нет, сессия завершается и выполняется цель; Exit сохраняет Menu/CloseApp, победные диалоги ведут в Menu

#### Scenario: Clear optional name
- **WHEN** игрок очищает ранее введённое имя
- **THEN** value становится пустым, видна подсказка и кнопка остаётся активной при Ready, подтверждение не передаёт пустое имя хранилищу

### Requirement: Nonempty name retains Latin length validation
Непустое имя SHALL содержать не больше 12 Unicode code points, каждый — буква латинского скрипта. Некорректный proposed edit при наборе/вставке MUST отклоняться целиком без изменения прежнего текста. Преобразование имени SHALL отсутствовать.

#### Scenario: Valid Latin name
- **WHEN** игрок вводит от 1 до 12 допустимых букв, включая латинские буквы с диакритикой
- **THEN** имя принимается без trim/транслитерации, его можно подтвердить

#### Scenario: Invalid or too long insertion
- **WHEN** изменение дало бы 13 букв либо кириллицу/цифры/пробелы/пунктуацию/emoji/недопустимые combining symbols
- **THEN** всё изменение отклоняется и прежнее допустимое имя либо пустая строка сохраняется

### Requirement: Nonempty confirmation saves only qualified scores
Подтверждение допустимого непустого имени SHALL атомарно проверять попадание текущего результата в общий TOP 10 и сохранять его только при попадании. Успех записи или штатное непопадание MUST разрешать завершение и уход без второго подтверждения.

#### Scenario: Qualified result
- **WHEN** подтверждено допустимое непустое имя и результат входит в TOP 10
- **THEN** одна пользовательская запись создаётся до окончательного ухода, затем выполняется цель сценария

#### Scenario: Unqualified result
- **WHEN** подтверждено допустимое непустое имя, но результат не входит в TOP 10, в том числе из-за изменения таблицы
- **THEN** запись не создаётся, подтверждённый выход всё равно завершается без нового окна/ошибки квалификации и без ложного сообщения «Рекорд сохранён»

#### Scenario: Boundary ties
- **WHEN** результат сравнивается с пограничной записью
- **THEN** действует общий порядок: пользователь выше стартового, старый пользователь выше нового; собственный UI-порог не вводится

### Requirement: Dismiss actions have dialog specific record semantics
Касание вне окна и Back без IME SHALL игнорировать имя и не сохранять в Exit/LevelWin. В FullWin они MUST использовать текущее имя так же, как кнопка подтверждения. Объявление победы, recomposition и фон SHALL NOT сами создавать запись.

#### Scenario: Cancel exit or continue level victory
- **WHEN** при введённом имени пользователь касается снаружи или нажимает Back без IME в Exit либо LevelWin
- **THEN** имя не сохраняется; Exit возвращает игру, LevelWin продолжает на Expert

#### Scenario: Full win outside with name
- **WHEN** в FullWin введено допустимое непустое имя и пользователь касается снаружи либо нажимает Back без IME
- **THEN** предпринимается та же атомарная запись, что по кнопке, с текущим именем/score и целью Menu

#### Scenario: Passive lifecycle changes
- **WHEN** победа объявлена, UI перерисован или приложение ушло в фон без подтверждающего действия
- **THEN** записи нет, сам переход в победное состояние не выполняет save

### Requirement: Confirmed payload and record receipt prevent duplicates
Во время записи/финализации имя, score и цель MUST быть фиксированы; повторы и cancel/dismiss SHALL блокироваться. Успешная запись SHALL отмечаться в RAM до следующего шага. Повтор финализации MUST NOT записывать рекорд снова или возвращать игру к набору очков.

#### Scenario: Rapid confirmation and recreation
- **WHEN** кнопка/outside/Back поступают быстро или Activity пересоздаётся во время save
- **THEN** выполняется одна попытка записи этого действия и не более одной committed записи, без смены payload; Back при открытой IME может лишь скрыть её

#### Scenario: Record saved and finalization failed
- **WHEN** запись завершилась успешно, но дальнейшее завершение/cleanup завершилось ошибкой
- **THEN** показываются «Рекорд сохранён» и retry только незавершённого шага, без нового save и продолжения сессии

#### Scenario: Independent identical result
- **WHEN** другая партия сохраняет то же имя/score при допустимой квалификации
- **THEN** запись разрешается по общему TOP 10, дедупликации по имени/счёту нет

### Requirement: Save failure keeps current dialog and result
Техническая ошибка записи или ошибка валидации MUST оставлять имя/score и тот же диалог с явной ошибкой, без ложного ухода. SHALL быть доступны повтор либо исправление/очистка. Отмена/продолжение SHALL сохранять семантику текущего диалога.

#### Scenario: Retry or clear after failure
- **WHEN** save завершился exception или invalid input
- **THEN** частичной записи нет, можно исправить имя и повторить либо очистить его и подтвердить выход без записи; активная партия до успеха не завершена

#### Scenario: Exit and LevelWin failure dismissal
- **WHEN** после ошибки пользователь отменяет Exit либо выбирает продолжение/dismiss в LevelWin
- **THEN** Exit возвращает ту же игру, LevelWin продолжает на Expert, без записи

#### Scenario: FullWin failure dismissal
- **WHEN** после ошибки в FullWin пользователь снова подтверждает кнопкой/outside/Back без IME
- **THEN** выполняется новая сериализованная попытка с текущим именем; при пустом имени запись пропускается, терминальная партия не возобновляется

### Requirement: Durable records do not persist sessions
Committed рекорды SHALL переживать свежий запуск, а сессия, диалог и введённое имя MUST NOT восстанавливаться после нового процесса. Последние настройки новой игры SHALL не меняться от записи или продолжения на Expert.

#### Scenario: Fresh owner
- **WHEN** после подтверждённого выхода создаётся новый владелец приложения
- **THEN** открывается Menu без партии с прежними настройками, а TOP 10 содержит реально сохранённую запись

#### Scenario: Process death during save
- **WHEN** процесс уничтожен во время записи
- **THEN** новый запуск показывает только committed данные без частичной таблицы, восстановления сессии или автоматического повтора save
