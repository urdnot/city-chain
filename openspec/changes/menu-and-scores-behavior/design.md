# Design

## Context

Мотивация и границы — proposal.md; проверяемое поведение — specs/menu-and-scores-interaction/spec.md.

Проверенное состояние проекта:

- MainActivity — ComponentActivity с CityGameTheme, Scaffold и Greeting/Preview; production ViewModel ещё не подключена.
- app/session содержит GameCoordinator с control actor, StateFlow<AppSessionState>, route Menu/Game/Scores, worker и поколениями операций. Есть Start→первый AI→Game, read-only settings/highScores, retry и cleanup. Нет событий перехода Scores/назад и записи настроек. Текущий canStart не проверяет route — это необходимо уточнить при добавлении навигации.
- GameViewModelFactory уже создаёт Activity-independent composition через applicationContext; GameViewModel привязан к viewModelScope, close неблокирующий. MainActivity не должна создавать второй coordinator в Composable.
- LastGameSettingsRepository предоставляет settings Flow и suspend setDifficulty/setLanguage; DataStore сам сериализует edit. Defaults Easy/Russian и декодирование неизвестных значений уже реализованы этапом 8.
- HighScoresRepository.topTen отдаёт готовый упорядоченный List<HighScore(playerName, score: Long)>. Room/TopTenPolicy этапа 9 владеют объединением/порядком; экрану не нужны qualifies/save/readTopTen и собственные seed-строки.
- minSdk 24; Compose/Material3/BOM и Compose UI-test уже подключены. Есть lifecycle-runtime-ktx, lifecycle-viewmodel-ktx 2.9.4, Coroutines/test, ActivityScenario и тестовые runtime/worker seams. UI-компонентов меню/таблицы пока нет.
- В openspec/specs нет опубликованных capabilities. Новое поведение не переписывает выполненный change этапа 10. score_table.md содержит прежнее описание допустимых имён; действующий общий план/этап 9 уже ограничивают имена латиницей. Здесь имени не вводят и эту тему не меняют.

## Goals / Non-Goals

**Goals:** один источник маршрута и настроек, явный контракт сохранения, функциональные stateless Compose-экраны, lifecycle-safe подключение в production Activity, проверяемый запуск с реальной БД.

**Non-Goals:** изменения core, формул, AI, источников/порогов/SQLite asset, схем и реализаций settings/scores storage; отдельный Navigation/DI framework; сохранение route/партии в SavedStateHandle; игровой ввод/ранжирование кандидатов, завершение и запись рекорда, диалоги и визуальная доводка. Пакет session можно расширить, не меняя гарантий последовательности и cleanup этапа 10. Предыдущие спецификации и общий план остаются без изменений.

## Decisions

### 1. Production composition и экранная граница

MainActivity получает одну GameViewModel через ViewModelProvider(this, GameViewModelFactory(applicationContext)) и передаёт state/callbacks в небольшой AppRoot. Сбор StateFlow учитывает lifecycle STARTED существующими lifecycle API (например repeatOnLifecycle); не добавлять новую библиотеку только ради сокращения обвязки. Рекомпозиция не создаёт owner, не вызывает Start и не выполняет запись. Theme остаётся существующей, Greeting и его Preview заменяются previews чистых экранов при необходимости.

AppRoot выбирает экран по state.route через when. MenuScreen/HighScoresScreen принимают данные и события, не получают Context/Room/DataStore/engine. Callback finish Activity находится в Activity, не сохраняется в ViewModel. Возврат/переходы — события coordinator, не remember-стек в UI. Альтернативы: отдельный nav graph и отдельные ViewModel для каждого экрана дали бы второй источник состояния и не нужны для трёх фиксированных маршрутов.

Game — временный read-only экран «Игра запущена» с первым AI-городом из session.history и пояснением, что игровой ввод появится следующим этапом. Не добавлять Submit, счёт/историю полноценного экрана, Home/Finish/Surrender, диалоги или тестовый автоматический ход. Это позволяет на телефоне проверить цепочку Start и вернуться к разработке этапа 12. Для Game здесь не устанавливается специальный Back-handler: игровой диалог и его политика появятся в этапе 13; временно действует стандартное поведение Activity, без сохранения результата. Эта ограниченность явно описывается в README. Тесты этапа 11 не объявляют игровой Back готовым.

### 2. Навигация и актуальность событий

