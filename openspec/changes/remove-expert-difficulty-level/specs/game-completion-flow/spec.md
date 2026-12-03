## MODIFIED Requirements

### Requirement: Ordinary exit cancellation resumes the session
В Exit «Отмена», касание снаружи и Back без IME SHALL отменять выход без записи. Обычная активная партия MUST сохранять принятые данные, черновик и подсказку. После отмены игрок SHALL продолжать эту же сессию.

#### Scenario: Cancel ordinary exit
- **WHEN** игрок отменяет Exit кнопкой, outside или Back без IME
- **THEN** окно закрывается без записи/навигации/завершения, сохраняются history/score/draft/hint, уже начатый игровой ход не откатывается

#### Scenario: Cancel exit after level victory
- **WHEN** отменяется Exit, а snapshot уже ожидает решения после сдачи AI или исчерпания текущего уровня
- **THEN** та же партия продолжается на Hard с сохранением победы, без записи

#### Scenario: Exit cancellation cannot revive terminal engine
- **WHEN** Exit отменён после того, как ожидаемый AI-ответ уже дал полную терминальную победу
- **THEN** engine не возобновляется, показывается FullWin с целью Menu без записи до действия пользователя

### Requirement: Exhausted current level is an AI surrender
Отсутствие допустимого хода AI на эффективной сложности ниже Hard SHALL давать победу на уровне и предложение продолжения, а не терминальную полную победу. Сдача по прежним порогам SHALL использовать то же предложение. Ошибка каталога MUST NOT считаться исчерпанием ходов.

#### Scenario: Exhausted lower levels
- **WHEN** у AI на Easy или Medium нет допустимого неиспользованного города на нужную букву
- **THEN** фиксируется победа на текущем уровне с возможностью продолжения, даже если пороги добровольной сдачи ещё не достигнуты

#### Scenario: Existing voluntary surrender
- **WHEN** AI сдаётся по существующим порогам очков и ходов
- **THEN** показывается LevelWin без изменения порогов, с текущим счётом и возможностью продолжения

#### Scenario: Empty initial catalog
- **WHEN** первый стартовый AI-ход невозможен из-за пустого исходного каталога
- **THEN** остаётся ошибка запуска, победа без сыгранной партии не объявляется

### Requirement: Back respects the keyboard before dialog semantics
Первый Back при открытой IME MUST только скрывать её. Без IME Back SHALL отменять Exit, продолжать LevelWin на Hard, подтверждать FullWin, открывать Exit→Menu в игре, возвращать Scores→Menu и передаваться системе в Menu. Одно событие SHALL обрабатывать один слой.

#### Scenario: Back from each name field
- **WHEN** Back нажат в любом из трёх диалогов с открытой клавиатурой
- **THEN** скрывается только IME, имя и диалог сохраняются; следующее нажатие выполняет действие соответствующего диалога

#### Scenario: Repeated Back in ordinary game
- **WHEN** последовательно нажат Back в игре с IME, затем без неё, затем в Exit без IME
- **THEN** скрывается клавиатура, открывается Exit с целью Menu, затем Exit отменяется без навигации

## REMOVED Requirements

### Requirement: Level victory dialog offers scoring continuation
**Reason**: Сценарии прежнего контракта ссылались на четвёртый режим. Проверки перенесены в требование для трёх режимов.
**Migration**: Level victory offers continued scoring on Hard.

### Requirement: Full victory confirms exit on dismissal
**Reason**: Сценарии прежнего контракта ссылались на четвёртый режим. Проверки перенесены в требование для трёх режимов.
**Migration**: Full victory on Hard confirms exit on dismissal.

## ADDED Requirements

### Requirement: Level victory offers continued scoring on Hard
LevelWin SHALL содержать имя, score, «Сохранить и выйти» и «Продолжить». Подтверждение SHALL завершать с целью Menu; «Продолжить», касание снаружи и Back без IME MUST продолжать ту же партию на Hard без записи независимо от набранного имени.

#### Scenario: Three equivalent continue actions
- **WHEN** в LevelWin игрок нажимает «Продолжить», касается снаружи или нажимает Back без IME
- **THEN** окно закрывается, эффективная сложность становится Hard уже для первого следующего AI-ответа, сохраняются session/history/score/used cities/победа, запись отсутствует

#### Scenario: Settings stay unchanged
- **WHEN** победная партия продолжена на Hard
- **THEN** исходная сложность партии и сохранённый выбор следующей игры остаются прежними, AI использует полный Hard-набор и больше не сдаётся добровольно

#### Scenario: Exactly one continue reply
- **WHEN** продолжение повторно нажато, UI пересоздан или ответ задержан
- **THEN** применяется одно продолжение и один предусмотренный AI-ответ, без дополнительного AI-хода; техническая ошибка допускает retry без потери победы

#### Scenario: Empty Hard set immediately after continuation
- **WHEN** после продолжения допустимых AI-ходов нет и на Hard
- **THEN** партия становится терминальной и открывает FullWin; старый LevelWin не появляется вновь

#### Scenario: Save and exit after level victory
- **WHEN** в LevelWin нажата «Сохранить и выйти» с пустым или допустимым непустым именем
- **THEN** применяется необязательная запись рекорда, затем завершение с сохранённой победой и переход в меню, без отдельного предварительного окна

### Requirement: Full victory on Hard confirms exit on dismissal
Отсутствие допустимых ходов AI на Hard SHALL завершать партию полной победой и открывать FullWin с именем, score и «Сохранить и выйти». Кнопка, касание вне окна и Back без IME MUST выполнять одинаковый выход в Menu с текущим именем.

#### Scenario: Full victory on Hard
- **WHEN** AI не может сделать допустимый ход на Hard, включая продолженную победную партию
- **THEN** показывается FullWin, история/score/ранее достигнутая победа сохраняются, возобновить терминальный engine нельзя

#### Scenario: Full victory dismissed with empty name
- **WHEN** имя пустое и игрок подтверждает кнопкой, outside или Back без IME
- **THEN** рекорд не записывается, партия освобождается и открывается меню

#### Scenario: Full victory dismissed with name
- **WHEN** имя допустимое непустое и игрок подтверждает кнопкой, outside или Back без IME
- **THEN** выполняется попытка записи подходящего результата с этим именем и только после штатного результата записи открывается меню; outside не теряет введённое имя
