# Tasks

Только этап 10. Реализация начинается после отдельного запроса apply. Canonical checklist здесь, точные копии proposal/design/specs/tasks — codex-artifacts/stage_10; после каждой отметки синхронизировать копию tasks.md. Не менять общий план, код/данные этапов 0–9, MainActivity и пользовательский UI. Отдельный debug test host разрешён только для lifecycle-проверок и не входит в release.

## 1. Состояние и read-only источники

- [x] 1.1 Добавить app/session состояние трёх route-значений, authoritative GameSession snapshot, draft/context tokens, операции и pending exit; внедряемые runtime/repository/ID/random/test-dispatcher границы. Unit-тестами проверить initial Menu без партии, derived gates всех фаз и отсутствие независимо изменяемой истории/очков; документировать контракт событий/состояния и границы этапов в app/README.md.
- [x] 1.2 Подключить наблюдение готовых settings/highScores repository с независимыми Loading/Ready/Error и явным retry. Recording fakes/управляемым scheduler проверить ошибки обоих источников, позднюю прежнюю подписку, сохранность текущей партии, блокировку нового Start при settings error и нулевые вызовы setters/qualifies/save; документировать read-only композицию и retry.

## 2. Доставка команд и игровой цикл

- [x] 2.1 Реализовать последовательный control reducer и фоновое выполнение с одним in-flight game call: Start фиксирует Ready settings, создаёт один engine и публикует готовую игру только после первого AI-города. Unit-тестами на маленьком реальном движке/контролируемом runtime проверить четыре режима, double Start, сохранность config при изменении settings, start failure/retry и отсутствие блокировки control loop; описать admission и captured settings в README.
- [x] 2.2 Реализовать Submit/Confirm/CancelChoice/Continue/Finish через текущий EngineCommand protocol, одноразовые action/input tokens и один automatic AI latch. Unit-тестами проверить button/IME duplicate до/после completion, stale context/choice, AlreadyApplied, полный pending choice без автоподтверждения, Human→AI ровно один раз, Continue без второго AI, победу/Finished gates и отсутствие повторного начисления; документировать протокол и сохранённые бизнес-фазы без UI/rank policy.

## 3. Ошибки, актуальность и запрос выхода

- [x] 3.1 Реализовать Failed/Rejected/cancellation и точный explicit retry, generation/operation fencing, release/clear и гарантированное закрытие ресурсов после quiescence без ожидания на Main. Управляемыми unit-тестами проверить AI-only retry, потерю актуальности до публикации committed-результата, late completion старой сессии после новой, отмену при создании/ходе, clear при уже отменённом control scope, отсутствие ложного post-commit failure и ровно одно завершение runtime/worker. Документировать ownership/cancellation/cleanup.
- [x] 3.2 Добавить RequestExit(Menu/CloseApp), coalescing и Waiting/Ready gate после текущего/уже ожидающего AI, CancelExit без изменения snapshot/бизнес-фазы. Unit-тестами проверить обе цели, повторные запросы, ожидание Start/Submit→AI, failed AI с retry, победу/Finished после AI и возврат к прежней фазе при отмене; подтвердить ноль Finish/Surrender/Abandon/qualifies/save/Activity-close side effects от самого запроса. Описать границу протокола этапа 13, без реализации диалогов.

## 4. Android runtime и ViewModel

- [x] 4.1 Добавить production GameRuntimeFactory/adapter над готовым AndroidCatalogProvider, CancellationSignal и worker-only open/execute/close с собственным bundle. Android-тестами реального asset на API 24 проверить первый ход вне Main, сохранение main-thread guard, сигнал отмены, закрытие после завершения чтения и cleanup failed open; сверить неизменность каталога/хранилищ. Документировать factory и владение, не менять существующий catalog API.
- [x] 4.2 Добавить тонкую GameViewModel/factory с явным lifecycle-viewmodel-ktx 2.9.4 и минимальным test-only Activity host/manifest. ActivityScenario.recreate/ViewModelStore тестами проверить тот же coordinator/snapshot без повторного Start, finish/clear во время управляемой операции с nonblocking cleanup и независимый новый store с Menu/session=null/пустым draft при доступных настройках/рекордах. Подтвердить отсутствие SavedStateHandle/session persistence и test host в release; документировать lifecycle/API без подключения MainActivity.

## 5. Интеграционная приёмка

- [x] 5.1 Выполнить :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease и :app:connectedDebugAndroidTest на API 24; отдельно -PcoreOnly=true :game-core:test. Записать реальные команды/версии/среду/результаты в README, проверить область diff и отсутствие UI/DB/catalog/core изменений, совпадение canonical комплекта со stage_10. Завершить openspec validate coordinate-in-memory-game-session --strict и git diff --check; незапущенные проверки не считать успешными.
