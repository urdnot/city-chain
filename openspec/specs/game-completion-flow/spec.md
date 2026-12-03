# game-completion-flow Specification

## Purpose

Определять выход с трёх экранов, победу на текущем уровне, продолжение на максимальной сложности и полную победу с единым приоритетом клавиатуры и модальных действий.

## Applicability

Apply top-app-bar-actions and score-player-names to current entry points and actions. The former app-close path is historical.

## Requirements

### Requirement: Screen bars and exit targets
Меню SHALL иметь только крестик без диалога. Рекорды SHALL иметь стрелку в меню и крестик без диалога. В игре стрелка и Back без IME SHALL открывать Exit с целью Menu, крестик — Exit с целью CloseApp. Отдельной кнопки сдачи SHALL NOT быть.

#### Scenario: Menu and scores
- **WHEN** пользователь нажимает крестик меню/рекордов либо стрелку рекордов
- **THEN** крестик закрывает Activity без диалога, стрелка возвращает в меню; в меню стрелки нет

#### Scenario: Game bar and Back
- **WHEN** в игре без диалога нажата стрелка или Back без открытой IME либо крестик
- **THEN** Exit запоминает Menu для стрелки/Back, CloseApp для крестика, не завершая партию до подтверждения

#### Scenario: First exit intent wins
- **WHEN** в одном сценарии повторяются запросы выхода с одинаковой или разными целями
- **THEN** остаются первая цель, одно окно и одна последовательность завершения

### Requirement: Exit waits for accepted game work
Приложение MUST завершить уже принятое игровое действие и предусмотренный им AI-ответ до готового Exit. Ошибка работы SHALL оставлять явный retry без ложного завершения хода. Новые игровые действия при модальном сценарии MUST блокироваться.

#### Scenario: Pending AI
- **WHEN** запрос выхода поступает во время Submit, выбора/подтверждения или ответа AI
- **THEN** принятую последовательность не обрывают и не дублируют; окно получает актуальные score/history после её завершения

#### Scenario: Failed pending action
- **WHEN** ожидаемая игровая работа завершилась ошибкой или отменена
- **THEN** показывается ошибка с повтором этой работы, а готовый диалог не использует неподтверждённый ход

#### Scenario: Victory with pending exit
- **WHEN** AI достигает победного или терминального исхода при уже ожидающем Exit
- **THEN** готовится одно окно с актуальным snapshot и первой явной целью, без наложения второго диалога

### Requirement: Ordinary exit cancellation resumes the session
В Exit «Отмена», касание снаружи и Back без IME SHALL отменять выход без записи. Обычная активная партия MUST сохранять принятые данные, черновик и подсказку. После отмены игрок SHALL продолжать эту же сессию.

#### Scenario: Cancel ordinary exit
- **WHEN** игрок отменяет Exit кнопкой, outside или Back без IME
- **THEN** окно закрывается без записи/навигации/завершения, сохраняются history/score/draft/hint, уже начатый игровой ход не откатывается

#### Scenario: Cancel exit after level victory
- **WHEN** отменяется Exit, а snapshot уже ожидает решения после сдачи AI или исчерпания текущего уровня
- **THEN** та же партия продолжается на Expert с сохранением победы, без записи

#### Scenario: Exit cancellation cannot revive terminal engine
- **WHEN** Exit отменён после того, как ожидаемый AI-ответ уже дал полную терминальную победу
- **THEN** engine не возобновляется, показывается FullWin с целью Menu без записи до действия пользователя

### Requirement: Exhausted current level is an AI surrender
Отсутствие допустимого хода AI на эффективной сложности ниже Expert SHALL давать победу на уровне и предложение продолжения, а не терминальную полную победу. Сдача по прежним порогам SHALL использовать то же предложение. Ошибка каталога MUST NOT считаться исчерпанием ходов.

#### Scenario: Exhausted lower levels
- **WHEN** у AI на Easy, Medium или Hard нет допустимого неиспользованного города на нужную букву
- **THEN** фиксируется победа на текущем уровне с возможностью продолжения, даже если пороги добровольной сдачи ещё не достигнуты

#### Scenario: Existing voluntary surrender
- **WHEN** AI сдаётся по существующим порогам очков и ходов
- **THEN** показывается LevelWin без изменения порогов, с текущим счётом и возможностью продолжения

#### Scenario: Empty initial catalog
- **WHEN** первый стартовый AI-ход невозможен из-за пустого исходного каталога
- **THEN** остаётся ошибка запуска, победа без сыгранной партии не объявляется

### Requirement: Level victory dialog offers scoring continuation
LevelWin SHALL содержать имя, score, «Сохранить и выйти» и «Продолжить». Подтверждение SHALL завершать с целью Menu; «Продолжить», касание снаружи и Back без IME MUST продолжать ту же партию на Expert без записи независимо от набранного имени.

