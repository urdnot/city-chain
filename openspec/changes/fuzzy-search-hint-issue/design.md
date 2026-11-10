# Design

## Context

Объём и приоритет новых решений — proposal.md. Контракты — specs/game-screen-input/spec.md и specs/menu-and-scores-interaction/spec.md.

Проверенное состояние:

- CityNameResolver.resolve(input) делает глобальный Exact, затем findSimilar по всему каталогу, collapse по cityId и take(5). Поэтому фильтрация только готового hint или пяти результатов уже поздняя: правильное имя может быть вытеснено неправильными.
- CatalogName имеет firstSymbol и playedName. InMemoryPlayerCitiesLookup хранит подготовленные имена, включая алиасы, и вычисляет Levenshtein для всего prepared. AndroidPlayerCitiesLookup делегирует тому же lookup внутри bundle.read. SQL для человеческого fuzzy-поиска на каждый ход не вызывается.
- PlayerMoveValidator уже получает ValidationContext с session.requiredFirstLetter, но не передаёт её resolver. GameEngine использует готовый validator; алгоритмы AI, начисление и подтверждение отделены от поиска.
- GameScreen строит LazyColumn по всем session.history.moves с подписями автора и scrollToItem(history.lastIndex). Функция moveText уже сохраняет playedName/letterRange.
- AppSessionState связывает canChangeDifficulty с canStart, а canStart требует SettingsChange.Idle. displayedSettings показывает Saving.target, но после ошибки возвращается к source. GameCoordinator.writeSettings допускает только одну выбранную настройку за раз и Start захватывает SourceState.Ready, не локальное намерение.
- MenuScreen в исходниках не удаляет стрелки при Saving: он отключает их и добавляет текст «Сохранение настроек…» в ту же Column, сдвигая кнопки. Поэтому исправление затрагивает gates/компоновку и источник выбора, а не только замену Composable-ветки.
- SettingsRepository уже имеет suspend setters над DataStore.edit; менять формат/реализацию репозитория для FIFO writer не требуется. ViewModel сохраняет coordinator при recreation, worker предназначен для синхронного движка/каталога.
- Main specs ещё не опубликованы. Новое требование заменяет confirmed-only Start/блокировку Saving из этапа 11 и полную подписанную историю из этапа 12. Их исторические artifacts остаются неизменными; app README и несовместимые ожидания тестов обновляются при apply.

## Goals / Non-Goals

**Goals:** исправить три наблюдаемых поведения в существующих слоях; обеспечить полноту fuzzy-области, мгновенную реакцию на выбор и корректность очереди записи/Start/lifecycle.

**Non-Goals:** изменения правил ходов/повтора/победы/очков, AI/баланса/rank-формулы, метрики/порогов/лимита поиска, БД/индексов/asset, настроек рекордов, общего плана, этапов выхода/оформления и оптимизация трёхсекундного запуска. Search API/context plumbing меняется только для требуемого ограничения fuzzy. Новые сервисы, ViewModel, библиотеки и persistence-форматы не нужны.

## Decisions

### 1. Ограничивать fuzzy на уровне подготовленных имён

Добавить optional requiredFirstLetter: Char? = null в resolver.resolve и lookup.findSimilar. PlayerMoveValidator передаёт session.requiredFirstLetter; никаких изменений оценивания eligibility/Confirm/engine transition/AI. Exact выполняется прежним findExact без ограничения. Вызовы resolver без контекста (например существующий benchmark) сохраняют поведение за счёт default null.

InMemoryPlayerCitiesLookup подготавливает группы CatalogName по firstSymbol.letter либо эквивалентно отбирает их перед вычислением расстояния. findSimilar с буквой перебирает только эту группу; без буквы — прежний prepared. Порядок внутри группы сохраняется. Android adapter передаёт параметр в snapshot.lookup внутри прежнего bundle.read; все реализации/delegates/test doubles приводятся к новой сигнатуре, default не дублируется некорректно в Kotlin override. Не вводить fallback, молча игнорирующий ограничение в одной из реализаций.

Последовательность: global Exact → scoped findSimilar → прежний collapse → take(5) → прежняя Android rank policy. Ограничение по конкретному playedName идёт до collapse: алиас на требуемую букву не должен исчезнуть из-за более близкого канонического имени того же cityId на другую букву. Полный scoped API-список остаётся в choice; rank/tie policy не меняется. AlreadyUsed не отфильтровывается новым механизмом: это самостоятельная прежняя проверка движка.