Добавить в control actor события openScores/backToMenu, принимаемые только из соответствующего Menu/Scores без сессии, Start или Disposing. Проверять актуальный actionToken и исходный route, не только визуальный enabled. Уточнить canStart: только Menu, готовые настройки, нет settings-write/error gate и прежние ограничения этапа 10. Старт инвалидирует меню-события до выдачи работы worker. Двойной Start и гонка Scores/Start приводят к первому принятому действию, не к скрытой партии.

Scores доступен при settings Loading/Error и при сохранении предпочтений (само сохранение продолжает жить у владельца), но блокирован после принятого Start и при освобождении. Back из Scores не освобождает runtime и не делает команд движку: там не может быть активной партии. Запоздалые события из прошлого экрана игнорируются. Настройки/список при переходе не перечитывать императивно: их Flow уже наблюдаются координатором.

### 3. Запись выбора как отдельная операция

Дополнить AppSessionState независимым состоянием изменения предпочтений (Idle/Saving/Failed с target, writeId и ошибкой). Не перегружать OperationPhase: она описывает engine/cleanup. settings SourceState остаётся подтверждённым чтением; UI может показывать целевой уровень вместе с индикатором Saving, но не обозначает его как подтверждённый. Меню-событие выбирает соседний enum из явного списка Easy/Medium/Hard/Expert; ни ordinal из БД, ни циклическое wraparound не нужны. Для Russian не принимаются изменения/записи.

Принятое изменение сразу блокирует селекторы/Start и запускает suspend setter в дочерней coroutine владельца, не в синхронном GameWorker и не внутри блокирующего control loop. Completion и Flow emissions возвращаются сообщениями с writeId; actor сопоставляет их. Успех для допуска Start — setter завершился успешно И актуальный settings Flow подтвердил целевой difficulty/language. Порядок этих двух событий не важен; старое Ready до записи не открывает Start. Выбором здесь управляет один владелец; внешнее изменение подтверждённых настроек допускается как новый Flow snapshot, но не подтверждает другой target.

Пока Saving, повторные/устаревшие клики не ставятся в очередь, а отвергаются, поэтому UI не обещает принять быстрый набор из нескольких переключений. После подтверждения пользователь может переключать дальше. Это осознанная простая альтернатива optimistic latest-wins/слиянию очереди: не требуется протокол отката нескольких записей, и Start всегда получает показанный подтверждённый выбор.

При исключении setter публикуется Failed(target), визуально выбирается последнее подтверждённое значение, отдельно показана цель неудачной записи. Доступны «Повторить» того же target или «Отменить изменение»; Start/селекторы закрыты до разрешения ошибки. Отмена убирает target и возвращает gates по текущему SourceState, не записывает откат и не выдумывает defaults. Ошибка чтения независима: retrySettings не считается повтором записи, а ошибка scores не блокирует готовый Start. Cancellation не ловится как успешная запись; при живом владельце её показывают как прерванное изменение с теми же retry/cancel, при clear публикации запрещены. Поздний completion старого writeId не изменяет новое состояние.

При close владелец отменяет свои suspend-подписки/запись; уже завершённый DataStore commit не откатывается. Повторный запуск читает фактическое постоянное значение. Немедленный крестик не обещает сохранить ещё не подтверждённый выбор и не ждёт IO. Подтверждённые настройки сохраняются между запусками, партия — нет.

### 4. Компоненты и loading/error

Стандартные Material3 Button/TextButton/IconButton, Text, progress и простая компоновка. Можно использовать текстовые символы стрелки/крестика с contentDescription, не добавлять icon pack. У селекторов отдельные названия «Предыдущая сложность»/«Следующая сложность», языковые аналоги; у закрытия/возврата — «Закрыть приложение»/«В главное меню». Основные кнопки Start/Scores соответствуют общему плану. Все enabled-поля происходят из state; callbacks дополнительно защищены actor.

Настройки Loading/Error и engine Starting/Failed/Cancelled — отдельные области сообщений. Во время Starting крестик работает, Scores/Start/селекторы нет. Неуспешный Start показывает существующий retryOperation(operationId), с теми же captured settings; после повторного сбоя не создавать второй engine скрытой рекомпозицией. Если Start не получил session, остаётся Menu.

