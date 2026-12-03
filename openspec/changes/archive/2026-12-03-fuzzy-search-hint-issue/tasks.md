# Tasks

Только исправления fuzzy-search-hint-issue; код создаётся отдельным apply. Предыдущие planning artifacts/общий план не переписываются. Несовместимые ожидания confirmed-only Start и полной истории в действующих тестах обновляются явно. Правила ходов/очков/AI, метрика/пороги/rank-политика, каталог/schema и storage-форматы остаются прежними.

## 1. Область нечёткого поиска

- [x] 1.1 Добавить optional requiredFirstLetter в search API/resolver, передать его из существующего validation context и отбирать CatalogName по firstSymbol до distance/collapse/лимита; обновить in-memory lookup, Android adapter и test doubles без изменения GameEngine/AI. Core/Android-тестами проверить неправильную букву с лучшим distance/rank, допустимое имя за прежними пятью, alias/canonical с разными буквами, пустую группу, ошибку первой буквы input, global null и прежний global Exact/WrongFirstLetter; описать scope/совместимость в README.

## 2. Видимая история

- [x] 2.1 Перевести GameScreen на последние два принятых playedName без видимых подписей автора, сохранив исходную letterRange и глобальные keys/индексы; исправить scroll-индексы для проекции. Compose/integration тестами проверить 0/1/2/много ходов, отсутствие старых строк даже при прокрутке, смену окна после Human/AI, неизменность окна при hint/error, полный used ID повтор скрытого города и прежний score; документировать двухстрочную проекцию в README.

## 3. Выбор сложности и фоновая запись

- [x] 3.1 Разделить selectedSettings/selectionVersion и наблюдаемый источник; перевести gates/Start на актуальный локальный выбор. Добавить стабильный menu context, позволяющий последовательные arrow/Start события до recomposition без ослабления защиты игрового InputContext. Unit-тестами проверить быстрое вправо-вправо-влево и три вправо, края/Russian, immediate Start при удержанной записи, старый source emission, stale menu context/двойной Start и неизменность config партии; описать новые контракты в README.
- [x] 3.2 Добавить один FIFO coroutine writer у прежнего coordinator над SettingsRepository; не блокировать actor/engine worker, сопоставлять success/error по версии, продолжать более новые intents после ошибки, retry только актуального выбора без rollback. Управляемыми unit-тестами проверить один setter in-flight, точный порядок Medium→Hard→Expert, поздние старые успех/ошибку/Retry, failure последнего выбора и Start при ней, cancellation/close без ложного durability; документировать очередь и обработку ошибок в README.
- [x] 3.3 Обновить MenuScreen: постоянно видимые/доступные по краям селекторы и Start, немедленная метка выбранного уровня, отсутствие Saving-замены и сдвига элементов от строки сохранения, отдельная ошибка/Retry без сброса. Compose/Activity-тестами проверить видимость и bounds при медленной записи, быстрые клики без ожидания IO, немедленный Start с последним уровнем, ошибку/повтор и регрессию Scores/закрытия/initial loading; обновить прежние несовместимые тестовые ожидания и README.

## 4. Lifecycle и общая проверка

- [x] 4.1 Проверить через существующие injection seams Activity recreation с последним RAM-выбором и незавершённой очередью без повторных setter/Start; изолированный реальный DataStore после drain и нового owner восстанавливает последнее значение. Добавить API 24 smoke ограниченной fuzzy-подсказки и двухстрочного окна без изменения пользовательских preferences/рекордов/asset; записать результаты/ограничения в README.
- [x] 4.2 Выполнить -PcoreOnly=true :game-core:test, :app:testDebugUnitTest :app:connectedDebugAndroidTest на API 24, :app:lintDebug :app:assembleDebug :app:assembleRelease. Записать реальные команды/версии/результаты/штатные skip; проверить scope diff, отсутствие AI/score/rules/asset/schema изменений и изменений предыдущих planning artifacts, выполнить openspec validate fuzzy-search-hint-issue --strict и git diff --check. Незавершённые проверки не отмечать успешными.
