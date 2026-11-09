# Design

## Context

Мотивация — proposal.md; требования — specs/game-screen-input/spec.md. Исследован production код, а не только старые planning artifacts:

- MainActivity уже владеет одной Activity-scoped GameViewModel, собирает state с STARTED и вызывает AppRoot. Menu/Scores функциональны; Game в SessionScreens.kt — read-only заглушка.
- GameCoordinator сериализует события, содержит черновик/inputContext, Submit/Confirm/CancelChoice, один automatic AI latch, точный retry и nonblocking cleanup. completed сейчас публикует snapshot/problem, но не UI-сообщения; changeDraft сам не отменяет engine AwaitingChoice. Эти две области нужно расширить.
- GameEngine принимает одиночный точный результат сразу. Множественный Exact и любой Fuzzy создают GameChoice(matchKind, candidates, token). Confirm проверяет выбранный cityId заново; CancelChoice переводит AwaitingChoice→HumanTurn без хода. Rejected Confirm оставляет pending choice и прежнюю ревизию. Буква/повтор уже закодированы в CandidateEligibility, но окончательное решение принадлежит движку.
- ValidatedCandidate даёт cityId/playedName/letterRange, но не rank. GameRuntime пока имеет только config/execute/close. AndroidCatalogBundle уже предоставляет gameplayLookup; AndroidCityGameplayLookup.find читает snapshot внутри owner.read, который сохраняет worker/main-thread/cancellation guards. CityGameplayData проверяет конечный rank в [0,1]. City менять не требуется.
- EngineResult.Applied содержит MoveAccepted и другие events; AlreadyApplied содержит snapshot без events. GameSession.history/humanScore и Move.playedName/letterRange — готовые авторитетные данные.
- Resolver ограничивает ввод 100 UTF-16 code units и даёт до пяти fuzzy-кандидатов в собственном порядке. План требует выбрать максимум из уже полученного списка, а не искать дополнительные города или менять metric/лимиты.
- Есть unit fixtures реального маленького движка, controlled worker/scheduler и Android debug MenuTestHost с production Activity wiring. Compose, UI-tests, Coroutines и lifecycle уже подключены; minSdk 24. Опубликованных main specs пока нет.

## Goals / Non-Goals

**Goals:** отделить игровую presentation-политику Android от ядра; связать обычные ходы, однозначный выбор и hint с неизменённым command protocol; сохранить владельца, последовательность, retry и cleanup этапов 10–11.

**Non-Goals:** resolver/валидация/core, новое хранилище, balance/rank пересчёт, asset/schema, settings/scores logic, игровой nav/exit/save dialog, UI продолжения/завершения, визуальные макеты и высотные пороги этапа 15. Обычный цикл работает до принятой движком terminal/decision-фазы; UI этой фазы не делает автоматический Continue/Finish. Общий план и предыдущие planning artifacts не меняются.

## Decisions

### 1. Дополнительное presentation-состояние у прежнего владельца

Дополнить AppSessionState небольшим GamePresentation: типизированное сообщение, текущая подсказка и технический шаг (Idle/Ranking/AutoConfirm/CancellingChoice с operation identity/error). Hint содержит cityId, playedName и контекст generation/sessionId/revision/draftVersion/ChoiceToken; это ссылка на полный pendingChoice, а не вторая партия. UI берёт историю/счёт/требуемую букву/бизнес-фазу исключительно из session. Для retry чтения rank нужен отдельный discriminator, не подделка EngineCommand.

Presentation остаётся в GameCoordinator/GameViewModel, не rememberSaveable/Activity field. Composable не инициирует Confirm, поиск, ранжирование или AI через LaunchedEffect. Общие gates учитывают технический шаг и бизнес-фазу; при Ranking/AutoConfirm/engine call ввод/очистка/отправка заблокированы. Во время технической отмены старого выбора допускаются дальнейшие правки черновика, но не Submit — сохраняется последний введённый текст без очереди игровых отправок.

Альтернатива — выполнять политику в GameScreen по наблюдаемому AwaitingChoice — дублировала бы Confirm после recreation и не позволила бы точно повторить rank read. Новый отдельный ViewModel/engine не нужен.

### 2. Read-only rank-порт на существующем runtime

Добавить метод GameRuntime для чтения CityGameplayData по candidate IDs текущего языка/каталога с OperationCancellation. Производственный адаптер использует собственный уже открытый bundle.gameplayLookup.find внутри bundle.read(cancellation signal), на прежнем FIFO GameWorker. Не передавать живой bundle в Compose/control actor и не обращаться к engine.snapshot на Main. Проверять полноту/соответствие cityId/language; missing/incompatible data — явная technical/catalog error, не rank=0 и не пропуск кандидата.

Fixtures runtime расширяются явными rank из своих игровых данных; нельзя давать интерфейсу default «всем 0», который скроет неполную интеграцию. Worker cleanup ждёт rank read так же, как execute, отмена при release/clear сигнализируется, поздние ответы отсекаются identity. Новых SQL/индексов/второго provider нет. Альтернативы: поле rank в City или запрос SQLite из UI нарушили бы готовую модель/владение и здесь не нужны.