TOP 10 берётся только из state.highScores: Loading — ожидание, Error — сообщение/кнопка retryScores, Ready — готовый список. Нет hardcoded seed fallback и локальной сортировки. Строки сохраняют исходный порядок, используют позицию/индекс для семантики/ключей, а не уникальность playerName или пары. Long отображается без потери точности; цифры можно разделять пробелами, тесты проверяют численное значение. Нейтральный LazyColumn допускает прокрутку при недостатке высоты, но не меняет лимит десять; вместимость и окончательные отступы решаются этапом 14.

### 5. Back и закрытие

Крестик на Menu/Scores вызывает finish() непосредственно через callback Activity; System.exit/killProcess/finishAffinity не нужны. В том числе во время Start он не вызывает RequestExit/Finish/Abandon/qualifies/save. ViewModel clear сам завершает runtime по прежнему безопасному протоколу. Глобальные process-owned Room/DataStore не закрываются экраном.

BackHandler активен для Scores только при отсутствии IME: тогда отправляет backToMenu с актуальным контекстом. При IME приоритет отдаётся её стандартному скрытию; Menu не устанавливает собственный finish-handler. На этих экранах нет модальных диалогов и текстовых полей; тест приоритета IME может использовать test-only fixture, не добавляя ввод в production меню. Общий router диалогов и игрового Back не реализуется заранее. Альтернатива — единый всеперехватывающий Back-handler уже сейчас — нарушила бы стандартный Back меню и добавила бы сценарии будущего этапа.

### 6. Проверки и границы изменений

Unit-тесты с текущими controlled scheduler/worker и recording repositories: routes/gates, все четыре выбора, края/Russian без записи, два порядка setter/Flow, ошибки чтения/записи и независимые retries, cancel failed write, старые write/menu tokens, гонка Start/Scores, отсутствие save/qualifies. Сохранить тесты этапа 10, изменяя лишь ожидания, которые явно расширяются route/write gate.

Compose instrumented tests: чистые компоненты с внедрённым state, callbacks и источниками; enabled/semantics, loading/error, selectors, дубль Start, десять seed-строк и повторяющиеся имена/Long/update, Scores/назад/крестики/Back. Activity integration через узкую factory/dependency injection seam без session singleton и без test host в release. ActivityScenario.recreate проверяет production wiring Menu/Scores/Starting/Game/Saving: тот же ViewModel и ни одного повторного side effect. Отдельный новый owner читает реальные сохранённые preferences/records без RAM-партии.

На API 24 хотя бы одна smoke-проверка настоящего MainActivity с production factory: меню → выбранная подтверждённая сложность → Start → первый AI-город из текущего SQLite asset. Все четыре config режима покрыты контролируемой интеграцией. Ошибки источников моделируются test doubles, постоянные preferences/Room проверяются существующими storage seams с изоляцией/cleanup тестовых данных. Не менять каталог ради fixture и не очищать данные пользователя для smoke.

Приёмка: app unit, connectedDebugAndroidTest на API 24, lintDebug, assembleDebug/Release, отдельный coreOnly :game-core:test; реальные команды/версии/результаты и ограничения — в app/README.md. Существующий skip performance-теста на emulator не выдавать за измерение. Новые perf benchmark и визуальные screenshot-goldens не нужны. Тестовые seams не должны становиться release launcher/экраном или хранить Activity глобально.

## Risks / Trade-offs

- [UI обгоняет сохранение] → Start закрыт до двух подтверждений, события маркируются токеном; оба порядка completion/Flow тестируются.
- [Два владельца маршрута/движка] → Activity-scoped ViewModel, stateless экраны, переходы только в actor; recomposition/recreate не имеют side effects.
- [Попадание в этапы 12–15] → read-only Game-заглушка с явным ограничением; без игрового Back/диалогов, без требования совпадения с макетами.
- [Крестик закрывает в момент IO] → finish не ждёт, гарантии cleanup этапа 10 сохраняются; неподтверждённая настройка не объявляется сохранённой.
- [Одинаковые записи исчезают из таблицы] → позиционные ключи и отсутствие UI distinct/sort, отдельный тест дублей/Long.

## Migration Plan

Изменений постоянных форматов нет. При apply подключается production оболочка вместо Greeting, без изменения preferences keys/Room/catalog versions. Для отката достаточно вернуть старое подключение MainActivity и убрать новые UI/события, не удаляя пользовательские настройки/рекорды. Canonical proposal/design/specs/tasks зеркалируются в codex-artifacts/stage_11; реализация и отметки tasks начинаются только по новому запросу apply.
