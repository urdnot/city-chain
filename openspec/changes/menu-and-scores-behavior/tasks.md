# Tasks

Только этап 11. Реализация начинается отдельным запросом apply. Canonical checklist — этот файл; точные копии proposal/design/specs/tasks — codex-artifacts/stage_11, после каждой отметки синхронизировать копию tasks.md. Не менять общий план, прежние planning artifacts, core, SQLite asset и storage-схемы/реализации. Не реализовывать этапы 12–15; временный Game-экран только подтверждает первый AI-ход.

## 1. События меню и подтверждённые настройки

- [x] 1.1 Расширить app/session событиями Menu→Scores→Menu и route/actionToken gates, включая canStart только из Menu и запрет запоздалых меню-событий во время Start/игры. Unit-тестами проверить round trip без runtime, оба порядка гонки Start/Scores, повторные/старые события и независимость навигации от settings/scores errors; описать контракт переходов в app/README.md.
- [x] 1.2 Добавить отдельное состояние изменения настроек и последовательный выбор соседней сложности с async setter/Flow-confirmation. Unit-тестами проверить все четыре значения, остановку на краях, отсутствие записи Russian/disabled-событий, оба порядка setter/Flow, блокировку Start до подтверждения и отсутствие очереди быстрых кликов; документировать сохранение и captured config в README.
- [x] 1.3 Добавить write error/cancellation, retry того же target, cancel неуспешного изменения и fencing старых completions; чтение/retrySettings оставить независимыми. Unit-тестами проверить ошибки чтения/записи, возврат к подтверждённому значению, смену writeId, clear во время записи и отсутствие ложного успеха/Start/score-save; описать ошибки и ограничение закрытия до подтверждения в README.

## 2. Функциональные Compose-компоненты

- [x] 2.1 Создать stateless MenuScreen с Start/Scores/крестиком, arrow selectors, loading/saving/read/write/start error и явными повторами/отменой ошибочного изменения. Compose-тестами проверить labels/semantics/disabled, четыре сложности, крайние стрелки/единственный язык, сохранение и Start с нужным config, double Start и ошибки без ложного Game; документировать controls и нейтральный внешний вид в README.
- [x] 2.2 Создать stateless HighScoresScreen с Loading/Error/Retry/Ready, десятью строками готового источника, стрелкой и крестиком. Compose-тестами проверить точные seed-строки, порядок обновлённого списка, одинаковые имена/очки, Long, отсутствие UI sort/dedup/seed fallback и доступность навигации при ошибке; описать read-only TOP 10 в README.

## 3. Production оболочка, lifecycle и Back

- [x] 3.1 Подключить одну Activity-scoped GameViewModel через существующую factory в MainActivity, lifecycle-aware state collection и AppRoot по state.route вместо Greeting; добавить только read-only Game-заглушку с первым принятым AI-городом. Через Compose/Activity integration проверить запуск каждого режима, один runtime/первый AI при recomposition и отсутствие ввода/диалогов/записи рекорда; описать запуск на телефоне и временное ограничение Game в README.
- [x] 3.2 Подключить крестики Menu/Scores непосредственно к Activity finish, стрелку/Back Scores к событию меню, оставить стандартный Back Menu и приоритет скрытия IME. Android-тестами проверить оба крестика без диалогов и save/qualifies, закрытие во время Start без ожидания worker, Back Scores→Menu→система и IME-first через тестовую fixture; убедиться, что игровой Back-router этапа 13 не добавлен, описать поведение в README.
- [x] 3.3 Проверить production wiring при ActivityScenario.recreate на Menu/Scores/Starting/Game/Saving: та же ViewModel, состояние и по одному Start/setter; отдельный новый owner без партии с прежними постоянными настройками/рекордами. Добавить изолированные интеграционные тесты реальных storage-портов и smoke MainActivity с production factory/SQLite asset на API 24 до первого AI-города, не очищая пользовательские данные. Документировать среду и проверенное поведение; проверить отсутствие нового test host/инъекционных Activity-ссылок в release.

## 4. Интеграционная приёмка

- [x] 4.1 Выполнить :app:testDebugUnitTest :app:connectedDebugAndroidTest на API 24, :app:lintDebug :app:assembleDebug :app:assembleRelease и отдельно -PcoreOnly=true :game-core:test; записать реальные команды/версии/результаты/skip в README. Проверить область diff, неизменность каталога/core/storage и старых planning artifacts, точные копии canonical комплекта в stage_11; завершить openspec validate menu-and-scores-behavior --strict и git diff --check. Не считать непройденные/незапущенные проверки успешными.
