# game-layout-cache Specification

## Purpose

Сохраняет последнее измерение доступной высоты над клавиатурой и высоту последней успешной базовой компоновки отдельно, чтобы восстанавливать игровой экран между запусками без блокировки интерфейса.

## Applicability

Apply the later portrait-only cache rules. Only settled measurements qualify under settled-portrait-ime-size. Landscape cannot overwrite portrait values. Persistence failures retain the current in-memory values.

## Requirements

### Requirement: Two independent nullable heights share existing settings storage
Существующее хранилище настроек SHALL содержать `imeAvailableHeightPx: Int?` и `baseAvailableHeightPx: Int?` без отдельного файла хранилища. Первое значение SHALL означать последнее измерение при открытой IME, второе — высоту последней успешной A. Эти значения MUST не являться сохранением игровой партии.

#### Scenario: Existing installation has no new values
- **WHEN** читаются ранее сохранённые настройки без новых полей
- **THEN** оба значения равны null, а сохранённые сложность и язык остаются прежними

### Requirement: Settings load once into shared memory
При старте владельца настроек приложение SHALL асинхронно загрузить настройки и оба значения в общий снимок памяти. После готовности снимка расчёт UI SHALL синхронно читать только память. Открытие экрана, новая партия и анимационные кадры MUST не запускать отдельное дисковое чтение.

#### Scenario: Multiple screens and games share loaded cache
- **WHEN** после загрузки игрок несколько раз открывает игровой экран
- **THEN** каждый экран получает актуальный кэш из памяти, без нового блокирующего чтения

### Requirement: Invalid or missing cached values are safe
Отсутствующее, неверно типизированное или неположительное значение SHALL трактоваться как null независимо для каждого ключа. Положительные высоты SHALL проверяться относительно текущего тела и размеров компонентов до применения; кэш MUST не заменять реальное измерение новой IME.

#### Scenario: One key is malformed
- **WHEN** последнее измерение повреждено, а сохранённая высота A пригодна
- **THEN** последнее измерение считается отсутствующим, пригодная база A сохраняется и остальные настройки читаются нормально

#### Scenario: Saved base is unusable in current window
- **WHEN** высота A больше текущего безопасного тела или не даёт разместить измеренные компоненты
- **THEN** UI использует исходную компоновку с безопасной прокруткой при необходимости и повторно оценивает сценарий после открытия IME

### Requirement: Observations update memory before persistence
После завершённого измерения открытой IME новое значение SHALL немедленно обновлять `imeAvailableHeightPx` в памяти. Расчёт компоновки и анимация MUST не ожидать сохранения. Промежуточные кадры открытия/закрытия, скрытая IME и окно диалога MUST не перезаписывать кэш измерений игрового тела.

#### Scenario: Slow write during keyboard resize
- **WHEN** доступная высота изменилась и фоновое сохранение задержано
- **THEN** UI сразу использует новое значение из памяти, а запись продолжается независимо

### Requirement: Cache persistence failure does not interrupt play
Ошибка фонового сохранения SHALL сохранять актуальные значения памяти и работоспособность UI. Приложение MUST не сбрасывать выбранную компоновку или блокировать игру из-за кэша. На следующем запуске SHALL использоваться последнее реально сохранённое значение либо безопасная исходная компоновка.

#### Scenario: Disk write fails
- **WHEN** сохранить новое измерение не удалось
- **THEN** текущий экран продолжает работать по памяти, ошибка доступна диагностике без игрового модального окна
- **AND** до успешного сохранения постоянство нового значения между запусками не гарантируется

### Requirement: Observation and baseline promotion are separate
Хранилище SHALL сохранять два существующих ключа: `imeAvailableHeightPx` для последней подтверждённой доступной высоты при открытой IME и `baseAvailableHeightPx` для принятой базы. Сохранение наблюдения MUST не заменять базу автоматически только потому, что все компоненты помещаются.

#### Scenario: Open viewport is larger than retained base
- **WHEN** база 1000 px пригодна и завершённое открытие оставляет 1100 px
- **THEN** сохраняются значения 1100/1000, а после перезапуска используется база 1000 px

#### Scenario: First valid base is retained on first opening
- **WHEN** исходная база верхних 2/3 помещается над IME и до этого сохранённой базы не было
- **THEN** принятой базой становится высота этого размещения, а не вся свободная область над IME

