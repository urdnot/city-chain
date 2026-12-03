# Tasks

Только city-history-carousel-small-corrections-of-ui. Начать реализацию отдельным apply. Незакоммиченные файлы fuzzy-search-hint-issue — baseline, их не откатывать; прежние planning artifacts и общий план не переписывать. Core/AI/score/search/rank/settings/storage/asset не менять. UI-скаляры прокрутки не являются сохранением партии.

## 1. Полная история в двухстрочном окне

- [x] 1.1 Заменить takeLast(2) полным принятым history в LazyColumn с ограниченным viewport на два города, глобальными ключами/playedName/letterRange и без подписей автора. Compose-тестами проверить 0/1/2/много ходов, прокрутку к первому/промежуточным/последнему, размер окна, длинное имя/крупный шрифт и неизменные score/used IDs; заменить ожидания недоступности старых rows, документировать окно и полный источник в app/README.md.
- [x] 1.2 Привязать автопрокрутку к новому принятому Human/AI move, сохранив ручную позицию/last-seen identity той же session при recreation. Compose/Activity-тестами проверить ручной просмотр→Human append→AI append, быстрые append, отсутствие сброса на hint/tap/error/draft/recomposition, recreation без append и независимость новой партии; документировать правила автопрокрутки и UI-only restoration в README.

## 2. Клавиатура и gates ввода

- [x] 2.1 Сохранить стабильный focus target/input connection TextField при hint/Submit/IME и busy, отделив enabled-фокус от canEdit/canSubmit; не принимать запрещённые proposed edits и не ослаблять gates coordinator. Добавить доступное объяснение временного запрета. Compose/integration тестами проверить блокировку реальных effects в busy/terminal, отсутствие повторного Submit/AI, подстановку hint без Confirm и прежнюю очистку после принятия; обновить несовместимые disabled-field assertions и описать контракт в README.
- [x] 2.2 Проверить и при необходимости добавить одноразовое удержание focus для уже открытой IME на hint/кнопке/onDone без hide/clearFocus и без show по completion. Android-тестами на API 24 с удержанными CancelChoice/rank/AI проверить focus/insets во время и после действия, отсутствие промежуточного скрытия, Back посреди операции без повторного открытия, действие при заранее скрытой IME и отсутствие автоматического открытия в новой партии. Записать фактическую среду/поведение в README, восстановить временные keyboard-настройки теста.

## 3. Интеграционная приёмка

- [x] 3.1 Выполнить :app:testDebugUnitTest :app:connectedDebugAndroidTest на API 24, :app:lintDebug :app:assembleDebug :app:assembleRelease и отдельно -PcoreOnly=true :game-core:test. Проверить регрессии scoped fuzzy, мгновенного выбора сложности/Start и Menu/Scores Back; записать реальные команды/результаты/штатные skip в README. Сверить область изменений с исходным незакоммиченным baseline, не изменяя бизнес-логику/данные/прежние artifacts; завершить openspec validate city-history-carousel-small-corrections-of-ui --strict и git diff --check. Незапущенные проверки не считать успешными.