Альтернативы: фильтрация в CandidatePolicy/Composable после take(5) теряет правильные ответы; scope по первой букве ошибочного input не выражает требование; обход из UI напрямую в SQLite нарушает владение каталогом. Изменение optional search-параметра — минимальная передача контекста, без переписывания GameEngine/AI.

### 2. Двухстрочная проекция истории

UI берёт history.takeLast(2), не обрезая GameSession/history/used IDs. Порядок старый→новый. Рендерится только moveText(move); подписи автора удаляются из видимого текста. Автор остаётся в модели, доступная метка при необходимости не должна добавлять видимую строку.

Устойчивый ключ и testTag опираются на глобальный индекс хода (history.size - visible.size + localIndex) и sessionId. scrollToItem использует индекс видимой проекции, а не исходный history.lastIndex; можно убрать автоскролл, если обе строки гарантированно помещены, но нельзя обращаться к несуществующему индексу. Старые строки не должны оставаться доступными прокруткой. Score/letterRange и условие нового принятого хода прежние. Альтернатива удаления истории у движка нарушила бы повтор и score.

### 3. Разделить выбранные и прочитанные настройки

В AppSessionState добавить selectedSettings и selectionVersion — текущий RAM-выбор, принадлежащий coordinator. SourceState.settings остаётся результатом чтения, а состояние persistence содержит pending/latest error и версии. selectedSettings инициализируется первым успешным чтением; до этого Loading/Error блокирует initial Start/выбор без выдуманных defaults.

После локального изменения выбранное значение становится authoritative для меню/нового Start и не перетирается последующими Flow emissions старых записей. Пока пользователь ещё ничего не менял, успешные чтения могут обновлять начальный выбор. После локального выбора источник остаётся наблюдаемым, но его прежние значения/ошибка чтения не уничтожают доступный RAM-выбор. Новый owner заново инициализируется фактически сохранёнными настройками. Никакой записи выбранной партии в SavedStateHandle/DataStore нет.

Gates разделить: canStart/canChangeDifficulty требуют актуального Menu, локально готового выбора и прежних engine/session ограничений; Saving/ошибка записи не входят в них. Крайние стрелки вычисляются по selectedSettings; Russian остаётся единственным языком. После принятого Start engine busy/session по-прежнему блокируют новые меню-действия. Start фиксирует selectedSettings при приёме, retry неуспешного Start сохраняет тот же captured config; уже начатую партию изменения persistence не перенастраивают.

### 4. Стабильный контекст меню для быстрых событий

Существующий actionToken инвалидируется на каждое publish. Если оставить его единственным admission token стрелок/Start, два реальных клика до recomposition будут ошибочно считаться устаревшими, а немедленный Start после стрелки может потеряться.

Использовать отдельный MenuContext, стабильный на протяжении одного посещения Menu и не меняющийся от выбора/записи/Flow. Разные реальные нажатия стрелок применяются в actor по порядку к последнему selectedSettings, даже если callbacks созданы одним render. Навигация из Menu и принятый Start инвалидируют контекст; старые события от прежнего экрана/партии отвергаются. Защита от двойного Start сохраняется route/engine admission и потреблением контекста Start. Игровой InputContext, поколения, command IDs и retry-протокол остаются прежними.

Это изменение UI-событий внутри прежней архитектуры, без второго event processor в Composable. Альтернатива менять actionToken на глобально стабильный нарушила бы защиту игрового ввода; debounce скрывал бы правильные быстрые переключения.

### 5. Один FIFO writer вне control actor и engine worker

Каждое принятое переключение: обновить selectedSettings/selectionVersion в actor и положить immutable write intent(version, target) в очередь владельца. Один coroutine-consumer последовательно await-ит SettingsRepository.setDifficulty, не удерживая control actor/его message processing и не занимая FIFO GameWorker. Никаких параллельных setter jobs, отмены текущего edit ради нового выбора или latest-completion-wins.

Для Medium→Hard→Expert writer вызывает setters в этом порядке. Выбрано не сливать промежуточные изменения: объём из четырёх значений мал, строгий FIFO проще проверить и полностью выражает порядок принятых событий. Start/навигация не ждут drain и не отменяют writer; он может закончить сохранение во время партии. Completion содержит version; только результат, относящийся к актуальному выбранному состоянию, меняет его persistence status. Старые успехи/ошибки не снимают pending/error нового выбора и не меняют selected/config.