Выбор — один проход по исходным candidates с заменой лидера только при строго большем Double rank. Сравнивать сохранённые значения без округления/epsilon; равенство сохраняет исходный index. Не фильтровать CandidateEligibility.Unavailable, не сортировать исходный список и не менять выбор в пользу менее известного допустимого города. Для Exact единичный результат проходит прежний прямой путь без дополнительного чтения rank.

### 3. Pipeline Submit→Choice→ранжирование

Принятый snapshot AwaitingChoice публикуется до отдельного rank read. Если этот read упал, choice/revision уже существуют и остаются видимы владельцу; retry повторяет read, а не первоначальный Submit. Это сохраняет commit движка даже при presentation error. Операция ранжирования связана с generation/choice token/draftVersion и отдельным attemptId; завершение прошлого read не открывает новый hint и не запускает Confirm.

После read:

| Результат | Продолжение |
| --- | --- |
| Exact с несколькими кандидатами | Один автоматический EngineCommand.Confirm для выбранного cityId и актуального token; UI не показывает список выбора |
| Fuzzy | Публикуется Hint и сообщение «Может это '{playedName}'?»; engine остаётся AwaitingChoice, хода и AI нет |
| Ошибка rank | Choice сохраняется; техническое сообщение и явный retry только rank |
| Отмена/неактуальное поколение | Не объявлять NoMatch/принятие; после clear не публиковать |

AutoConfirm получает новый commandId/текущую revision, а повтор его Failed — прежний header через engine retry. Защитный latch по generation/ChoiceToken не допускает автоматического второго Confirm при AlreadyApplied/recreation. При Rejected Confirm сообщение объясняет причину лидера, список/choice остаются до правки/новой отправки; не запускать loop выбора или fallback. Gate будущего requestExit не должен объявлять согласованную границу посередине запланированного auto-confirm→AI; это интеграционная граница существующего протокола, без добавления выхода на экран.

### 4. Правка, hint tap и повторная отправка

Добавить hint-tap событие с сохранённым контекстом, а не строковым callback без проверки. Оно выполняет тот же безопасный путь, что ручная правка: записывает playedName в draft, увеличивает draftVersion, удаляет hint/message и запускает один CancelChoice с действующим token, если engine ещё AwaitingChoice. Тап не вызывает Confirm/Submit и не закрепляет cityId для будущего хода. Отдельная отправка делает свежий поиск текста; если имя снова неоднозначно, применяется Exact rank policy.

Ручное редактирование/очистка действуют аналогично. Пока CancelChoice выполняется, следующие правки только обновляют RAM-текст; второго CancelChoice и отложенного Submit нет. После Applied/AlreadyApplied текущий snapshot HumanTurn открывает Submit с новым контекстом. При Failed сохраняются новый draft и старый engine choice; retry повторяет только CancelChoice. Устаревший hint tap/choice callback ничего не меняет. Полный список хранится в engine snapshot до корректной отмены, не обнуляется вручную.

Повторная отправка неизменённой опечатки из Fuzzy тоже проходит CancelChoice→новый Submit ровно один раз как одна принятая отправка с зафиксированными текстом/версией; иначе повтор кнопки случайно подтверждал бы старый hint. Если текст изменён до исполнения зафиксированного продолжения, продолжение инвалидируется и новый черновик не отправляется автоматически. При ошибке CancelChoice такой pipeline повторяет именно отмену, затем только ещё актуальное продолжение. Альтернатива Confirm первоначального fuzzy cityId на следующую кнопку отклонена: отдельная отправка должна проверять показанный ввод, а неизменённая опечатка остаётся опечаткой.

### 5. Принятие, AI и сообщения

Поощрение «Молодец!» публикуется по новому принятому Human move, не по ChoiceRequested/положительному поиску/росту revision. Для AlreadyApplied использовать ранее принятый snapshot и индекс новых history moves как контроль однократности, без второго mutable history. При принятии очистить draft/hint и оставить поощрение через обычный AI-ответ; при следующей правке/отправке старое сообщение снимается. Список поощрений пока из одной строки, отдельный RNG для текста не нужен и не должен потреблять AI RandomSource.

