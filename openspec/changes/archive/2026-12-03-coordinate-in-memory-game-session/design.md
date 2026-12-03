# Design

## Context

Мотивация — proposal.md; контракт — specs/in-memory-game-coordination/spec.md. Этап 10 — логический владелец и протокол для будущего UI, не реализация экранов этапов 11–13.

Проверено в коде:

- GameEngine синхронен, execute/snapshot защищены monitor. Start сам выбирает первый AI-город. Submit/Confirm могут вернуть AppTurn; MakeAiMove выполняется отдельно. Continue уже выполняет ожидавшийся AI-ответ внутри команды. EngineResult различает Applied/AlreadyApplied/Rejected/Failed; Failed сохраняет прежний committed snapshot, CancellationException не маскируется. Заголовок содержит commandId/sessionId/expectedRevision.
- AndroidCatalogProvider.getOrOpen, bundle.newEngine/sessionConfig/execute/close требуют worker. Bundle.execute не проверяет отмену после commit; read(signal) связывает синхронные чтения с CancellationSignal. Каталог и источники уже готовы, переписывать их не нужно.
- LastGameSettingsRepository предоставляет Flow/read и setters; HighScoresRepository — Flow/read/qualifies/save. Владельцы этих хранилищ process-wide; координатор не должен закрывать их при onCleared.
- MainActivity показывает Hello Android; ViewModel/координатора нет. Lifecycle ViewModel 2.9.4 уже разрешался транзитивно (build/stage8-dependencies.log), хотя явная catalog-зависимость только runtime-ktx 2.6.1. Coroutines core/test 1.10.2, Room/KSP, JUnit4 и Android-тесты есть; minSdk 24, AGP 9.2.1/Kotlin 2.4.21, JVM target 11.

## Goals / Non-Goals

**Goals:** одно RAM-владение; проверяемый автомат событий вокруг существующего движка; responsive control state и последовательный worker; детерминированные тесты ошибок/запоздалых результатов/очистки; ViewModel без сохранения партии.

**Non-Goals:** Compose, nav graph, MainActivity wiring, callbacks клавиатуры/системного Back, подбор текстов/автовыбор кандидата/нажатие подсказки, eligibility/сохранение рекорда, визуальные диалоги/закрытие Activity. Не менять GameEngine, формулу/AI, данные, repository/schema этапов 8–9 или общий план. Не вводить SavedStateHandle, SessionRepository, DI-фреймворк или новый модуль.

## Decisions

### 1. Состояние и граница слоя

Один пакет app/session: GameCoordinator (обычный Kotlin-класс с внедрённым scope/dispatchers/портами), GameViewModel, factory и минимальный Android runtime-адаптер. Coordinator публикует StateFlow<AppSessionState>, ViewModel делегирует ему события и exposes read-only state. Отдельный mutable state во ViewModel не создаётся.

Состояние включает:

| Поле | Смысл |
| --- | --- |
| route: Menu/Game/Scores | Три допустимых маршрута; здесь initial Menu и переход Start→Game. Кнопочная навигация Scores/назад появляется в этапе 11 |
| settings / highScores | Loading/Ready/Error существующих read-only источников, независимых от engine; retry отдельного источника |
| session: GameSession? | Последний authoritative immutable snapshot, не сам изменяемый engine |
| draft + draftVersion | Только RAM-черновик; история/очки/used IDs из него не выводятся |
| operation | Idle/Starting/Executing/Failed/Disposing, идентичность операции и данные допустимого retry |
| input context | Поколение/sessionId/revision/draftVersion и token допустимого действия |
| exitRequest | null либо цель Menu/CloseApp + Waiting/Ready и ревизия согласованного снимка |

Выбор/победа/терминальный итог доступны через session.pendingChoice/status/humanVictory/result; не копировать их в независимо изменяемую вторую бизнес-модель. Derived gates canSubmit/canConfirm/canContinue вычисляются из snapshot + operation + exitRequest. Полный GameChoice и токен сохраняются, но конкретный вариант по rank здесь не выбирается. Показ модального окна — будущий renderer; здесь только состояние ожидания действия. Тексты ошибок типизированы, русские сообщения этапа 12 не добавлять.

### 2. Два последовательных контура вместо mutex вокруг IO

Control loop (один reducer/actor на Main в production, test dispatcher в unit-тестах) единолично принимает события, меняет state и проверяет контекст. Тяжёлая работа запускается отдельным последовательным worker; completion возвращается событием в reducer. Не удерживать UI actor/mutex на протяжении открытия SQLite/execute и не делать engine.snapshot() на Main: monitor мог бы заблокировать UI во время AI.