### Requirement: Only confirmed opened measurements are persisted
Наблюдение SHALL записываться только для подтверждённого завершённого открытия или завершённого изменения размеров открытой IME. Промежуточные кадры открытия, скрытия и отменённые переходы MUST не записывать измерение или новую базу. Один лишь таймаут стабильности MUST не подтверждать открытое состояние во время скрытия.

#### Scenario: Closing takes longer than debounce
- **WHEN** IME скрывается дольше прежнего интервала 350 ms и некоторое время имеет положительный inset
- **THEN** это не порождает запись увеличенной высоты как завершённого открытия

#### Scenario: Opened keyboard changes size
- **WHEN** уже открытая клавиатура завершила изменение высоты, не являющееся скрытием
- **THEN** новое подтверждённое измерение сохраняется, а пригодная база остаётся прежней

### Requirement: Interrupted transitions cannot publish stale state
Наблюдения SHALL принадлежать текущему поколению перехода. После повторного открытия, закрытия или ухода с экрана отложенные события прежнего поколения MUST не менять размещение и не публиковать устаревшую базу. Записи SHALL сохранять порядок через существующего единственного владельца DataStore.

#### Scenario: Reopen interrupts a pending closing observation
- **WHEN** повторное открытие отменило скрытие до выполнения отложенного callback
- **THEN** callback старого перехода игнорируется, последняя действительная запись не перезаписывается устаревшей

### Requirement: Existing storage remains compatible
Изменение SHALL использовать прежний SettingsStorage/DataStore и два ключа без нового файла или миграции пользовательских настроек. Загруженная положительная база SHALL проверяться на пригодность по текущим размерам и содержимому; непригодная база MUST не заставлять скрывать доступные компоненты или нарушать минимальные интервалы.

#### Scenario: Existing installation contains an older cached height
- **WHEN** приложение загружает ранее записанную базу
- **THEN** пригодное значение используется без вступительной анимации, непригодное заменяется безопасным размещением, а сложность и язык не изменяются

### Requirement: Failed height persistence retains current memory silently

При ошибке записи imeAvailableHeightPx или baseAvailableHeightPx приложение SHALL сохранять актуальную пару в памяти владельца кэша. Ошибка MUST не откатывать компоновку, блокировать игру или выводить сообщение, диалог, Toast, Snackbar либо действие повтора на любом экране.

#### Scenario: Accepted baseline cannot be persisted
- **GIVEN** на диске сохранена пара 900/900, а принято новое измерение и база 1000/1000
- **WHEN** запись новой пары завершается ошибкой
- **THEN** в памяти остаётся 1000/1000, работа UI продолжается, сообщение отсутствует в игре и после возврата в меню

### Requirement: Subsequent screens use the shared current heights

При повторном открытии игры в том же процессе приложение SHALL использовать актуальные измерения из общего владельца кэша, включая не записанные на диск. Проверки пригодности высот, правила обновления базы A и сохранения её при C MUST оставаться прежними.

#### Scenario: Start another game after a failed write
- **WHEN** после ошибки записи игрок возвращается в меню и начинает другую партию в том же процессе
- **THEN** новый игровой экран получает текущую пару высот из памяти без отдельного дискового чтения и применяет её при пригодности

### Requirement: Restart loads durable heights without retry loops

После перезапуска процесса приложение SHALL использовать реально сохранённую пару либо прежнее безопасное поведение для отсутствующих значений. Ошибка записи MUST не создавать циклические повторы; новые отличающиеся измерения SHALL продолжать обрабатываться обычной очередью без отката от старых завершений.

#### Scenario: Reopen persisted cache after a failure
- **GIVEN** на диске 900/900, а запись актуальных 1000/1000 не удалась
- **WHEN** процесс приложения перезапущен
- **THEN** загружается 900/900 с обычной проверкой пригодности; неуспешная пара не считается сохранённой

#### Scenario: Measurement follows an unsuccessful write
- **WHEN** после ошибки повторяются одинаковые измерения, затем приходит отличающееся корректное измерение
- **THEN** одинаковые значения не запускают цикл записи, новое измерение обновляет память и ставится в обычную очередь

