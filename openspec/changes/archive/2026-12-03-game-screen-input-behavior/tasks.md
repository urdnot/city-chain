# Tasks

Только этап 12. Реализация — после отдельного apply. Canonical checklist здесь; proposal/design/specs/tasks точно зеркалируются в codex-artifacts/stage_12, после каждой отметки синхронизировать tasks.md. Не менять core/resolver, каталог/schema, storage настроек/рекордов, общий план и прежние planning artifacts. Не реализовывать выход, запись рекорда, решения Continue/Finish и визуальную доводку следующих этапов.

## 1. Чтение rank и политика кандидатов

- [x] 1.1 Добавить read-only gameplay/rank метод GameRuntime и production adapter над тем же bundle.gameplayLookup с worker-only чтением, cancellation и проверками полноты/языка; расширить runtime fixtures явными данными без default rank. Android-тестами проверить чтение настоящего asset, Main guard, missing data, отмену/cleanup при активном read; документировать ownership/порт в app/README.md.
- [x] 1.2 Добавить выбор кандидата одним проходом по полному исходному списку: максимум familiarityRank, при равенстве первый, без eligibility filter/fallback/перестановки списка. Unit-тестами отдельно для Exact/Fuzzy проверить максимум не первым, равные максимумы, недопустимого лидера и missing rank; описать политику и отличие от порядка resolver в README.

## 2. Координатор ввода и presentation pipeline

- [x] 2.1 Добавить RAM GamePresentation/технические шаги и чтение rank после публикации committed choice; Exact омонимы подтверждать один раз через API движка, Fuzzy оставлять подсказкой. Unit-тестами проверить один Submit/AutoConfirm/AI, AlreadyApplied, отказ лидера без fallback, ошибки/retry именно rank либо Confirm, stale completions и сохранность snapshot при post-choice read error; документировать шаги/идентичности и retry в README.
- [x] 2.2 Реализовать контекстный hint tap, ручную правку/очистку и корректный CancelChoice до новой отправки; сохранять последние правки во время отмены, не ставить Submit в очередь. Unit-тестами проверить подстановку playedName без принятия, отдельную отправку, повтор неизменённой опечатки, отмену её зафиксированного продолжения при правке, clear, stale tap/token, failure/retry CancelChoice и нулевые очки/AI до принятия; описать протокол в README.
- [x] 2.3 Добавить типизированные сообщения, точные три текста, очистку draft после принятия и разделение rejection/technical error/cancellation; сохранить один Human→AI и точный AI-only retry. Unit-тестами проверить NoMatch, пустоту/недопустимое имя/длину, букву/повтор, точный алиас, однократное поощрение при Applied/AlreadyApplied, button/IME duplicate, failed AI и terminal/decision gates без автоматических Finish/Continue/save; документировать сообщения и границы этапа в README.

## 3. Функциональный GameScreen

- [x] 3.1 Подключить stateless GameScreen вместо заглушки: LazyColumn принятой истории с автором/playedName/исходной letterRange, Long-счёт и сообщения. Compose-тестами проверить порядок/прокрутку принятых ходов, алиас с пропускаемой конечной буквой, подсветку именно переданного диапазона, отсутствие новых строк/очков от hints/errors и read-only terminal-фазы; описать состав экрана в README.
- [x] 3.2 Добавить clearable single-line ввод, отправку справа и IME Done через один актуальный контекст, кликабельную подсказку и доступные имена/disabled gates. Compose/Activity-тестами проверить текст→hint→tap→отдельная отправка, ручную правку/clear, двойную отправку и запрет ввода на рабочих шагах/AI; на API 24 проверить доступность поля/кнопки над IME и сохранность счёта при её скрытии, документировать управление без визуальных порогов этапа 15.
- [x] 3.3 Заменить временный default Back Game на безопасную границу: IME сначала скрывается, без IME партия/маршрут остаются; не добавлять активные стрелку/крестик/Finish/Surrender/save до реального exit-flow. Android-тестами проверить последовательные Back, отсутствие release/закрытия Activity/записи рекорда и регрессию прежних Menu/Scores действий; явно описать временное ограничение в README.

## 4. Lifecycle и настоящая партия

- [x] 4.1 Через существующий debug MenuTestHost проверить Activity recreation при hint/rank/CancelChoice/AI и поздние результаты после clear: тот же владелец/draft/message/snapshot, ни одного повторного Submit/Confirm/AI, cleanup один раз. Проверить свежего владельца без партии и отсутствие новых test screens/Activity-ссылок в release; записать реальные результаты/среду в README.
- [x] 4.2 Выполнить Android smoke MainActivity с production factory/текущим SQLite: Start→валидный человеческий город→следующий AI, сверить историю/score с snapshot; реальный fuzzy-сценарий строить по проверенному результату поиска, а не предположению о произвольной опечатке. Не менять production random, preferences, рекорды или asset ради fixture; документировать воспроизводимый способ проверки и ограничения в README.

## 5. Интеграционная приёмка

- [x] 5.1 Выполнить :app:testDebugUnitTest :app:connectedDebugAndroidTest на API 24, :app:lintDebug :app:assembleDebug :app:assembleRelease и отдельно -PcoreOnly=true :game-core:test. Записать реальные команды/версии/результаты/skip; проверить scope diff, неизменность core/catalog/storage/предыдущих planning artifacts, byte equality canonical комплекта со stage_12; завершить openspec validate game-screen-input-behavior --strict и git diff --check. Незавершённые проверки не отмечать успешными.