На одну generation допускается не более одной игровой операции in flight. Submit/Confirm/Continue во время несовместимой операции отклоняются на admission, не копятся как будущие игровые команды. Control loop при этом продолжает принимать RequestExit/закрытие владельца/завершения источников. Приоритет и порядок задаются последовательностью reducer; потоковых гонок у MutableStateFlow нет. Worker/контроль внедряются, unit-тесты управляют их выполнением без sleep/реальных задержек.

Альтернатива launch+Mutex { withContext(IO) ... } вокруг всего координатора не подходит: она задерживала бы запрос выхода/clear за долгой командой и оставляла бы лишние нажатия в очереди до следующего хода.

### 3. Доставка событий и команды движка

Контракт app-событий: Start(actionToken), DraftChanged(text), Submit(actionToken, inputContext), ConfirmChoice(actionToken, choiceToken, cityId), CancelChoice(...), Continue/Finish(...), RetryOperation(operationId), RequestExit(target), CancelExit, RetrySettings/RetryScores. Техническое releaseSession() предназначено владельцу/тестам и будущему подтверждённому сценарию этапа 13; оно не привязывается к Back/крестику здесь. Clear закрывает координатор окончательно.

Start разрешён только при Ready(settings), отсутствии активной партии и неидущем Start/dispose. При приёме фиксируется копия settings, создаются generation/sessionId, operationId и один commandId. Игровая конфигурация получается из runtime с фактическими версиями каталога/правил/очки, не из новых констант координатора. Пока первое выполнение не успешно, опубликован Starting без притворного принятого хода; готовый Game публикуется после EngineCommand.Start. При смене настроек сессия не пересоздаётся.

Неосвобождённый Finished snapshot тоже занимает session slot: новый Start доступен после технического release, которое будущий сценарий выполнит после подтверждённого ухода. Это не автоматическая потеря финального результата при повторном Start.

actionToken связан с опубликованным состоянием и потребляется один раз при приёме действия. Submit захватывает текст/версию черновика, sessionId/revision; повтор той же отправки из кнопки/IME не получает новый engine commandId, даже если transport eventId различается. Устаревший inputContext отвергается, не «исправляется» до текущей revision. Потреблённый token не становится повторно пригодным после ошибки; retry — отдельное явное действие. Новая правка/новая допустимая фаза выдаёт актуальный token. UI будущих этапов обязан передавать этот контекст; одного debounce по времени нет.

Confirm/CancelChoice проверяют актуальные generation/sessionId/revision/ChoiceToken и передаются готовому API. CancelChoice возвращает фазу по движку. DraftChanged меняет только черновик/его версию, не начисляет очки и не имитирует принятый ход; композиция отмены устаревшей подсказки при редактировании относится к этапу 12. Пока engine AwaitingChoice, обычный Submit не отправляется вместо Confirm/CancelChoice.

После Applied/AlreadyApplied сохраняется authoritative snapshot. Если snapshot=AppTurn, назначается один внутренний MakeAiMove с ключом (generation, revision, operation kind); этот latch исключает повторное назначение при повторной доставке результата. После Start не вызывать MakeAiMove: Start уже вернул первый город/HumanTurn. Continue также сам даёт AI-ответ; ориентироваться на возвращённую фазу, а не всегда запускать ещё один AI. AwaitingChoice/AwaitingFinishOrContinue/Finished блокируют ordinary input и не запускают AI автоматически. Finish завершает только через готовое правило ядра, без записи результата в Room и без ухода с экрана.

### 4. Минимальный runtime port и Android adapter

В app/session ввести интерфейсы GameRuntimeFactory и GameRuntime: worker-only open(settings, cancellation), execute(EngineCommand, cancellation), close(). В runtime инкапсулированы engine/config; coordinator не зависит от SQLite/Context. Порт возвращает существующие EngineResult и SessionConfig, не создаёт параллельную реализацию игры. Fake factory/порты и существующий in-memory GameEngine используются в unit-тестах; RandomSource/ID provider внедряются для воспроизводимости.