#### Scenario: Three equivalent continue actions
- **WHEN** в LevelWin игрок нажимает «Продолжить», касается снаружи или нажимает Back без IME
- **THEN** окно закрывается, эффективная сложность становится Expert уже для первого следующего AI-ответа, сохраняются session/history/score/used cities/победа, запись отсутствует

#### Scenario: Settings stay unchanged
- **WHEN** победная партия продолжена на Expert
- **THEN** исходная сложность партии и сохранённый выбор следующей игры остаются прежними, AI использует полный Expert-набор и больше не сдаётся добровольно

#### Scenario: Exactly one continue reply
- **WHEN** продолжение повторно нажато, UI пересоздан или ответ задержан
- **THEN** применяется одно продолжение и один предусмотренный AI-ответ, без дополнительного AI-хода; техническая ошибка допускает retry без потери победы

#### Scenario: Empty Expert set immediately after continuation
- **WHEN** после продолжения допустимых AI-ходов нет и на Expert
- **THEN** партия становится терминальной и открывает FullWin; старый LevelWin не появляется вновь

#### Scenario: Save and exit after level victory
- **WHEN** в LevelWin нажата «Сохранить и выйти» с пустым или допустимым непустым именем
- **THEN** применяется необязательная запись рекорда, затем завершение с сохранённой победой и переход в меню, без отдельного предварительного окна

### Requirement: Full victory confirms exit on dismissal
Отсутствие допустимых ходов AI на Expert SHALL завершать партию полной победой и открывать FullWin с именем, score и «Сохранить и выйти». Кнопка, касание вне окна и Back без IME MUST выполнять одинаковый выход в Menu с текущим именем.

#### Scenario: Full victory on Expert
- **WHEN** AI не может сделать допустимый ход на Expert, включая продолженную победную партию
- **THEN** показывается FullWin, история/score/ранее достигнутая победа сохраняются, возобновить терминальный engine нельзя

#### Scenario: Full victory dismissed with empty name
- **WHEN** имя пустое и игрок подтверждает кнопкой, outside или Back без IME
- **THEN** рекорд не записывается, партия освобождается и открывается меню

#### Scenario: Full victory dismissed with name
- **WHEN** имя допустимое непустое и игрок подтверждает кнопкой, outside или Back без IME
- **THEN** выполняется попытка записи подходящего результата с этим именем и только после штатного результата записи открывается меню; outside не теряет введённое имя

### Requirement: Back respects the keyboard before dialog semantics
Первый Back при открытой IME MUST только скрывать её. Без IME Back SHALL отменять Exit, продолжать LevelWin на Expert, подтверждать FullWin, открывать Exit→Menu в игре, возвращать Scores→Menu и передаваться системе в Menu. Одно событие SHALL обрабатывать один слой.

#### Scenario: Back from each name field
- **WHEN** Back нажат в любом из трёх диалогов с открытой клавиатурой
- **THEN** скрывается только IME, имя и диалог сохраняются; следующее нажатие выполняет действие соответствующего диалога

#### Scenario: Repeated Back in ordinary game
- **WHEN** последовательно нажат Back в игре с IME, затем без неё, затем в Exit без IME
- **THEN** скрывается клавиатура, открывается Exit с целью Menu, затем Exit отменяется без навигации

### Requirement: Confirmed finalization executes once
Подтверждённый выход SHALL завершать активную партию с правильным исходом, освобождать её ресурсы и выполнять цель один раз. Повторное подтверждение/отмена во время записи и финализации MUST блокироваться. Ошибка SHALL разрешать повтор незавершённого шага без новой записи.

#### Scenario: Proper outcome and target
- **WHEN** подтверждённый выход успешно завершается
- **THEN** активная партия без победы фиксирует сдачу человека, с победой сохраняет её, терминальная не получает повторной команды; затем Menu удаляет RAM-партию либо CloseApp завершает Activity

#### Scenario: Finalization failure after save
- **WHEN** запись уже успешна, а финализация или cleanup завершились ошибкой
- **THEN** видны сохранённый результат и retry незавершённого шага, повторная запись и возврат к активному набору очков недоступны

### Requirement: In memory lifecycle and existing gameplay are preserved
Recreation/фон SHALL сохранять сценарий и попытку без повторов, новый процесс MUST начинаться без партии. Старые результаты MUST NOT менять новую партию. Поиск, очки, история и работа IME SHALL сохранять прежнее поведение за исключением утверждённых переходов сложности/завершения.

#### Scenario: Recreation and fresh launch
- **WHEN** Activity пересоздаётся во время Continue/save/finalize либо запускается новый процесс
- **THEN** recreation сохраняет owner/имя/цель/попытку без новых действий, новый процесс открывает Menu с durable settings/scores без сессии и автозаписи

#### Scenario: Regression after ordinary cancellation
- **WHEN** игрок отменил обычный Exit и продолжил ввод
- **THEN** работают scoped fuzzy, rank-подсказка с отдельным подтверждением, вся история с окном на два города; hint/Submit сохраняют открытую IME