### Requirement: Landscape does not use or update the height cache

Ландшафтная компоновка SHALL игнорировать imeAvailableHeightPx и baseAvailableHeightPx, не устанавливать базовую высоту и не использовать правило верхних 2/3. Она MUST не отправлять обновления обоих ключей в DataStore при открытии/закрытии IME, повороте или измерении. Новые ландшафтные ключи MUST не создаваться.

#### Scenario: Existing portrait cache while landscape opens IME
- **GIVEN** в памяти и DataStore есть портретная пара высот
- **WHEN** в ландшафте открывается и закрывается IME и выполняется A либо C
- **THEN** положение зависит от текущих размеров, а оба портретных значения остаются прежними и запрос записи не отправляется

#### Scenario: Cache is missing or arbitrary
- **WHEN** ландшафт показан с отсутствующим либо отличающимся кэшем
- **THEN** при одинаковой текущей геометрии получается одинаковая компоновка без ожидания готовности кэша

### Requirement: Rotation keeps portrait measurements isolated

После возврата в портрет приложение SHALL применять существующую проверку пригодности сохранённой базы и обычные A/C. Поворот MUST не подменять базу ландшафтной высотой; отложенное наблюдение прежней компоновки MUST не записывать измерение из другой ориентации.

#### Scenario: Return to portrait after scrolling in landscape
- **GIVEN** в портрете была принята пригодная база, а в ландшафте потребовалась прокрутка
- **WHEN** игрок возвращается в портрет
- **THEN** доступна прежняя портретная база с проверкой пригодности, а ландшафтная прокрутка не становится её новым значением

#### Scenario: Rotate during a deferred observation
- **WHEN** ориентация меняется до доставки отложенного наблюдения геометрии
- **THEN** наблюдение не записывает ландшафтные размеры в портретный кэш

### Requirement: Only fitting A replaces the saved base
Успешная A SHALL обновлять `baseAvailableHeightPx` и последнее измерение одним согласованным обновлением. C SHALL менять только последнее измерение и сохранять прежнее значение базы, включая null. Закрытие IME MUST не записывать высоту закрытого экрана вместо базы A.

#### Scenario: A then C then app restart
- **WHEN** A сохранена для 900 px, затем C измерена для 600 px и приложение перезапущено после завершения записи
- **THEN** последнее измерение равно 600, база равна 900 и закрытый экран рассчитывается по базе 900 при её пригодности

#### Scenario: C occurs before any A
- **WHEN** первый замер приводит к C
- **THEN** сохраняется последнее измерение, база остаётся null и следующий закрытый экран использует верхние 2/3

### Requirement: Ordered cache writes across A and C
Одинаковые значения SHALL не создавать повторных записей. Более старый запрос MUST не перезаписывать более новое состояние. Обновления высот SHALL сохранять актуальные язык/сложность и MUST не изменять выбор сложности, доступность кнопок меню, игровую партию или токены пользовательских действий.

#### Scenario: Rapid A C A observations overlap difficulty changes
- **WHEN** сохранения нескольких разных высот задержаны и одновременно меняется сложность
- **THEN** после завершения очереди сохранены последнее измерение, последняя база A и последний выбранный уровень сложности
- **AND** повтор одинакового наблюдения не добавляет новую запись

### Requirement: Stable input placement after rotation

The game SHALL place the input row directly at the position for the destination orientation once its viewport, insets and content geometry are established. Rotation alone SHALL NOT initiate a subsequent animated relocation or a visible delayed automatic scroll.

#### Scenario: Rotate with keyboard hidden
- **WHEN** a player rotates between portrait and landscape with the keyboard hidden, including a return to a portrait window with a matching saved baseline
- **THEN** the field, hint and confirmation controls appear together at the destination position without sliding from an intermediate position after the window settles

#### Scenario: Rotate with keyboard visible
- **WHEN** a player rotates with the input focused and the keyboard remains visible in a destination viewport requiring scrolling
- **THEN** the row is revealed at the intended initial scroll position without a second jump after layout settles, and manual scrolling remains available

#### Scenario: Keyboard is opened after rotation
- **WHEN** the player opens or closes the keyboard after rotation has finished
- **THEN** the normal keyboard placement and scrolling rules still apply