Android factory использует один AndroidCatalogProvider на жизненный цикл coordinator с applicationContext. На worker: getOrOpen → проверить поддержанный язык → bundle.sessionConfig(difficulty) → bundle.newEngine(random). Execute делегируется bundle.execute(engine, command, signal). Close закрывает только собственный bundle, только после окончания чтений/операций. На Start-failure после открытия, но до передачи владения runtime, bundle закрывается в finally. При новой сессии — новый engine, не Start на уже использованном GameEngine. Provider может повторно открыть свой закрытый кэш, каталог не импортируется и не готовится заново на каждый ход.

Production dependencies factory берёт SettingsStorage/HighScoresStorage по applicationContext. Они process-owned: coordinator завершает только свои subscriptions, не закрывает глобальную Room/DataStore. Для нового ViewModelStore создаётся новая RAM-композиция; глобального session singleton нет. MainActivity пока не вызывает эту factory, UI пользователя не меняется.

### 5. Отмена, результаты и закрытие без потери commit

Каждая operation хранит generation/sessionId/operationId и cancellation handle. Android handle вызывает CancellationSignal.cancel, а worker доводит синхронный вызов до результата/finally. Одной отмены coroutine недостаточно для блокирующего execute: SQL/циклы должны видеть сигнал. Control request закрытия активирует сигнал без ожидания Main.

Не оборачивать актуальную committed-команду в такую suspend-границу, которая после engine commit из-за prompt cancellation теряет Applied. Для рабочих команд completion доставляется контроллеру до снятия busy; использовать отдельную owned worker lifetime/явный completion, а не автоматическую отмену job на каждое UI-событие. AndroidCatalogBundle.execute уже не проверяет отмену после commit — это правило сохранить. Сигнал отмены рабочей команды запрашивается при release/clear, когда её generation уже недействительна; обычный RequestExit AI не отменяет.

Release увеличивает generation до отмены и очищает опубликованную партию, помечает Disposing. Новая игровая операция ждёт quiescence/закрытия старого runtime; нельзя закрыть bundle при активном Cursor и нельзя использовать один engine для новой партии. Completion с несовпадающими generation/sessionId/operationId игнорируется для state, но обязан освободить принадлежащие ему ресурсы. Тестировать также запоздалые source completions после retry с отдельным номером подписки.

Clear идемпотентно ставит closed и инвалидирует state/публикации, отменяет observers/control work, посылает сигнал операции. Закрытие runtime и worker происходит в гарантированной фоновой cleanup-области после join/quiescence, даже если viewModelScope уже отменён. Main не ждёт поток/IO через join/runBlocking; собственная cleanup lifetime завершается после освобождения и не остаётся process job без владельца. Worker/jobs/dispatcher принадлежат coordinator, закрываются ровно один раз; глобальные хранилища — нет. При clear старый снимок больше не нужен и не восстанавливается.

### 6. Ошибки и явный retry

EngineResult.Rejected публикует причину отказа и тот же accepted snapshot; Failed — operation error с последним snapshot. Исключение открытия/адаптера — source/operation error, не NoMatch/победа. CancellationException не переводится в Failed/каталог пуст. Не вводить автоматический повтор команд по таймеру.

Для Failed хранится точная команда/заголовок/операция. Retry возможен только для актуального контекста без нового принятого хода и повторяет её, не человеческий ход перед упавшим AI. Сохранять commandId при повторной доставке точной команды; AlreadyApplied не воспроизводит события/начисления или повторный AI latch. После Start-failure закрыть неуспешный runtime, retry создаёт новый engine с теми же захваченными settings и единственным успешным первым ходом. Ошибка не создаёт готовую пустую сессию.

Latch MakeAiMove блокирует повторное автоматическое назначение, но не явный retry сохранённой Failed AI-команды: он повторяет тот же commandId/expectedRevision и получает новую идентичность попытки доставки для отсечения старых completions.

Settings/Scores наблюдаются в отдельных supervised subscriptions: Loading/Ready/Error с номером попытки. Ошибка одной не отменяет игру и не выдаёт defaults/seed-only успех; Retry перезапускает только нужный collector, запоздалый ответ прежней попытки не применяется. Ошибка Scores не запрещает Start, ошибка Settings запрещает только новый Start, а не ходы существующей партии. Setters настроек, qualifies/save рекордов не вызываются на этапе 10; это проверяется recording fakes.

### 7. Запрос выхода как безопасная заготовка этапа 13

RequestExit сохраняет target и блокирует admission новых игровых действий, но не отправляет Finish/Surrender/Abandon и не вызывает qualifies/save. Повторные запросы coalesce: первый target сохраняется до CancelExit, дополнительных AI-ходов нет.