При обычной ошибке writer сообщает failure и продолжает следующие intents. Неуспешный старый Medium не препятствует записи нового Hard. Если последний выбранный Expert не сохранён, показать ненавязчивую ошибку и «Повторить сохранение» рядом с постоянно видимым селектором; Start и разрешённые стрелки доступны. Retry принимается только для актуальной error/version и ставит текущий selectedSettings в конец очереди с новой версией. Старый Retry не сохраняет старый target. Не делать автоматического отката и не использовать прежнее «Отменить изменение» как скрытый сброс: обработчик/кнопку этой ветки убрать либо заменить действием только скрытия сообщения, без изменения выбора и без ложного статуса сохранено; выбранный вариант здесь — оставить только Retry.

Cancellation владельца останавливает writer и дальнейшие публикации; уже завершённый commit не откатывается, недописанные intents не объявляются durable. Operation cancellation при живом владельце рассматривается как ошибка конкретного intent, не успех. Закрытие Activity не ждёт DataStore. Гарантия последнего значения относится к успешно завершённой очереди живого владельца, не к принудительному закрытию процесса посередине.

### 6. UI не переключается на Saving

MenuScreen всегда рендерит те же ArrowSelector/Start/Scores. Значение берётся из selectedSettings; убрать строку Saving из Column, меняющую расположение контролов. Фоновая запись — внутренние metadata, не самостоятельный экран. Initial read loading/error остаётся отдельным прежним случаем.

Ошибка persistence не удаляет/заменяет/сбрасывает выбор: отдельное сообщение с Retry. При проверке быстрой серии требуется сохранять положение/видимость контролов, а не только наличие слова «Эксперт» в дереве семантики. IO/coroutine запуск не переносится в UI/LaunchedEffect. Оформление остальных экранов не меняется.

### 7. Приёмка по трём направлениям

Core search tests: requiredFirstLetter берётся из session, неверная первая буква опечатки не задаёт scope; другой первый символ с большим rank/меньшей distance исключён, подходящее имя за прежними пятью не теряется; canonical/alias с разными буквами, пустая группа, global null и global Exact wrong-letter прежние. Distance/пороги/лимит/Confirm и AI регрессии сохраняются.

Coordinator tests с управляемым scheduler и suspend writer: удержать Medium, принять Hard/Expert без промежуточного render, enqueue Start, доказать открытие Expert runtime до release writer. Проверить строго один setter in-flight, FIFO, три успешных commits и свежий owner читает Expert; старые emissions, старая ошибка/Retry, ошибка последнего выбора, независимость source error и конфигурации игры. Повторные реальные клики сохраняются, устаревший menu context/двойной Start отсекаются. Recreate не создаёт новых writer/намерений.

Compose/Android: стрелки и их bounds сохраняются в сохранении/ошибке; быстрое вправо-вправо-влево, Start сразу после выбора, ошибка без сброса, действующий Retry. История 0/1/2/много ходов, отсутствие префиксов/старых строк, глобальные ключи, скрытый used-city повтор и неизменные очки/letterRange. Реальные DataStore в изолированном файле для reopen и API 24 smoke всего пути; не менять пользовательские настройки/рекорды ради теста.

Общая проверка при apply: coreOnly :game-core:test, app unit/connectedDebugAndroidTest на API 24, lintDebug, assembleDebug/Release; зафиксировать команды/среду/результаты/skip в README. Тесты старых этапов меняются только в ожиданиях, прямо заменённых новыми требованиями. Автоизмерение производительности/оптимизация старта не добавляются.

## Risks / Trade-offs

- [После фильтрации пяти кандидатов теряется нужный город] → scope в lookup до distance/collapse/лимита, отдельная регрессия и алиасный тест.
- [Поздний commit возвращает старую сложность] → независимый selectedSettings и versioned results, FIFO writer.
- [Быстрые клики/Start пропадают из-за actionToken] → отдельный стабильный menu context, игровой token не меняется.
- [Ошибка старой записи затирает новый выбор] → version-scoped error/retry, продолжение очереди без rollback.
- [Из UI удалены ходы, необходимые правилам] → только takeLast(2) проекция, model history/used IDs неизменны.
- [Новые требования расходятся с завершёнными changes] → приоритет текущего запроса обозначен; прежние specs остаются историей, несовместимые тесты и текущий README обновляются явно.

## Migration Plan

Форматы и данные не меняются. При apply расширяется optional search scope и адаптеры, добавляется RAM selection/очередь у прежнего owner и меняется проекция UI. Откат возвращает прежние search/menu/history реализации без удаления DataStore или SQLite. Ни publish/archive других changes, ни переписывание общего плана не требуются для подготовки этого change. Здесь создаются только planning artifacts.