NoMatch отображается дословно «Сорри, нет такого города(». Предлагаемые отдельные функциональные строки: WrongFirstLetter — «Нужен город на '{expected}'», CityAlreadyUsed — «Этот город уже называли», пустое имя — «Введите название города», остальные InvalidName/InputTooLong — объяснение недопустимого имени/длины. Протокольные stale-события не перетирают сообщение актуального хода; технические Failed/Cancelled имеют свой статус и повтор, а не текст NoMatch.

После принятого Human move сохраняется прежний один MakeAiMove latch. Ошибка AI оставляет историю/очки/очищенный draft и блокирует новый ход; retry исполняет только AI. При Failed Submit/AutoConfirm — повтор того же command/header, не новая отправка с новым ID. Не ставить post-commit cancellation check, теряющий Applied. После Finished/AwaitingFinishOrContinue история и счёт остаются, message сообщает фазу, ввод выключен; выбор продолжить/закончить и запись остаются этапом 13.

### 6. Functional GameScreen и граница Back

Новый stateless GameScreen в app/ui принимает состояние/события. AppRoot заменяет только ветку Game. LazyColumn истории показывает автора и AnnotatedString(playedName) с выделением [startInclusive,endExclusive) из Move. UI не нормализует имя, не выбирает букву и не пересчитывает очки. Ключ строки — позиция хода в текущей sessionId. Прокрутка к новому последнему ходу инициируется только изменением принятой длины истории, не rank/ошибкой/рекомпозицией.

Далее Long humanScore, область типизированного сообщения (hint — доступный кликабельный элемент), single-line TextField с очисткой и кнопка отправки справа. IME action Done вызывает тот же обработчик с inputContext. Не применять 12-символьное ограничение имени рекорда к названию города: длину/пустоту проверяет прежнее ядро. Отклонённый текст остаётся для исправления.

Использовать простую нейтральную компоновку, bounded/weight LazyColumn, safeDrawing/ime padding и resize для Activity при необходимости. Поле/кнопка должны быть доступны при IME на API 24; конкретные пороги уменьшения отступов/скрытия счёта и визуальная доводка не добавляются в этот этап. Отображённые основные элементы сохраняют порядок; скрытие/размер не меняют бизнес-данные.

Прежний default Back Game-заглушки этапа 11 больше не подходит: глобальный план прямо запрещает молчаливо уничтожать партию вместо диалога. В этапе 12 без IME перехватить Game Back и оставить RAM-партию/маршрут; при IME предоставить её скрытие. Активные стрелка/крестик игры появятся только с реальным exit-flow этапа 13; сейчас не выводить действующие exit-контролы и не делать временный finish/release/requestExit, блокирующий игру без диалога. Это временная техническая граница, описываемая в README, не готовый сценарий сдачи. Menu/Scores Back/крестики остаются как в этапе 11. Принудительное внешнее закрытие процесса по-прежнему не сохраняет партию.

### 7. Проверки и готовность

Unit tests: маленький реальный engine плюс явные ranks/controlled worker. Отдельно Exact/Fuzzy: максимум не первым, равные максимумы, недопустимый лидер без fallback, missing rank/error/retry, snapshot commit до ошибки rank; API list order неизменён. Правки/clear/tap сохраняют очки, CancelChoice и delayed completion проверяются по token/version; повтор опечатки, stale tap и button/IME до/после completion не дают автоподтверждения. Проверить alias playedName/range, ошибки, единственное поощрение, Human→AI/retry и terminal gates.

Compose/Activity: строки истории/диапазон и Long, реальные enabled/semantics, тап подсказки и отдельная отправка, редактирование/clear, IME Done, доступность ввода при IME и безопасный Back, отсутствие exit/save UI. Recreate в hint/rank/cancel/AI сохраняет owner/состояние и однократность; новый store без партии. Использовать существующий debug MenuTestHost, test ports и отдельные fixtures, не release test screens.

На API 24 smoke MainActivity с production factory и неизменённым asset: Start→первый AI→валидный ответ человека→следующий AI; по фактическому первому городу подобрать ответ из test-side read-only каталога, не фиксировать RandomSource production и не менять данные. Детерминированные fuzzy/омонимы/ошибки покрыть fixtures и дополнить реальным fuzzy-сценарием, если выбранная опечатка действительно даёт Fuzzy (не предполагать, что любая 1–2 ошибки найдут исходный город). Не писать в пользовательские preferences/рекорды ради проверки.

Приёмка: app unit/connectedDebugAndroidTest на API 24, lintDebug/assembleDebug/Release, отдельный coreOnly :game-core:test, strict validate/diff check, неизменность asset/core/storage и зеркал planning artifacts. Реальные команды/версии/результаты/штатные skip — app/README.md. Новые performance benchmarks и screenshot goldens не нужны.

## Risks / Trade-offs

- [Rank read падает после engine commit] → сначала сохранить authoritative choice, retry только read; никакого повторного Submit.
- [Старый hint подтверждает другой ввод] → привязка token/version и serial CancelChoice, новый Submit только для актуального текста.
- [AutoConfirm повторяется от UI/lifecycle] → обработка в actor и latch, UI только отображает состояние.
- [UI обходит ошибку лидера] → ранжирование полного списка без eligibility filter, отказ остаётся ответом движка.
- [Этап превращается в завершение/визуальную доводку] → terminal read-only, безопасный временный Back guard, без exit/save/Continue UI и без адаптивных порогов.

## Migration Plan

Постоянные форматы не меняются. Apply расширяет runtime/session, подключает GameScreen вместо заглушки; menu/scores wiring остаётся прежним. Откат возвращает Game-заглушку и её подключение без удаления preferences/records. Canonical документы зеркалируются в codex-artifacts/stage_12. Реализация начинается только отдельным запросом apply; новых сохраняемых данных партии нет.