Если идёт Start/Submit/AI, дождаться текущей операции. Если принятый Submit привёл к уже ожидающему AppTurn, завершить один положенный AI-ответ и только потом exitRequest=Ready. Если команда отклонена — Ready на стабильном текущем снимке. При ошибке AI остаются error + Waiting; явный retry завершает этот AI, отмена запроса возвращает доступный прежний error-сценарий, а не выдаёт мнимое завершение хода. Уже открытый Ready gate не допускает дальнейшего прогресса игры.

В случае победы/Finished после ожидаемого AI сохранить оба факта: business snapshot и target exit. Здесь не решается, какой визуальный диалог приоритетен; renderer этапа 13 построит один согласованный сценарий. CancelExit снимает только запрос, сохраняя AwaitingChoice/AwaitingFinishOrContinue/Finished как вернул движок, а не принудительно HumanTurn. Нет запроса имени/проверки TOP 10/закрытия Activity и полноценного Back router.

### 8. ViewModel и проверка lifecycle

Тонкая GameViewModel владеет единственным coordinator, expose state/events и вызывает nonblocking close в onCleared. Рекомендуемый scope — activity-level ViewModelStore для будущих трёх экранов, без отдельной партии на destination. Factory использует applicationContext и явные зависимости, не Activity. Не принимать SavedStateHandle и не писать GameSession в saved instance state. Повторная подписка/пересоздание host не запускает Start.

Добавить явный lifecycle-viewmodel-ktx 2.9.4 (уже разрешённый baseline), минимальную тестовую поддержку ActivityScenario; Coroutines 1.10.2/SDK и остальной стек сохраняются. Платформенная [ViewModel](https://developer.android.com/topic/libraries/architecture/viewmodel) сохраняет владельца при configuration recreation; [lifecycle scopes](https://developer.android.com/topic/libraries/architecture/coroutines) задают границы coroutine work. Эти механизмы не используются для восстановления после нового процесса.

Unit-тесты coordinator: управляемые dispatchers/worker/fake repos + маленький реальный in-memory GameEngine, без SQLite и sleep. Проверить двойной Start/submit/IME до и после delayed completion, повтор точного commandId, stale input/choice, режимы, неизменность config, AI-only retry, обе фазы после победы, запрос выхода, отмену, source failures/retry, stale result при release/new generation и ровно одно закрытие runtime.

Android-тесты: production runtime на настоящем asset вне Main, открытие/первый ход/закрытие/отмена; проверки чтения на Main не ослаблять. Для ActivityScenario.recreate — маленький test-only host без Compose в debug source set и debug manifest (не MainActivity и не release UI), получает ViewModel через ViewModelProvider. Recreate сохраняет тот же coordinator/snapshot/число Start, finish очищает, независимый новый host/ViewModelStore имеет Menu/session=null. Отдельно проверить ViewModelStore.clear во время управляемого worker и фоновый cleanup; не изображать его продолжением старого процесса. Game-core:test остаётся независимым.

Документация app/README.md описывает API/gates/tokens, владение/отмену, ошибки/retry, границы будущих этапов и реально выполненные проверки. Никаких новых игровых экранов/preview или навигационных зависимостей здесь нет.

## Risks / Trade-offs

- [Старое событие исполняется на следующем ходе] → captured input context и one-use actionToken, не простая очередь всех Submit.
- [Потерян Applied после commit] → owned worker/completion protocol, без post-commit cancellation check; при release старую generation можно отбросить.
- [onCleared отменил cleanup] → отдельная гарантированная worker cleanup lifetime с quiescence и конечным shutdown, Main не блокируется.
- [ViewModel скрыто восстанавливает сессию] → отсутствие SavedStateHandle/serializer/session singleton, тест нового store без history/draft.
- [Этап расползается на интерфейс] → raw engine phases/candidates и exit intent без rank policy, UI, eligibility/сохранения.

## Migration Plan

Новая логическая композиция не меняет persisted formats; DB/DataStore/catalog migration нет. MainActivity остаётся прежней. Подключение к настоящим экранам производится последующими изменениями. Откат убирает app/session и минимальные зависимости/тестовый host, не удаляет пользовательские файлы. Изменение не сохраняет незавершённую партию ни при обновлении, ни при откате.

Открытых продуктовых вопросов, меняющих объём этапа 10, нет. Детальные имена внутренних типов допустимо уточнить при реализации в рамках описанных границ.
