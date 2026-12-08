# Android-приложение

Текущая поставка использует три режима Easy, Medium и Hard. При первом запуске выбраны English и Easy. Старый код `expert` читается как Hard. При обновлении установщик выбирает новую базу по SHA-256. Исторические отчёты ниже относятся к указанным в них выпускам.

## Доступ к каталогу по запросу

Android runtime открывает проверенную по размеру/SHA-256 read-only SQLite-базу,
проверяет совместимость и язык, но не загружает весь каталог в City/Name и не
строит поисковые RAM-индексы. PlayerCitiesLookup выполняет exact по языку/ключу,
а fuzzy получает индексированный диапазон первой игровой буквы и длины ключа,
затем применяет прежний BoundedLevenshtein. Полные города с алиасами и переводами
страны загружаются пакетно только для совпадений текущего запроса. Конкретное
написание повторно читается при подтверждении; порядок алиасов детерминирован.

AI перебирает лёгкие cityId/canonicalName/показатели в прежнем SQL-порядке и
загружает City выбранного хода. История хранит обычные модели принятых городов.
Операционные коллекции не становятся постоянным кэшем всего каталога. Доступ
выполняется в worker scope с отменой; close освобождает соединение и запрещает
дальнейшие запросы через старый owner.

Проверка производных имён остаётся в test-only CatalogQualification. Прежняя
InMemoryPlayerCitiesLookup доступна ядру/консоли как независимый backend и
эталон тестов; в Android production она не создаётся. Большие parity-эталоны
не включаются в измерения памяти/старта. Диагностика старта включается только
через `-PprofileSessionStart=true`; старой фазы PROFILE_NAME_ROWS больше нет.

Каталог и manifest при этом изменении не пересобираются. Описание проверки и
замеров — в `openspec/changes/remove-intermediate-ram-datastructures/verification.md`.
Исторические заметки ниже описывают состояние на момент соответствующих этапов.

## История подключения: pplc-bonus-v1

Подключён выпуск схемы v2 с 244 русскими названиями стран, 33 401 городом и
1 027 алиасами. Названия сохранены без переимпорта, rank/difficulty пересчитаны:
только PPLC получает бонус `B+0.5*(1-B)`, пороги 0.675/0.4585/0.288127.
Распределение 375/2674/9956/20396; все 238 PPLC находятся на лёгком уровне.
SHA-256: `80f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9`.
Размер: 7 614 464 байта. Проверки и происхождение — в
[заметке выпуска](docs/catalog-activation-pplc-bonus-v1.md).
Установка выбирает файл по SHA; прежняя v3-копия не мигрируется и не подменяет v4.
Настройки и рекорды находятся в отдельных хранилищах. Исторические сведения
о предшествующих выпусках ниже сохранены с их исходными версиями и SHA.

## Этап 13: завершение и рекорды

GameCoordinator владеет CompletionState (Exit/LevelWin/FullWin), именем, фазой,
целью и RAM-receipt. До готового Exit завершается принятая цепочка human/rank/
Confirm→AI. Первая цель сохраняется, старые input/scenario events игнорируются.
Menu закрывается крестиком без диалога; Scores arrow→Menu, cross→Activity.finish.
В игре arrow и Back без IME запрашивают Exit→Menu, cross→Exit→CloseApp.
Отмена Exit сохраняет ordinary snapshot/draft/hint. LevelWin-dismiss/Continue
выполняет один Continue с Hard. Настройка
следующей игры не меняется. FullWin (Hard no-moves) outside/Back подтверждает
уход в Menu. Первый Back всегда только скрывает открытую IME, включая Dialog.

Все три окна показывают clearable name с пустым value и placeholder «Введите имя».
Пустое имя не ошибка, кнопка при Ready активна: repository не вызывается, выход
разрешён даже при Loading/Error TOP 10. Непустое имя использует прежний фильтр:
≤12 Latin code points, включая диакритику; invalid proposed edit целиком отвергается.
Ни trim, ни преобразования, ни сохранения placeholder нет. Новый сценарий сбрасывает
имя, recreation того же сохраняет. Dialog не выбирается по qualification.

save вызывается только по подтверждению непустого имени; Saved и NotQualified
разрешают уход, второе не выдаётся за сохранение и не открывает новое окно.
Exception/InvalidInput сохраняют окно с ошибкой и retry/исправлением/очисткой.
Exit-cancel/LevelWin-Continue не сохраняют имя, FullWin-dismiss использует его.
Saving/Finalizing закрывают repeat/cancel/edit gates. RAM-receipt устанавливается
до Finish/Surrender, cleanup и target; retry finalization использует commandId
и не пишет второй рекорд. После commit возврат к набору очков запрещён.
CloseApp доставляется как однократно потребляемый RAM-effect живой Activity,
без Activity-ссылок в coordinator, убийства процесса или replay при recreation.

JVM-проверки используют управляемый worker/dispatcher, реальный маленький engine
и задерживаемый save. Проверены matrix трёх окон/обеих целей/пустого и непустого
имени/Saved и NotQualified, фильтр, stale events, commit-barrier, ошибки записи/
финализации/cleanup и retry без повторной записи. Core/console проверки подтверждают
победу по очкам и поиск до Hard. Process death не восстанавливает сессию:
Room содержит только фактический commit, автоматического retry save нет.

### Проверки этапа 13 — 10 ноября 2026

Среда: Android Studio JBR 21.0.10, AVD CityGame_API_24, Android 7.0/API 24,
emulator-5554. Физический телефон не использовался. Из корня в PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_SERIAL = 'emulator-5554'
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test :console-game:test --console=plain
```

Оба запуска BUILD SUCCESSFUL. App local: 50 тестов, 0 failures. Android XML:
72 теста, 0 failures/errors, 1 штатный skip measurePreparedCatalog (измерение
для физического устройства, не для debug/эмулятора). В том числе 8 новых
CompletionActivityTest, 9 GameInputActivityTest, 9 MenuActivityTest и production
GameRealCatalogTest. Progress Gradle печатает 73, источник итогового количества
здесь XML (копия полного отчёта: build/stage13-full-android.xml).
Core: 144 теста, 0 failures. Console: 18 тестов, 0 failures; заключительная задача
UP-TO-DATE, отчёт после успешного запуска с обновлённым протоколом. Lint: 0 ошибок,
20 предупреждений. Debug и release APK собраны, test-host в release DEX отсутствуют.
APK для установки: app/build/outputs/apk/debug/app-debug.apk.
Логи: build/stage13-full.log и build/stage13-core.log. Один первоначальный общий
запуск остановился при передаче APK через ADB до тестов; после reconnect полный
прогон повторён успешно, остановленный запуск успешным не считается.

Android-тесты используют реальную IME: первый Back скрывает её во всех трёх
диалогах, следующий выполняет их разные действия. show_ime_with_hard_keyboard
временно включается только внутри тестов и восстанавливается с проверкой значения.
Recreate проверен во время Continue, save и finalization, с сохранением owner/name/
receipt и единственным close. Отдельные Room/DataStore файлы подтверждают TOP 10,
непопадание без ошибки, одинаковые рекорды разных партий и свежую игру на исходной
сложности после продолжения Hard. Чужие пользовательские файлы не подменяются.
Исторические ограничения этапов 10–12 ниже заменены этим разделом в части выхода,
диалогов, записи и продолжения; старые planning artifacts не переписывались.

Финальная дополнительная проверка (после расширения smoke assertions):

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.session.CompletionActivityTest,com.cosmicpickle.citychain.session.GameRealCatalogTest' :app:lintDebug --console=plain
```

BUILD SUCCESSFUL, 9 тестов без failures/skip; лог build/stage13-final-smoke.log.
Outside для LevelWin/FullWin проверен с открытой IME и настоящим touchscreen
MotionEvent; имя FullWin сохраняется, LevelWin продолжает без записи. На production
SQLite проверены fuzzy→приём человека→AI→Exit с введённым именем→«Отмена»:
тот же snapshot, настройки и таблица рекордов, без записи результата.
Сравнение с build/stage13-baseline.json ограничивает правки согласованными UI/
coordinator, engine/model/console compatibility и тестами/README. Каталог, настройки,
формулы/пороги/алгоритм выбора, прежние planning artifacts и пользовательские
prompts/макеты сохранены относительно исходного состояния.

## Прокрутка истории и клавиатура (city-history-carousel-small-corrections-of-ui)

GameScreen использует всю принятую историю в компактном viewport на два города,
без подписей автора. Высота двух одинаковых слотов учитывает bodyLarge/fontScale
и перенос самого длинного playedName; исходный текст/LetterRange не обрезаются.
Каждый принятый Human/AI append прокручивает к концу. Hint/error/draft без append
не сбрасывают ручной просмотр. LazyList position и last-seen count — UI-скаляры
в scope sessionId: recreation сохраняет их, новая партия начинает независимо.
Это не сохранение GameSession, истории или игрового route.

TextField остаётся включённым focus target во время busy/terminal, чтобы не
разрывать input connection. onValueChange принимает текст только при canEdit;
canSubmit и gates Clear/hint прежние, stateDescription объясняет запрет ввода.
Тап hint/кнопки и custom onDone удерживают фокус только если IME уже открыта.
Нет hide/clearFocus или show-цикла по завершению операций: Back остаётся явным
скрытием, поздний AI не открывает IME снова. Черновик хранится только у coordinator.

Проверки на API 24 используют существующий MenuTestHost: реальные insets IME
наблюдаются каждый Choreographer frame при удержанных rank/CancelChoice/AI,
проверяются фокус, отсутствие промежуточного hide и запрет busy-правок/IME submit.
Параметр show_ime_with_hard_keyboard меняется только внутри теста и восстанавливается
с проверкой исходного значения. Ручная позиция проверена через StateRestorationTester
и настоящее ActivityScenario.recreate, без повторного engine Start.

Приёмка 10 ноября 2026: JBR 21 из Android Studio, AVD CityGame_API_24,
Android 7.0/API 24, emulator-5554. Физический телефон не использовался.
Команды PowerShell из корня проекта:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_SERIAL = 'emulator-5554'
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test --console=plain
```

Оба запуска BUILD SUCCESSFUL. App: 45 локальных тестов, Android XML — 64 теста,
0 failures/errors, 1 штатный skip measurePreparedCatalog (эмулятор/debug,
измерение требует физического устройства). Включены 4 rendering и 9 input Activity
тестов, проверки scoped fuzzy, быстрого выбора сложности/Start и Menu/Scores Back.
Gradle progress печатает 65, но итоговый XML содержит 64 testcase; источник счётчика
здесь — XML. Core: task UP-TO-DATE, существующий отчёт содержит 141 тест.
Lint: 0 ошибок, 20 предупреждений. Debug и release APK собраны; debug APK:
app/build/outputs/apk/debug/app-debug.apk. Логи: build/carousel-full.log и
build/carousel-core.log. Временная keyboard-настройка восстановлена и проверена.
Сверка SHA-256 27 защищённых файлов исходного незакоммиченного baseline подтверждает,
что этот change не меняет бизнес-логику, данные и прежние planning artifacts.

## Исправления fuzzy-search-hint-issue

Игровой validator передаёт requiredFirstLetter из session в optional search scope.
Exact остаётся глобальным. Fuzzy берёт подготовленные имена нужной первой буквы
до Levenshtein/collapse/take(5), учитывая playedName каждого алиаса. Без scope
resolver сохраняет прежнее поведение. Android adapter делегирует тот же параметр
snapshot lookup; метрика, лимит, rank, правила очков/ходов и AI не меняются.

В этом исправлении история первоначально показывала takeLast(2) принятых moves.
Текущий city-history-carousel-small-corrections-of-ui заменяет эту проекцию
прокручиваемой полной историей в окне на два города (см. раздел выше).
Видимых подписей автора нет; playedName/letterRange, used IDs и humanScore сохранены.
Ранее названный город по-прежнему отклоняется как повтор.

Сложность меню теперь использует selectedSettings/selectionVersion, отдельно от
прочитанного source. Выбор меняется сразу, Start фиксирует его без ожидания записи
или Flow confirmation. Initial loading/error без готового выбора по-прежнему
блокирует Start; поздние source emissions не откатывают пользовательский выбор.
Стабильный menuContext допускает несколько реальных arrow/Start событий до render,
но инвалидируется навигацией/принятым Start; игровой InputContext не менялся.

Один coroutine FIFO writer последовательно вызывает прежний SettingsRepository.
Engine worker/control actor не ждут DataStore. Записи Medium→Hard выполняются
в этом порядке, даже если первая медленная; completion/error относятся к версии.
Ошибка старой записи не останавливает новые, ошибка последней сохраняет выбор и
доступность Start. Retry сохраняет только текущий выбор; старый retry игнорируется.
Нет автоматического rollback или кнопки «Отменить изменение». Close отменяет очередь
без обещания durable для незавершённых записей; recreation сохраняет прежнего owner.

Меню всегда оставляет селектор/Start/Scores на месте, Saving не добавляет строку
и не отключает кнопки. Только реальные края/начатый Start ограничивают действия.
Ошибка показана отдельно с Retry; схема DataStore и реализации storage прежние.

Проверки используют прежний MenuTestHost и изолированный файл DataStore: Medium
удерживается, UI принимает Hard, recreation сохраняет Hard без второго
writer; после drain свежий владелец восстанавливает Hard. Отдельно проверяются
ошибка последнего значения/Retry без сброса и запуск игры во время записи.
Production smoke проверяет подсказку на требуемую букву и два последних имени
без подписей, не меняя пользовательские preferences/рекорды/asset.

### Проверка fuzzy-search-hint-issue

10 ноября 2026, Windows, JBR 21.0.10, эмулятор CityGame_API_24 (Android 7.0 /
API 24, x86_64, emulator-5554). PowerShell из корня проекта:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :game-core:test --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease :console-game:test --console=plain
```

BUILD SUCCESSFUL: ядро 141 тест, app unit 45, консоль 18 — без ошибок. Android
XML: 59 тестов, 58 прошли, 1 штатный skip CatalogPerformanceTest (нужны benchmark
и физическое устройство). Пройдены scoped fuzzy с алиасом/ограничением пяти,
двухстрочная история/скрытый повтор, immutable score/config, UI bounds при Saving,
быстрые клики, немедленный Start до setter completion, FIFO/error/Retry, recreation
и reopen настоящего DataStore после drain. Несовместимые confirmed-only и wrong-letter
fuzzy ожидания старых тестов заменены новым контрактом; остальные проверки сохранены.

Lint: 0 ошибок, 20 предупреждений; debug/release собраны. Логи в build:
fuzzy-core.log, fuzzy-history.log, fuzzy-unit.log, fuzzy-menu.log, fuzzy-full.log.
Первые попытки с отсутствующим эмулятором не считались успешными; после запуска
настроенного API 24 выполнены целевой и полный прогоны. Новых библиотек и миграций нет.
Правила engine/AI/scoring, asset/schema, реализации SettingsRepository и прежние
planning artifacts не менялись. SHA-256 каталога прежний:
`44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
При завершении выполнены OpenSpec strict validation, git diff --check и проверка
release на отсутствие test hosts. APK: app/build/outputs/apk/debug/app-debug.apk.

## Игровой ввод (этап 12)

GameRuntime.readGameplay читает показатели выбранных cityIds через тот же
AndroidCatalogBundle.gameplayLookup на FIFO worker. Каталог не переоткрывается;
Main guard и OperationCancellation действуют и при чтении rank, cleanup ждёт его.
Missing/несовместимые данные — техническая ошибка, без default rank=0.
CandidatePolicy выбирает строго больший сохранённый rank, равенство сохраняет
первого в API-порядке. Полный choice не сортируется и eligibility не фильтруется:
отказ самого известного кандидата не заменяется менее известным.

GamePresentation живёт у прежнего RAM-владельца, отдельно от authoritative
GameSession: шаг Ranking/AutoConfirm/CancellingChoice, hint и тип сообщения.
Сначала публикуется committed AwaitingChoice, затем читаются rank. Exact choice
автоматически подтверждает лидера через прежний Confirm; Fuzzy только показывает
подсказку. Ошибка rank повторяет чтение, Confirm/AI — прежнюю точную команду.
Generation/attempt/choice fencing не пропускает поздний ответ к новой партии.

Тап актуальной подсказки подставляет playedName, не принимает ход. Правка/clear
снимает hint и выполняет CancelChoice; пока он идёт, ввод сохраняет последние
правки, Submit выключен. Новая отправка проверяет текст заново. Повтор прежней
опечатки отменяет выбор и повторяет Submit, не Confirm; правка инвалидирует это
зафиксированное продолжение. Ошибка отмены повторяет только CancelChoice.

Только новый принятый Human move даёт «Молодец!» и очищает draft; поощрение
сохраняется через обычный AI-ответ. NoMatch — «Сорри, нет такого города(»;
Fuzzy — «Может это '{playedName}'?». Буква, повтор, пустота/некорректный ввод,
technical failure и cancellation различаются. AlreadyApplied не дублирует
поощрение/очки/AI. История и humanScore не пересчитываются в presentation.

GameScreen заменяет заглушку: LazyColumn принятых playedName с
bold-подсветкой исходной LetterRange, Long-счёт, сообщение, single-line поле,
очистка и подтверждение справа. Кнопка/IME Done передают один inputContext.
Длина названия проверяется прежним ядром (не лимитом 12 букв имени рекорда).
При новом принятом ходе история прокручивается вниз; hint/error не добавляют строк.
Актуальная история без подписей автора прокручивается в окне на два города,
как описано в city-history-carousel-small-corrections-of-ui выше.
safeDrawing/ime padding и adjustResize сохраняют поле над клавиатурой на API 24.

До этапа 13 в Game нет активных стрелки/крестика и диалогов завершения. Back с IME
скрывает её, без IME оставляет партию/маршрут. Terminal/decision-фазы видны с
отключённым вводом без автоматического Continue/Finish/save. Принудительное внешнее
закрытие теряет RAM-партию. Menu/Scores закрытие/Back работают как прежде.

Lifecycle-проверки через прежний debug MenuTestHost сохраняют owner/draft/hint и
snapshot при recreation во время Ranking/CancelChoice/AI. Clear на активном rank
не ждёт worker на Main, поздний hint игнорируется; новый owner начинает Menu без
партии, черновика и presentation. Test screens в production не добавляются.

Smoke настоящего MainActivity на API 24 использует production factory и текущий
SQLite без изменения random/preferences/records. После случайного первого AI
тест read-only подбирает допустимый ответ на требуемую букву и проверяет, что
удаление символа действительно даёт Fuzzy. Проверяет подсказку по rank, вручную
исправляет поле и отдельно отправляет: получается Human move и следующий AI,
очки равны PlayerScoreCalculator по сохранённому rank. Произвольная опечатка
не считается гарантированно находимой; fixture-сценарии покрывают пограничные случаи.

### Проверка этапа 12

9 ноября 2026, Windows / JBR 21.0.10, CityGame_API_24 (Android 7.0,
API 24, x86_64, emulator-5554). Из корня проекта в PowerShell:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test --console=plain
```

Обе команды завершились BUILD SUCCESSFUL:

- App unit: 46 тестов, 0 ошибок, включая 8 новых проверок input pipeline.
- Android: 55 тестов, 54 прошли и 1 штатно пропущен (прежний performance-тест
  требует benchmark-сборку/физическое устройство). Все 8 новых тестов этапа 12
  прошли: rank read/cancellation, rendering, hint/alias/IME/Back, recreation,
  clear на rank и настоящая партия с проверенным Fuzzy и последующим AI.
- CoreOnly: task UP-TO-DATE, существующие XML содержат 139 тестов без ошибок;
  код и зависимости ядра не менялись.
- Lint: 0 ошибок, 20 предупреждений. Debug/release APK собраны. Во всех release
  DEX отсутствуют MenuTestHost, SessionLifecycleHost и новые test fixtures;
  три release-манифеста также не содержат test hosts.

Debug установлен/запущен на эмуляторе, игровой экран проверен визуально.
APK для установки: app/build/outputs/apk/debug/app-debug.apk. Логи в build:
stage12-runtime.log, stage12-unit.log, stage12-ui.log, stage12-game.log,
stage12-full.log и stage12-core.log. Новый тест соответствует новой автоматической
Exact-политике; прежний ручной choice-тест сохранён для Fuzzy/старого токена.

Не изменены общий план/прежние planning artifacts, core/resolver, storage/schemas,
SQLite asset; библиотек не добавлено. SHA-256 cities-ru.sqlite:
`44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
Canonical комплект сверён byte-for-byte со stage_12; при завершении пройдены
OpenSpec strict validation и git diff --check. Оформление и сценарий завершения
партии не входят в эту проверку.

## Меню и рекорды (этап 11)

MainActivity показывает функциональное меню: Start, Scores, стрелки сложности,
единственный Русский и крестик. Нейтральные Material3-компоненты имеют доступные
названия и disabled-состояния; окончательное оформление — отдельный этап.
Loading/read error, Saving/write error и Starting/start error видны раздельно,
есть явные повторы. TOP 10 читает только highScores Flow, без сортировки,
объединения имён или seed fallback в UI; Long сохраняется полностью.
При недостатке высоты список допускает прокрутку, лимит остаётся десять.

Одна GameViewModel получена через Activity ViewModelProvider и прежнюю production
factory. Сбор состояния активен начиная с STARTED; recomposition/recreate не
создают новую партию и не повторяют запись. AppRoot выбирает маршрут из state.
Для проверки на телефоне запустите приложение, выберите сложность и нажмите Start:
после открытия SQLite появится первый AI-город. На этапе 11 Game был read-only
заглушкой; игровой ввод и безопасный Back guard этапа 12 описаны выше.
Диалоги завершения и запись рекорда остаются этапом 13.

Крестики Menu/Scores вызывают finish Activity без диалога/qualifies/save, в том
числе при Start; cleanup не ждёт на Main. Стрелка и системный Back Scores
возвращают Menu. При IME Back сначала скрывает клавиатуру; в Menu собственный
Back-handler отсутствует. Activity/её callback не хранится во ViewModel.
MenuTestHost с заменой фабрики существует только в debug для тестов того же
production onCreate; global session singleton и session persistence нет.

Маршрут остаётся в AppSessionState. `openScores(menuContext)` и
`backToMenu(menuContext)` принимаются только с актуального экрана без партии
или выполняемого Start. `canStart` разрешён только в Menu. Первое принятое
событие Start/Scores инвалидирует второе; переход к рекордам не создаёт runtime.
Ошибка чтения настроек не блокирует просмотр рекордов и возврат в меню.

`changeDifficulty(-1/1, menuContext)` выбирает соседний Easy/Medium/Hard.
На краях остановка; Russian — единственный язык, его стрелки не пишут в storage.
Первоначальные confirmed-only gates этапа 11 заменены change fuzzy-search-hint-issue:
выбор/Start не ждут Saving, принятые переключения сохраняются FIFO. Failed оставляет
актуальный выбор и Retry без автоматического отката; cancelSettingsChange удалён.
Подробный текущий контракт выбранного/сохранённого значения и menuContext — выше.
Крестик не ждёт запись и не обещает сохранить неподтверждённый выбор; новый владелец
читает фактический DataStore.

### Проверка этапа 11

9 ноября 2026: Windows, JBR 21.0.10 из Android Studio, эмулятор
CityGame_API_24 (Android 7.0 / API 24, x86_64, emulator-5554).
PowerShell, из корня проекта:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test --console=plain
```

Обе команды завершились BUILD SUCCESSFUL. Результаты XML:

- App unit: 38 тестов, 0 ошибок (8 новых тестов меню/записи).
- Android: 47 тестов, 46 прошли, 1 штатный skip прежнего CatalogPerformanceTest.
  Все 10 новых тестов компонентов/Activity прошли, включая IME-first Back,
  три режима, Start/retry, закрытие во время worker call, recreation Menu,
  Scores, Saving, Starting, Game и свежего владельца без партии.
- Изолированные настоящие DataStore/Room сохранили сложность и рекорд между
  владельцами; обновление TOP 10 появилось на экране. Production MainActivity
  с неизменёнными пользовательскими настройками открыла текущий asset и показала
  первый AI-город; recreation сохранила ту же партию.
- Ядро: 139 тестов без ошибок в сохранённых XML, coreOnly task UP-TO-DATE;
  код и зависимости ядра не менялись.
- Lint: 0 ошибок, 20 предупреждений. Debug/release собраны; MenuTestHost и
  SessionLifecycleHost отсутствуют во всех release DEX и трёх release-манифестах.

Сборка также установлена и запущена на эмуляторе. Логи: build/stage11-unit.log,
stage11-ui.log (первый целевой прогон), stage11-full.log и stage11-core.log.
Предыдущие planning artifacts, общий план, core, data storage/schemas и каталог
не изменены; новых библиотек нет. SHA-256 asset cities-ru.sqlite по-прежнему
`44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
При завершении проверены OpenSpec strict validation, git diff --check и точное
совпадение четырёх canonical artifacts с codex-artifacts/stage_11.

## Координатор и ViewModel (этап 10)

`session.GameCoordinator` владеет одной RAM-партией и публикует
`StateFlow<AppSessionState>`. `GameViewModel` делегирует ему события и закрывает
в onCleared; `GameViewModelFactory` принимает repository/runtime зависимости
или applicationContext. На этапе 10 MainActivity не подключалась;
подключение меню и рекордов этапа 11 описано выше.

Состояние содержит route Menu/Game/Scores, Ready/Loading/Error настроек и TOP 10,
authoritative GameSession snapshot, RAM-черновик, operation/problem и exitRequest.
История/очки/used IDs/победа не копируются во второй mutable источник. Gate-поля
canStart/canSubmit/canConfirm/canContinue/canFinish выводятся из snapshot и busy/exit.
Initial route — Menu, session=null; Start→Game только после первого AI-города.
Значение Scores предусмотрено контрактом; кнопочная навигация добавлена этапом 11.

`start(state.menuContext)` фиксирует выбранные настройки; их последующее изменение
не меняет конфигурацию начатой партии. Start без начального готового выбора, при busy
или неосвобождённой сессии не создаёт engine; persistence не блокирует его. Сам EngineCommand.Start выполняет
первый AI-ход, второго автоматического хода после него нет.

`changeDraft(text)` меняет только RAM. Для `submit`, `confirm`, `cancelChoice`,
`continueGame`, `finishGame` передаётся актуальный `state.inputContext`;
подтверждение выбора дополнительно требует ChoiceToken/cityId. Контекст включает
generation/sessionId/revision/draftVersion/actionToken. Повтор кнопки/IME со старым
контекстом не исполняется на следующем ходе; вместо временного debounce работает
проверка идентичности. Изменения read-only источников не инвалидируют игровой ввод.
Пока идёт операция, несовместимые игровые события не накапливаются до будущего хода.

Control actor последователен и не выполняет IO/engine.snapshot на Main.
Синхронный runtime исполняет отдельный FIFO SerialGameWorker. Submit/Confirm,
принятые движком, дают один automatic MakeAiMove по generation/revision;
AwaitingChoice и AwaitingFinishOrContinue требуют явной команды. Continue сам
выполняет AI-ответ, второй ответ не назначается. Кандидаты/токен возвращаются
полностью, без rank-автовыбора и без подстановки подсказки (это этап 12).

Rejected публикует типизированную причину, сохраняя accepted snapshot. Failed
и исключение источника дают operation error; CancellationException — отдельную
Cancelled-фазу, не NoMatch/победу. `retryOperation(state.operationId)` повторяет
только сохранённую точную команду с прежним commandId/revision и новой попыткой
доставки. После ошибки AI человеческий ход/очки не повторяются. Неуспешный Start
закрывает runtime; retry открывает новый engine с прежними captured settings.
Повторная доставка AlreadyApplied не дублирует AI/начисления.

`requestExit(Menu/CloseApp)` хранит первую цель и блокирует новые игровые действия.
Если идёт Start/Submit/AI, запрос ждёт согласованной границы, включая один AI после
принятого Submit. При ошибке AI он остаётся Waiting до retry/отмены; после хода
становится Ready. `cancelExit()` снимает запрос, не меняя snapshot/бизнес-фазу.
Никаких Finish/Surrender/Abandon/qualifies/save или закрытия Activity от самого
запроса нет. Диалоги, выбор по TOP 10 и сохранение/уход — этап 13.

`releaseSession()` — технический вызов владельца/будущего подтверждённого выхода,
не обработчик Back/крестика. Он инвалидирует generation, сбрасывает RAM-партию и
ждёт worker cleanup прежде следующего Start. Старые completions не применяются.
`close()` идемпотентен, nonblocking; действует и после отмены control scope.
Cancellation handle сигнализирует native SQLite через CancellationSignal; обычный
запрос выхода AI не отменяет. Worker доводит текущий вызов до результата/finally,
затем закрывает собственный runtime/dispatcher. Нет post-commit cancellation
check, который потерял бы Applied текущей команды. Cleanup не зависит от живого
viewModelScope, Main не ждёт join/IO. Глобальные Room/DataStore владельцы не закрываются.

AndroidGameRuntimeFactory использует собственный provider/bundle на lifecycle
координатора; только worker вызывает getOrOpen/newEngine/sessionConfig/execute/close.
Фабрика получает actual versions каталога и проверяет язык; bundle закрывается
после последнего использования, в том числе при failed open/создании engine.
Каталог не загружается заново на каждый ход. RandomSource и ID provider заменяемы
в тестах; реализации game-core, каталога и repository не меняются.

Настройки/TOP 10 только наблюдаются: independent source error и retry не сбрасывают
партию, устаревшая попытка подписки не подменяет новую. На этапе 10 нет setters,
eligibility и записи рекордов. Нет SessionRepository/SavedStateHandle/Bundle-
сериализации: Activity recreation сохраняет ту же ViewModel в живом процессе,
новый ViewModelStore начинает Menu без игры/черновика. Test-only SessionLifecycleHost
находится в debug source set/manifest, не в release и не в навигации приложения.

### Проверка этапа 10

Проверено 9 ноября 2026 на Windows, JBR 21.0.10 из Android Studio,
эмулятор CityGame_API_24 (Android 7.0 / API 24, x86_64).
Для PowerShell перед командами: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test :game-core:dependencies --configuration runtimeClasspath --rerun-tasks --console=plain
```

Все команды завершились BUILD SUCCESSFUL. Результаты:

- App unit: 30 тестов, включая 13 новых тестов координатора; ошибок нет.
- Android: 37 тестов, 36 прошли, один штатно пропущен. Все пять новых тестов
  runtime/lifecycle прошли. Пропущен прежний CatalogPerformanceTest: ему нужны
  benchmark-сборка и физическое устройство; скорость на этом этапе не измерялась.
- Независимое ядро: 139 тестов прошли. Runtime-зависимости — Kotlin stdlib 2.4.21
  и annotations 13.0, без Android, Room и Coroutines.
- Lint: 0 ошибок, 20 предупреждений; замечаний в новых session-файлах нет.
  Debug/release APK собраны. SessionLifecycleHost отсутствует в release-манифестах
  и во всех release DEX.

Логи находятся в игнорируемой папке build: stage10-android.log,
stage10-final.log, stage10-core.log. Добавлена явная зависимость
lifecycle-viewmodel-ktx 2.9.4 (версия совпадает с прежней транзитивной).
Код ядра, data-хранилищ, MainActivity, схемы, общий план и asset не менялись.
SHA-256 cities-ru.sqlite:
`44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
Canonical proposal/design/specs/tasks синхронизированы с codex-artifacts/stage_10;
при завершении проверены OpenSpec strict validation и git diff --check.

## Единый TOP 10 (этап 9)

`data.scores` объединяет неизменяемые стартовые пары из кода и пользовательские
рекорды из отдельной Room-базы `databases/high_scores.sqlite`, schema v1.
API `HighScoresRepository`: `readTopTen()`, `topTen` (Flow), `qualifies(score)`
и `save(playerName, score)`; owner — `HighScoresStorage.get(applicationContext)`.
Вызовы suspend выполняются из coroutine scope; MainActivity пока не подключена.

Сортировка: score DESC, при равенстве User перед Starter, среди User старый
раньше нового. Старшинство задаёт внутренний Long ID с AUTOINCREMENT, а не
имя/дата/порядок SQL. Бизнес-поля — только исходное имя и готовый Long-score.
Имена/пары не объединяются: отдельные успешные вызовы могут сохранить одинаковые
результаты. Внешние списки — неизменяемые снимки; score не пересчитывается.

Стартовый список: ACE 3500, GEO 3000, MAX 2600, ATLAS 2200, NOVA 1800,
FOX 1500, SKY 1200, ZEN 900, BOT 600, ROO 300. Он не вставляется в SQLite.
С пустой User-таблицей API возвращает эти десять строк.

Имя: 1–12 code points, только Unicode-буквы латинского письма (включая É).
Пустое имя/пробелы/цифры/пунктуация/кириллица/combining marks не принимаются;
нет trim, изменения регистра, нормализации или обрезания. Score >= 0, тип Long.
`save` возвращает `InvalidInput(issue)`, `NotQualified` или `Saved`.
Для отрицательного score в `qualifies` — IllegalArgumentException.
Красная рамка/ограничение набора/кнопки относятся к будущему UI.

`qualifies` не резервирует место: на исходной доске 299 не проходит, 300 проходит
и вытесняет ROO. Новый равный score не вытесняет старого User на десятом месте.
`save` повторяет проверку внутри одной транзакции с INSERT и удалением
вытесненных User. На диске остаются только User общего TOP 10 (0–10 записей);
это не архив партий. Начальные записи живут в коде. Успех означает commit,
будущий более сильный результат может вытеснить сохранённый.

Room PK/NOT NULL и INSERT/UPDATE-триггеры защищают отрицательный score;
schema JSON хранится в `app/schemas`. Нет destructive migration fallback.
Ошибки БД/чтения/Flow выходят наружу, не подменяются seed-only успехом;
ошибка в транзакции откатывает вставку и отсечение вместе. Отмена до commit
не оставляет частичную доску; выполненный commit отменить задним числом нельзя.
После достоверного rollback допустим повтор. API не идемпотентен: повтор после
неопределённого исхода commit может создать второй результат. Защита двойного
UI-нажатия — будущий координатор, sessionId ради неё не сохраняется.

Production owner один на процесс и использует applicationContext. Тестовые
экземпляры используют отдельные файлы, закрываются до reopen/удаления.
Каталог/настройки/ядро независимы; GameSession, история, язык, сложность и
версии формул не записываются. Здесь нет экранов, диалогов и восстановления игры.

### Проверка этапа 9

Проверено 8 ноября 2026 на Windows, JBR 21.0.10 и CityGame_API_24
(Android 7.0/API 24, x86_64). Зафиксированы Room 2.8.5 и KSP2 2.3.12;
Coroutines 1.10.2, AGP/Kotlin/Compose/minSdk остались прежними.

Из корня проекта, PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:connectedDebugAndroidTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test :game-core:dependencies --configuration runtimeClasspath --console=plain
```

- 17 локальных app-тестов без ошибок: 5 новых для TOP 10/валидации и
  12 прежних тестов. Проверены точные seeds, равенства, границы, одинаковые
  пары, неизменность списков, Long.MAX_VALUE и причины отказа имени/score.
- Android: 32 теста, 31 успешный, 1 штатный пропуск измерения скорости
  каталога, 0 failures/errors. Все 10 новых HighScoresStorageTest прошли:
  реальная схема/NOT NULL/оба триггера, пустая User-таблица без seeds,
  Long-score и имя с диакритикой, pruning, stale preview, конкурирующие
  записи, два Flow observers, rollback после INSERT/DELETE, отмена до
  commit, read/Flow errors, retry, reopen и отсутствие повторного использования ID.
- Проверены единый production owner/applicationContext без записи в реальную
  пользовательскую БД, изолированные настройки без изменения байтов и SHA
  asset до/после работы рекордов. Каталог не открывался для расчёта TOP 10.
- APK собран, lint: 0 ошибок и 19 предупреждений о зависимостях/конфигурации
  и прежних ресурсах; новых предупреждений в scores-исходниках нет.
  Schema v1 экспортирована в app/schemas; KSP и AAR работают на API 24.
- Независимая сборка ядра успешна, задача game-core:test — UP-TO-DATE
  (прежние 139 тестов без ошибок), runtimeClasspath содержит только Kotlin
  stdlib/annotations, без Room/KSP/Coroutines. Исходники ядра не менялись.
- OpenSpec strict validation, совпадение stage_9/canonical артефактов и
  git diff --check успешны. Общий план/score_table.md, UI, настройки и
  SQLite asset не изменялись.

При первой компиляции Android-фикстуры use() не подошёл для RoomDatabase;
исправлено на try/finally с close(), повторный прогон успешен.
Логи: build/stage9-unit.log, stage9-android.log, stage9-final.log,
stage9-core.log (ignored). Сборки выполнялись последовательно.

## Последние настройки новой игры (этап 8)

`data.settings` хранит только последние сложность и язык, отдельно от каталога
и рекордов. На первом запуске — `Difficulty.Easy` и `GameLanguage.Russian`.
Файл: `filesDir/datastore/last_game_settings.preferences_pb`.

| Ключ | Строковые коды | Default |
|---|---|---|
| difficulty | easy / medium / hard | easy |
| language | ru | ru |

Коды заданы явно, не зависят от enum ordinal/name или переведённых подписей.
Отсутствующий/неизвестный код и неверный тип дают default только своего поля.
Чтение не переписывает файл и сохраняет неизвестные ключи/значения.
Setters меняют один ключ атомарно, не перезаписывая устаревшую пару.
Успешный возврат suspend setter означает завершённую запись. Последовательные
изменения с ожиданием сохраняют последнее значение; конкурентные изменения
разных полей сохраняются оба. Для одного поля порядок конкурентных операций
определяется DataStore, а не временем запуска корутин.

`SettingsStorage.get(applicationContext)` возвращает один ленивый репозиторий
на процесс; он не удерживает Activity. Не создавать дополнительный DataStore
на том же файле. Тестовая factory допускает отдельные пути/scope; перед
повторным открытием файла прежний Job нужно отменить и дождаться завершения.

```kotlin
val settings = SettingsStorage.get(applicationContext)
// В coroutine scope вызывающего кода:
val previous = settings.read()
settings.setDifficulty(Difficulty.Hard)
settings.setLanguage(GameLanguage.Russian)
// settings.settings — Flow согласованных пар LastGameSettings.
```

API не поглощает IO/CorruptionException/CancellationException. Ошибка не
выдаётся за defaults или успешное сохранение. Для повторного чтения после
устранения временной причины вызвать read() или заново собирать Flow;
для записи — явно повторить setter. Повреждённый файл автоматически не
удаляется и не заменяется. Отмена не отменяет уже завершённый commit:
при сомнении перечитать настройки. UI восстановления здесь не реализован.

GameSession, история, счёт, used IDs и черновик не сохраняются. Чтение настроек
не создаёт партию и не загружает SQLite. MainActivity пока не подключена к
компоненту; это хранилище для последующих этапов интерфейса.

### Проверка этапа 8

Проверено 8 ноября 2026 на Windows, JBR 21.0.10, эмуляторе
CityGame_API_24 (Android 7.0/API 24, x86_64). Из корня, PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:connectedDebugAndroidTest --console=plain
.\gradlew.bat -PcoreOnly=true :game-core:test :game-core:dependencies --configuration runtimeClasspath --console=plain
```

- Локально: 11 новых тестов настроек и 1 существующий тест приложения,
  без ошибок. Проверены коды/defaults, реальный файл/reopen, два наблюдателя,
  атомарные изменения, сохранность неизвестных ключей, ошибки чтения/Flow,
  сбой записи после записи временных данных до commit, retry, повреждение
  с сохранением байтов и отмена до commit. Планировщик управляемый, без sleep.
- Android: 22 теста, 21 успешный и 1 штатно пропущенное измерение каталога,
  0 failures/errors. Оба новых SettingsStorageTest прошли: production owner
  использует applicationContext и разделяется; отдельный тестовый файл
  сохраняет значения после закрытия scope/повторного открытия. SHA bundled
  SQLite до/после работы настроек совпал. Production-настройки не стирались.
- APK собран; lint: 0 ошибок, 19 предупреждений о версиях/конфигурации и
  ресурсах. В новых settings-исходниках lint-проблем нет; обновление прочих
  зависимостей/ресурсов в этот этап не включалось.
- Ядро: 139 тестов, без ошибок; runtimeClasspath без DataStore/Coroutines.
  Зафиксированы DataStore 1.3.0 и согласованные Coroutines core/test 1.10.2;
  checkDebugAarMetadata и реальный запуск на API 24 успешны, minSdk прежний.
- OpenSpec strict validation и git diff --check успешны; общий план,
  MainActivity, game-core и каталог не менялись. Артефакты stage_8 совпадают
  с openspec/changes/persist-last-game-settings. Подключение UI не выполнялось.

Локальные логи: build/stage8-dependencies.log, stage8-unit.log,
stage8-android.log, stage8-core.log (ignored). APK, Android-тесты и
независимая сборка ядра запускались последовательно.

## Каталог городов: происхождение и поставка

`src/main/assets/catalog/cities-ru.sqlite` — неизменённый выпуск
`pplc-ppla-review-v1`, проверенный после повторного импорта PPLC/PPLA. Приложение
поставляет этот файл вместе с `catalog-manifest.json`; сборка не использует
`catalog-tool/build` или исходные TSV и не запускает импорт/пересчёт.

Источники GeoNames: весь [cities5000](https://download.geonames.org/export/dump/cities5000.zip)
и русские имена из [alternateNamesV2](https://download.geonames.org/export/dump/alternateNamesV2.zip).
Атрибуция: [GeoNames](https://www.geonames.org/), лицензия
[Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/).
Обработка источников включает отбор пригодных русских имён, нормализацию,
назначение canonical/алиасов и вычисление игровых показателей средствами
catalog-tool. Дата снимка источников неизвестна (`source_snapshot_date=unknown`);
это не дата скачивания или выпуска приложения.

Выпуск содержит 33 401 город, 34 428 имён (1 027 алиасов). Число canonical-городов
по difficulty 1/2/3/4: 597/2 406/10 002/20 396. Размер базы — 7 946 240 байт;
SHA-256 — `44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
Схема — `1`, нормализация и правила букв — `russian-stage2-v1`, модель — `fr-v3`.
Манифест сохраняет metadata выпуска, включая hashes исходных TSV,
ручных исправлений, конфигурации модели и культурных центров.

### Проверка поставляемого файла

Из корня проекта в PowerShell:

```powershell
$asset = Get-Item 'app/src/main/assets/catalog/cities-ru.sqlite'
$manifest = Get-Content -Raw -Encoding UTF8 'app/src/main/assets/catalog/catalog-manifest.json' | ConvertFrom-Json
if ($asset.Length -ne $manifest.size_bytes) { throw 'Catalog size mismatch' }
if ((Get-FileHash -LiteralPath $asset.FullName -Algorithm SHA256).Hash.ToLowerInvariant() -ne $manifest.sha256) {
    throw 'Catalog SHA-256 mismatch'
}
```

Для нового, отдельно подготовленного выпуска сначала проверить его отчёт и
базу средствами catalog-tool. Затем заменить binary asset проверенными байтами
и обновить манифест из отчёта именно этого выпуска. Это отдельное действие
обновления данных; обычная Android-сборка манифест не генерирует.

Пример команды обновления из корня проекта; `$releaseDir` должен указывать
на согласованный выпуск, а не на произвольную базу:

```powershell
$releaseDir = 'catalog-tool/build/catalog/pplc-ppla-review-v1'
$report = Get-Content -Raw -Encoding UTF8 "$releaseDir/quality-report.json" | ConvertFrom-Json
$sourceDb = Get-Item "$releaseDir/cities-ru.sqlite"
$sourceHash = (Get-FileHash -LiteralPath $sourceDb.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
$recordedHash = ((Get-Content -Raw "$releaseDir/database.sha256").Trim() -split '\s+')[0].ToLowerInvariant()
if ($sourceHash -ne $recordedHash) { throw 'Release checksum mismatch' }
$manifest = [ordered]@{
    file = 'cities-ru.sqlite'
    language = 'ru'
    sha256 = $sourceHash
    size_bytes = $sourceDb.Length
    metadata = $report.metadata
    counts = $report.output
    difficulty_canonical = $report.difficulty_canonical
}
Copy-Item -LiteralPath $sourceDb.FullName -Destination 'app/src/main/assets/catalog/cities-ru.sqlite'
$manifestPath = Join-Path (Get-Location) 'app/src/main/assets/catalog/catalog-manifest.json'
[System.IO.File]::WriteAllText($manifestPath, (($manifest | ConvertTo-Json -Depth 10) + [Environment]::NewLine), [System.Text.UTF8Encoding]::new($false))
```

После обновления проверить манифест, metadata и содержимое APK, затем выполнить
Android-проверки совместимости. Не менять схему/индексы или показатели на устройстве.

## Контракт снимка

Поддерживается schema=1, algorithm=fr-v3, normalization/letter-rules=russian-stage2-v1.
Metadata должны совпадать с манифестом; проверяются SHA конфигураций,
полный DDL трёх таблиц/четырёх индексов (включая unique/partial WHERE),
integrity_check и foreign_key_check. Счётчики сверяются с текущим манифестом.
`PRAGMA user_version` не используется как версия формата каталога.

SQLite INTEGER ID преобразуется через Long в десятичную строку без потери
разрядов. City сохраняет countryCode, population и GeoPoint; region=null.
Русские canonical/алиасы входят в CityNames; одноимённые разные ID сохраняются.
CityGameplayData читает готовые difficulty/familiarityRank, одинаковые у canonical
и всех алиасов. featureCode остаётся в SQLite, поле в City не добавляется.
Нормализованные ключи, игровые буквы и UTF-16 диапазоны проверяются по
InMemoryPlayerCitiesLookup и правилам ядра; второго нормализатора нет.

CatalogSnapshotTest проверяет весь выпуск (счётчики приведены выше), а также
независимые малые примеры: ID `9000000000`, омонимы «Москва», алиас «Столица»
с другой первой буквой и диапазон последней буквы `[6,7)` относительно алиаса.
Некорректный снимок не публикуется. Ни ранги, ни difficulty не пересчитываются.

## Владение, чтение и движок

Application owner хранит один AndroidCatalogProvider, созданный с applicationContext.
Вызов getOrOpen выполняется на рабочем потоке и готовит снимок один раз.
Одновременные вызовы используют общий Ready; ошибки/отмена не кэшируются.
Подготовка копирует asset в собственный временный файл, проверяет его до rename,
затем открывает `noBackupFilesDir/catalog/cities-<sha>.sqlite` только для чтения.
Повреждённая копия восстанавливается, старые выпуски и посторонние файлы сохраняются.

Пример синхронной композиции на worker (импорты из domain.engine/model и data.catalog):

```kotlin
val provider = AndroidCatalogProvider(applicationContext) // хранить между партиями
val catalog = provider.getOrOpen(cancellationSignal)
val engine = catalog.newEngine()
val config = catalog.sessionConfig(Difficulty.Hard)
val result = catalog.execute(
    engine,
    EngineCommand.Start(CommandHeader("start-1", "session-1", 0), config),
    cancellationSignal,
)
// Повтор доставки: тот же commandId и та же команда; новую команду делать с текущей revision.
```

`playerLookup` делегирует подготовленному InMemoryPlayerCitiesLookup: exact/fuzzy
не выполняют SQL. `gameplayLookup` читает сохранённые показатели из карты.
`aiStore` открывает один Cursor на обход canonical, фильтрует язык/букву/порог,
а used IDs исключает AIMovePlanner. City берётся из того же кэша; N+1-запросов нет.
Для первого AI-хода используется отдельный SQL без firstLetter. Порядок строк
не фиксируется; равный seed с эталоном не обещает одинаковый выбранный ID.

`catalog.read(signal) { ... }` устанавливает сигнал на время синхронной области
в текущем потоке; вложенная область восстанавливает прежний сигнал в finally.
Главный поток запрещён. Native OperationCanceledException преобразуется в JVM
CancellationException до границы GameEngine. Отмена и ошибка источника не равны
пустой выдаче; внутри команды ядро сохраняет прежний snapshot. `execute` не
проверяет отмену после commit и не превращает уже полученный Applied в отмену.

`catalog.close()` вызывается владельцем на worker после завершения всех чтений,
не после каждого хода/партии. Активные чтения дают CatalogBusyException; после
закрытия порты дают CatalogClosedException. Provider затем может открыть новый
bundle. Геттеры версий — готовые значения без IO. Длительная блокировка catalog
вокруг engine.execute не удерживается; синхронная область не является будущим
асинхронным UI-координатором.

Примеры проверяются CatalogLifecycleTest/CatalogAdaptersTest: восстановление,
конкурентность, guard, отмена/освобождение Cursor, parity и партия с настоящим asset.
Игровые экраны, сохранение партий/рекордов и консольный JVM-launcher в этап 7 не входят.

Подключение выпуска, известные пропуски и откат описаны в [заметке активации](docs/catalog-activation-pplc-ppla-review-v1.md).
Измерения в docs/stage7-catalog-performance.md и stage7-measurements относятся к прежнему stage3-difficulty-v1 и не измеряют новый файл.
После обновления APK требуется новое открытие каталога/перезапуск приложения; уже открытый снимок не меняется посреди партии. Очищать данные приложения не нужно.
## Этап 14: утверждённое меню и изолированный прототип

Пользователь утвердил iteration-001. Штатный MenuScreen переиспользует тот же
MainMenuContent под локальной MenuDesignTheme. Его значения/доступность/повторы
и события приходят из существующего AppSessionState и координатора. Штатный
«Старт» создаёт настоящую партию, «Рекорды» открывают прежнюю таблицу, крестик
закрывает Activity без диалога, системная Back передаётся системе. Четыре уровня
останавливаются на краях; язык только русский, обе его стрелки отключены.
Выбор немедленный, запись остаётся асинхронной FIFO, Start не ждёт её завершения.
Прототип использует отдельную debug Activity без GameViewModel, БД и DataStore.
Тема ограничена меню, остальные экраны не меняются.

Russo One Regular поставляется локально, включая кириллицу, без runtime-загрузок.
Источник: https://github.com/google/fonts/tree/main/ofl/russoone
Файл: `app/src/main/res/font/russo_one_regular.ttf`; лицензия SIL OFL 1.1:
`app/src/main/res/raw/russo_one_license.txt` (сведения об авторстве внутри).

Запуск из корня проекта, PowerShell (serial выбирать явно):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
& $adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s emulator-5554 shell am start -S -n com.cosmicpickle.citychain/.design.MainMenuPrototypeActivity --es fixture ready --ei difficulty 0
```

`difficulty`: 0–3 = Легкая/Средняя/Сложная/Эксперт. Фикстуры: `ready`,
`loading`, `read-error`, `saving`, `write-error`, `starting`, `start-error`,
`start-cancelled`. Параметры считываются при новом запуске Activity; `-S`
останавливает прежний процесс. Изменения сложности здесь только локальные,
«Старт»/«Рекорды» записывают событие в logcat (`MenuPrototype`), крестик
закрывает host, retry возвращает Ready. Никакая настоящая партия не создаётся.

Базовый AVD: CityGame_API_24, 1080×1920 px, 420 dpi, portrait, fontScale=1.
На API 24 панель навигации остаётся чёрной для читаемости светлых системных
кнопок; белый фон приложения и статусная область не подделывают системные значки.
Проверки увеличенного текста: fontScale 1.3/2.0 и landscape; после ручной
проверки вернуть прежние настройки устройства.

Скриншот (не использовать текстовый конвейер PowerShell для PNG):

```powershell
$preview = 'build/design-previews/stage_14/iteration-001'
New-Item -ItemType Directory -Force $preview | Out-Null
& $adb -s emulator-5554 shell screencap -p /sdcard/stage14-menu.png
& $adb -s emulator-5554 pull /sdcard/stage14-menu.png "$preview/main-menu-ready.png"
& $adb -s emulator-5554 shell rm /sdcard/stage14-menu.png
```

Рядом сохранять metadata.json: номер итерации, reference SHA-256, revision и
незакоммиченные изменения, AVD/API/serial, px/dpi/fontScale/locale/orientation,
insets/IME, fixture, изменения и команду запуска. Для следующего review увеличивать
номер итерации; утверждённые эталоны позднее сохраняются в ui-design/approved/stage_14.

Проверки прототипа:

```powershell
$env:ANDROID_SERIAL = 'emulator-5554'
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.design.MainMenuPresentationTest'
```

Проверяются порядок/равная ширина, callbacks и края селекторов, отключённый язык,
состояния и retry, заголовок/семантика, минимальные touch targets, крупный шрифт,
локальные кириллические глифы и лицензия. Скриншот не заменяет review и проверку
TalkBack. Подключение и регрессии настоящего меню выполняются после утверждения.

Первая итерация: 7 UI-тестов успешно; debug/release-сборки успешны;
lintDebug — 0 ошибок и 20 предупреждений. Подписи #626262 на белом имеют
контраст 6.10:1, чёрный/белый — 21:1. На текущем AVD TalkBack не установлен:
ручное озвучивание не проверено, семантика проверена UI-тестами и XML-деревом.
Эталон и подтверждение: `ui-design/approved/stage_14/` в корне проекта.

Запуск настоящего приложения после сборки и установки APK:

```powershell
& $adb -s emulator-5554 shell am start -S -n com.cosmicpickle.citychain/.MainActivity
```

Проверки подключённого меню:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.session.MenuActivityTest,com.cosmicpickle.citychain.session.MenuScreensTest,com.cosmicpickle.citychain.design.MainMenuPresentationTest'
```

Контрольный снимок штатного меню сохраняется отдельно в
`build/design-previews/stage_14/integrated/`; утверждённый исходник не перезаписывается.

Подключение проверено: 50 app unit tests и 18 UI-тестов прошли, debug/release APK
собраны, lintDebug — 0 ошибок/20 предупреждений. Область приложения на контрольном
Ready-снимке совпадает с утверждённым эталоном: 0 отличающихся пикселей; системные
часы и панель навигации исключены. Проверка сообщения ошибки обнаружила сдвиг
кнопок: исправлен layout, исходная регрессионная проверка сохранена и проходит.
Код остальных экранов и координатора не менялся. Debug-host отсутствует в release.

## Этап 15: прототип таблицы рекордов

Пользователь утвердил iteration-001; штатный HighScoresScreen подключён к тому же
HighScoresContent. Изолированный debug HighScoresPrototypeActivity сохранён для
дальнейших визуальных проверок и не входит в release.
HighScoresContent получает готовый снимок Loading/Error/Ready и callbacks; не
сортирует, не отсекает записи, не объединяет дубли и не вызывает хранилища.
Прототип использует существующие MenuDesignTheme и локальный Russo One.

Общая CitiesTopAppBar выделена из меню с сохранением его размеров/семантики:
для рекордов добавлена стрелка «В главное меню», для меню стрелки по-прежнему нет.
Игра, диалоги, координатор и штатное чтение/сохранение рекордов не менялись.
Исходные параметры списка: поля 28 dp, вертикальные поля 24 dp, строки минимум
48 dp, имя/очки 20/26 sp, место 14/20 sp. В узком режиме имя и полные очки
располагаются на отдельных строках; увеличенный текст не заменяется многоточием.

Запуск из корня проекта, PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$env:ANDROID_SERIAL = 'emulator-5554' # выбрать фактический serial
.\gradlew.bat :app:assembleDebug
& $adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s emulator-5554 shell am start -S -W -n com.cosmicpickle.citychain/.design.HighScoresPrototypeActivity --es fixture ready
```

Фикстуры: `ready` (10 starters), `duplicates`, `extreme` (12 букв и Long.MAX_VALUE),
`loading`, `error`, `updated`. Выбираются extra `fixture` при новом запуске.
Retry локально показывает Loading, затем Ready; стрелка/крестик закрывают host
и логируют разные события Back/Close с тегом HighScoresPrototype. Репозиторий,
ViewModel, каталог и движок не создаются; реальные пользовательские данные не меняются.

Проверки прототипа и сохранения утверждённого меню:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.design.HighScoresPresentationTest,com.cosmicpickle.citychain.design.MainMenuPresentationTest'
```

Снимки: `build/design-previews/stage_15/iteration-001/` в корне проекта, рядом
metadata.json с fixture, hash источника/APK, AVD/API/serial, px/dpi/fontScale,
locale/orientation/insets/IME и командой запуска. Новые review — новые номера
итераций; утверждённый PNG позднее сохраняется в ui-design/approved/stage_15.
PNG получать через `adb shell screencap -p /sdcard/stage15.png` и `adb pull`,
не через текстовый конвейер PowerShell. Временные параметры AVD после проверки
возвращаются к исходным. Политика Back/реальная Room-доска проверяются при подключении,
не имитируются внутри прототипа. Эталон и решение пользователя находятся в
`ui-design/approved/stage_15/` в корне проекта.

Первая итерация: 8 новых UI-тестов таблицы и 7 UI-тестов меню прошли;
debug/release APK собраны, lintDebug — 0 ошибок/20 предупреждений.
В области приложения меню после выделения общей панели совпало с эталоном
этапа 14 (0 отличающихся пикселей). Контрольные PNG включают fontScale 1.3/2.0,
Long.MAX_VALUE и landscape с прокруткой к последней строке. Все параметры
эмулятора после проверки восстановлены. TalkBack на AVD не установлен:
ручное озвучивание не проверено, семантика проверена инструментально.

Штатная таблица использует AppSessionState.highScores и прежние callbacks,
ScoresBackHandler не дублируется. Стрелка и Back без IME возвращают меню,
крестик закрывает Activity без диалога; первый Back при IME только скрывает её.
Loading/Error/retry и обновления отражают настоящий источник, UI не вызывает
qualifies/save, не сортирует и не дублирует владение доской.

Проверки подключённого экрана:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.session.MenuScreensTest,com.cosmicpickle.citychain.session.MenuActivityTest,com.cosmicpickle.citychain.design.HighScoresPresentationTest,com.cosmicpickle.citychain.design.MainMenuPresentationTest'
```

Контрольные снимки штатной таблицы — в `build/design-previews/stage_15/integrated/`.
Для сравнения сохраняются одинаковые данные и параметры; пользовательские записи
ради эталона не очищаются. При других реальных данных использовать отдельно
обозначенную тестовую базу для сравнения и smoke MainActivity с фактической доской.

Подключение завершено: 50 unit tests и все 26 уникальных UI-сценариев проверены
успешно (один сценарий Room повторён после замены устаревшего текстового поиска
на проверку места/имени/очков объединённой строки). Debug/release APK собраны,
lintDebug — 0 ошибок/20 предупреждений. Таблица и меню в области приложения
совпадают с утверждёнными эталонами: 0 отличающихся пикселей, системные панели
исключены. Release не содержит debug-host/фикстуры; шрифт и лицензия проверены
по содержимому, поскольку AAPT сокращает пути ресурсов. Ручной TalkBack остаётся
непроверенным из-за отсутствия пакета на AVD.

## Этап 16: прототип игрового экрана

`GamePrototypeActivity` — самостоятельная debug-оболочка: она не создаёт движок,
БД или ViewModel и не принимает введённые города. Submit/Hint/Clear/Retry/Back/Close
записываются как различимые UI-события в logcat (`GamePrototype`); только черновик
редактируется локально. Штатный GameScreen будет подключён после явного утверждения
снимков с открытой и закрытой клавиатурой. Общий GameContent уже предназначен для
повторного использования, данные и все команды поступают извне.

Первая итерация использует общую CitiesTopAppBar и локальную MenuDesignTheme:
Russo One, белый фон, чёрные рамки, подчёркнутый исходный LetterRange, история
24/30 sp, полный Long-счёт 32/40 sp, сообщения и ввод 18/24 sp. Горизонтальные
поля 28 dp, вертикальные интервалы 24 dp (Full) и 8 dp (Compact), действия ≥48 dp.
Чёрный/белый дают контраст 21:1; вспомогательный #626262/белый — 6.10:1.

История содержит все сыгранные имена без авторских подписей и имеет собственную
прокрутку в конечном двухстрочном окне. Позиция ключуется sessionId и сохраняется
при recreation; каждый append прокручивает к последнему ходу, изменения черновика,
подсказки или IME не сбрасывают ручной просмотр. Перенос длинных имён увеличивает
высоту двух слотов; исходный диапазон выделения не пересчитывается.

Тело измеряет реальные компоненты один раз в одном Layout, сохраняя единственный
редактор/его InputConnection. Insets потребляются корневым Column, панель закреплена.
С открытой IME: Compact → CompactWithoutScore → ScrollWithoutScore, выбирается первый
помещающийся вариант по высоте viewport. Внешний scroll имеет нулевой диапазон, пока
содержимое помещается. Скрытый score не размещается в layout и не является доступной
целью. При закрытой IME счёт возвращается; для низкого viewport допускается ScrollWithScore.
Внешняя прокрутка независима от истории; bringIntoView показывает сфокусированный
редактор, не вызывая клавиатуру и не захватывая фокус. Поле остаётся enabled в busy,
но callbacks правки/очистки/подсказки/подтверждения проверяют логические gates.
Подсказка лишь подставляет название, отправка остаётся отдельным действием.

Запуск из корня проекта (PowerShell):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SERIAL = 'emulator-5554'
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
.\gradlew.bat :app:assembleDebug
& $adb -s $env:ANDROID_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s $env:ANDROID_SERIAL shell am start -S -W -f 0x10008000 -n com.cosmicpickle.citychain/.design.GamePrototypeActivity --es fixture ready
```

Фикстуры: ready, long-history, hint, no-match, wrong-letter, busy, retry, long-content.
Клавиатура открывается нажатием на поле; начального autofocus нет. Флаги NEW_TASK и
CLEAR_TASK дают чистый запуск фикстуры без восстановления прежнего фокуса Android.
Если аппаратная
клавиатура мешает показу IME, временно включить `show_ime_with_hard_keyboard`, сохранив
и затем восстановив исходное значение. PNG снимаются настоящим screencap/pull в
`build/design-previews/stage_16/iteration-NNN/`; metadata фиксирует IME и геометрию.

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.design.GamePresentationTest'
```

Первая демонстрация: 51 модульный тест и 7 новых UI-сценариев прошли, debug APK
собран, lintDebug — 0 ошибок/20 предупреждений. UI-проверки включают реальные IME,
покадровый контроль отсутствия hide при hint/submit/busy/reflow, отказ от запрещённых
правок, явное скрытие и поздние обновления, историю/recreation и измеренные границы
режимов. Для чистого debug-старта фокус получает пустое полотно, а не редактор;
после нажатия пользователя фокус остаётся у того же редактора при адаптации.
Это не новый обработчик Back или игровая логика.

Снимки/metadata первой итерации находятся в `build/design-previews/stage_16/iteration-001/`.
Настоящая LatinIME на AVD использует английскую раскладку; язык игры русский.
Контрольные состояния включают fontScale 1.3/2.0 и landscape. При внешнем scroll
часть истории/сообщения может оказаться выше viewport: прокрутка возвращает её,
а активный ввод остаётся над IME. На API 24 после смены системного fontScale
иногда получалась чёрная поверхность IME при HAS_DRAWN; контрольные снимки
пересняты после повторного открытия настоящей клавиатуры, пиксели не редактировались.
Ручной TalkBack не проверен: пакет отсутствует, семантика проверена UI-тестами.

Ожидается отзыв пользователя по обоим основным PNG. GameScreen пока использует
прежний вид; подключение и интеграционные проверки идут после визуального утверждения.

Iteration-002 по правкам пользователя: история 28.8/36 sp (+20%), счёт 44.8/56 sp
(+40%), текст сообщений и подсказки #626262 (контраст с белым 6.10:1), подтверждение
квадратное 48×48 dp с прямыми углами. Высота строк увеличена вместе со шрифтом;
приоритет адаптации и входные gates сохранены. Debug-сборка и все 7 UI-сценариев
повторно прошли (`build/stage16-iteration002-tests.log`). Снимки этой версии —
`build/design-previews/stage_16/iteration-002/`. Визуальное утверждение ещё ожидается.

Iteration-003: исходная игровая буква красная (#B3261E), подчёркивание сохраняется.
Подпись поля постоянно размещается на верхней рамке и использует #626262 как
сообщения, включая пустое поле без фокуса. Для этого стабильный OutlinedTextField
имеет отдельную неподвижную надпись на белом фоне; её половина измеренной высоты
задаёт верхний отступ рамки при любом fontScale. Доступное имя принадлежит редактору,
декоративная надпись не дублируется в озвучивании. Положение проверено UI-тестами
до ввода, после заполнения/очистки и при IME; все 7 сценариев прошли
(`build/stage16-iteration003-tests.log`). PNG/metadata — в `iteration-003/`.

Iteration-004: эффект отдаления истории. Последний принятый город сохраняет
28.8/36 sp и исходные цвета; предыдущие используют 25.92/32.4 sp (90%), основной
и красный цвет смешиваются с белым на 10%. Ослабление одинаковое для всех ранних
ходов и не накапливается. Высота двух слотов и правила прокрутки сохранены.
Сборка и 7 UI-сценариев прошли (`build/stage16-iteration004-tests.log`).
Снимки обоих состояний IME и длинной истории — в `iteration-004/`.

Этап 16 подключён после утверждения iteration-004. Эталоны и решение находятся в
`ui-design/approved/stage_16/`. GameScreen использует тот же GameContent через
AppSessionState/прежние callbacks, GameHint-токены и единственный BackHandler.
Сохранены история, Long-score, сообщения, busy/edit/submit/retry gates и выход;
AppRoot/CompletionDialog/координатор/алгоритмы не изменены. Демонстрационный host
остаётся отдельным средством разработки и отсутствует в release.

Итог: 51 unit test и 30 уникальных UI-сценариев прошли с целевыми повторами;
debug/release APK собраны, lintDebug — 0 ошибок/20 предупреждений. В первом прогоне
один сценарий ввода завершился timeout ожидания, весь набор ввода затем прошёл;
обнаруженная проблема видимости retry исправлена и перепроверена. Шрифт/лицензия
и отсутствие debug-классов в release проверены. TalkBack вручную не проверен.

Контрольные снимки в `build/design-previews/stage_16/integrated/` получены через
настоящие MainActivity/AppRoot/координатор и изолированные тестовые порты, без очистки
пользовательских записей. Игра с закрытой/открытой IME, меню и таблица совпадают
со своими эталонами: 0 отличающихся пикселей в области приложения. Отдельный
GameRealCatalogTest проверяет MainActivity с текущим реальным каталогом.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_SERIAL = 'emulator-5554'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.session.GameInputActivityTest,com.cosmicpickle.citychain.session.CompletionActivityTest,com.cosmicpickle.citychain.session.GameScreenRenderingTest,com.cosmicpickle.citychain.session.GameRealCatalogTest,com.cosmicpickle.citychain.design.GamePresentationTest,com.cosmicpickle.citychain.session.GameApprovedSnapshotTest'
```

## main-game-screen-correction: изолированный прототип

`GameContent` по умолчанию сохраняет ApprovedStage16. Новый вариант включается
только параметром CorrectionPreview; GameScreen и AppRoot его пока не запрашивают.
Debug-host запускается отдельной командой, не создаёт БД/движок и записывает события:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SERIAL = 'emulator-5554'
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
.\gradlew.bat :app:assembleDebug
& $adb -s $env:ANDROID_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s $env:ANDROID_SERIAL shell am start -S -W -f 0x10008000 -n com.cosmicpickle.citychain/.design.GamePrototypeActivity --ez correction true --es fixture ready
```

Для прежнего прототипа опустить `--ez correction true`. Дополнительные fixture:
mixed-lines, mixed-reversed, three-lines, long-name, full-scroll, а также прежние
hint/no-match/busy/retry/long-history/long-content.

Квадрат измеряется по высоте рамки редактора, верхняя половина подписи резервируется
над обеими фигурами. OnSizeChanged обновляет только геометрию, сохраняя тот же
TextField. Боковые поля 28 dp и промежуток 8 dp общие.

CorrectionPlacement выбирает Stable (если старые координаты и равные края совместимы),
FullBalanced, CompactBalanced, WithoutScoreBalanced, затем FullScroll со счётом и
обычными интервалами. В помещающихся вариантах свободная высота равномерно распределена
между секциями и обоими краями, округление координат даёт погрешность не более 1 px.
Без IME возвращается обычное расположение. Insets потребляются корнем один раз.

PositionedCityHistory измеряет окно для трёх строк максимального текста и отступов,
вмещающее двухстрочное + однострочное имя, а также три однострочных. Строки имеют
естественную высоту; сверхдлинный элемент доступен внутренним scroll без ellipsis.
Текст измеряется при 28.8/36 sp; graphicsLayer масштабирует его в 1/1.1..1 вокруг
нижнего центра, не меняя переносы и измерения. Прогресс зависит от расстояния низа
видимого элемента до нижней границы viewport, нормированного на высоту одной строки;
ближайший имеет прогресс 1, ties разрешаются поздним индексом. Alpha .9..1 даёт прежнее
10% смешение с белым, включая красную букву. Геометрия читается в graphicsLayer,
а не пересоздаёт весь экран на каждом пикселе. Debug observer записывает кадры отдельно.
UI-позиция ключуется sessionId; каждый append следует к концу, остальные обновления
не сбрасывают ручной просмотр. Внешняя прокрутка не управляет внутренней.

CityKeyboardPolicy только в новом варианте делегирует исходный InputConnection,
устанавливая NO_SUGGESTIONS и снимая AUTO_CORRECT/AUTO_COMPLETE; interceptor запомнен,
обновляется лишь observer. KeyboardOptions также отключает autoCorrectEnabled.
Это запрос конкретной IME, а не изменение её глобальных настроек; игровая fuzzy-подсказка
остаётся отдельным действием. Пакет/фактические флаги записываются GameCorrectionInput.

Проверки прототипа:

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.design.CorrectionPresentationTest,com.cosmicpickle.citychain.design.GamePresentationTest'
```

Снимки новой итерации — `build/design-previews/main-game-screen-correction/iteration-NNN/`.
Пользователь утвердил iteration-001; рабочий GameScreen теперь явно выбирает то же
GamePresentation.CorrectionPreview. Default самого GameContent сохранён для воспроизведения
исторического прототипа stage_16. Подключение не меняет координатор, движок или правила выхода.

Первая проверенная итерация correction-preview:

- 53 модульных теста прошли. 20 уникальных UI-сценариев проверены успешно с целевыми
  повторами: 10 CorrectionPresentationTest, 7 прежних GamePresentationTest,
  2 CorrectionEvidenceTest и 1 GameApprovedSnapshotTest. Парные bounds при анимации
  IME читаются в одном UI-кадре; допуски геометрии не увеличивались.
- API 24, CityGame_API_24, 1080×1920, 420 dpi: рамка/квадрат 147×147 px по высоте,
  боковые поля 74 px. В открытой IME выбран WithoutScoreBalanced: top/bottom 39 px,
  поле и квадрат y=833..980, IME начинается y=1019. Увеличенное окно истории требует
  этой ступени на данном AVD; сохранение счёта сначала проверяется измерением.
- LatinIME 7.0: реальный EditorInfo inputType=540673 (0x84001), imeOptions=33554438
  (NO_FULLSCREEN + Done). Сняты AUTO_CORRECT/AUTO_COMPLETE, установлен NO_SUGGESTIONS,
  сохранены текстовый класс и capitalization. Реальными клавишами набрано `Teh `:
  автозамены и непустых словарных кандидатов нет. Пустая служебная полоса IME остаётся.
- Кириллица и composing/commit проверены через реальный InputConnection. Busy/hint/
  submit/reflow проверены с покадровым наблюдением IME; явное скрытие не отменяется
  поздним обновлением. Ручной TalkBack не проверен: пакет отсутствует на AVD.
- Сохранены 9 PNG промежуточной прокрутки и history-frames.json с индексами/offset/
  progress/scale/alpha. Крайние частично видимые строки обрезаются viewport как при
  обычном scroll, их полные имена доступны прокруткой, ellipsis не используется.
- Крупный текст 1.3/2.0 и landscape проверены с настоящей IME. В FullScroll счёт
  остаётся в содержимом, активный редактор приведён над IME. Шрифты не уменьшались.
- Debug-сборка и lintDebug успешны: 0 ошибок/20 предупреждений. Временные настройки
  font_scale/show_ime_with_hard_keyboard/rotation восстановлены.
- Прежняя рабочая игра, снятая через production wiring с изолированными портами,
  совпала с эталоном stage_16 без/с IME: 0 отличающихся пикселей в области приложения.

Логи в build/: correction-tests.log, correction-verified.log, correction-geometry.log,
correction-evidence-final.log, correction-lint.log. Первые два сохраняют историю
неудачного компилирования теста и несинхронных замеров; итоговые повторы успешны.
Основные PNG/параметры/кадры находятся в
`build/design-previews/main-game-screen-correction/iteration-001/`, прежний вид —
в `.../baseline/`. Ни snapshot-build, ни результаты тестов не означают утверждение.

Результат подключения main-game-screen-correction после пользовательского утверждения:

- Эталон, решение и параметры: `ui-design/approved/main-game-screen-correction/`.
  Исходные stage_16 и общий план не изменены. Рабочая игра использует новые геометрию,
  позиционную историю и локальный запрос к IME; те же callbacks и gates сохранены.
- 53 app unit tests прошли, включая GameInputTest. Проверены 33 UI-сценария:
  GameInputActivityTest, GameScreenRenderingTest, CorrectionPresentationTest,
  GameRealCatalogTest, CompletionActivityTest и GameApprovedSnapshotTest.
  В общем запуске 32/33 успешны; один тайм-аут ожидания LevelWin в сценарии с настоящим
  DataStore не повторился в двух целевых запусках. Логи сохранены в build/correction-integration.log,
  correction-final-check.log и correction-snapshot-final.log. Правила или assertions
  завершения ради повторов не менялись.
- GameRealCatalogTest запустил MainActivity с настоящей SQLite-базой, проверил fuzzy-hint,
  принятие человеческого хода, ответ AI и отмену выхода. Снимки сравнения получены через
  тот же MainActivity/AppRoot/GameScreen с изолированными портами и полной историей
  «Киев / Волгоград / Днепр» (fixture three-lines), без записи пользовательских рекордов.
- Контрольные PNG/геометрия/IME/metadata: `build/design-previews/main-game-screen-correction/integrated/`.
  Закрытая игра, меню и рекорды: 0 различий пикселей приложения с соответствующими эталонами.
  Открытая игра: 285 пикселей чёрного курсора на белом фоне (x=116..120,y=878..934),
  иных различий нет. PNG не редактировались. Системные часы и панели исключены из сравнения.
  Рамка и квадрат y=833..980, внешние отступы 39/39 px; inputType=0x84001.
- Debug/release собраны; lintDebug: 0 ошибок, 20 предупреждений. APK release не содержит
  debug-прототипов, GameFixtures или test-host в manifest/DEX. Упакованные Russo One и
  SIL OFL проверены по SHA-256, даже при сокращённых именах res/CN.ttf и res/69.txt.
  Отчёты: build/correction-release-manifest.txt, correction-release-dex.txt,
  correction-release-resources.json. Ограничения сторонних IME и отсутствие TalkBack
  на AVD остаются описанными выше. Временные настройки восстановлены.

Запуск основного приложения с обновлённым экраном:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
$serial = 'emulator-5554' # заменить на serial телефона из adb devices
.\gradlew.bat :app:assembleDebug
& $adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s $serial shell am start -W -n com.cosmicpickle.citychain/.MainActivity
```

## main-game-screen-ime-resize — утверждённая компоновка

Пользователь утвердил iteration-001; рабочий GameScreen и debug-прототип используют
один ImeResizeLayout. Прежние GameLayout/CorrectionLayout, closedPlacement и ветки
ApprovedStage16/CorrectionPreview удалены вместе с тестами только старой политики.
Исторические эталоны сохранены. Флаги correction/resize больше не выбирают алгоритм;
`--ez resize true` в приведённой команде можно опустить.

Настройки используют тот же `datastore/last_game_settings.preferences_pb`. Добавлены
nullable Int `imeAvailableHeightPx` и `baseAvailableHeightPx`: завершённое измерение
A и C обновляют первое, только A — второе. Отсутствующий, неверно типизированный или
неположительный ключ читается как null, без перезаписи старых difficulty/language.
Высоты не входят в LastGameSettings/SessionConfig и не сохраняют партию.

SettingsStorage создаёт SharedSettingsRepository с одним eagerly loaded снимком
на process-scope. Проекция `settings` выдаёт только изменения игровых настроек,
отдельный ImeLayoutCachePort — состояние высот. Расчёт UI читает память, не DataStore.
Запись кэша обновляет память сразу и поступает в последовательную очередь с версией:
в A оба ключа изменяются одним edit, C сохраняет base. Edit затрагивает только
ключи кэша. Запись сложности/языка не заменяется снимком всех preferences.
Повтор пары не пишет на диск; поздняя эмиссия старого дискового снимка не откатывает
собственные обновления памяти. Ошибка оставляет UI актуальным и попадает в error
состояния кэша без игрового диалога/бесконечного retry. Смерть процесса до окончания
записи может оставить прежние значения на диске. Владелец один, API — единственный
писатель принадлежащих ему ключей.

ImeResizeController принадлежит host за пределами GameContent. ImeResizePolicy —
чистый расчёт в пикселях безопасного тела под разделителем: без базы область равна
верхним floor(2*H0/3), с пригодной A — сохранённой высоте. Текст/карусель/действия не
масштабируются ради fit; минимальный интервал 8 dp. При нехватке исходных 2/3 полное
содержимое остаётся прокручиваемым. Hime — реально уменьшенное тело, IME повторно
не вычитается. База выше H0 либо не вмещающая текущие размеры не применяется.

- A: всё помещается, целевая область Hime становится базой и остаётся после скрытия.
- C сохраняет все секции и независимую прокрутку истории. Шкала закреплена, пока под ней
  помещается строка ввода с минимальными отступами. При меньшей высоте прокручивается всё тело.

Шкала показывает фактический баланс и цель исходной сложности из game_rules.xml.
При первом достижении цели открывается диалог победы на уровне. После продолжения
на Hard знаменатель сохраняется. Поиск на более высокой сложности действует один ход.
Если даже на Hard нет ответа, открывается полная победа с возможностью сохранить
фактический счёт. Заполнение ограничено 100%.
Подпись слева и полный счёт с целью справа находятся внутри шкалы. При нехватке
ширины шрифт уменьшается с 18 до 14 sp с учётом пользовательского масштаба,
затем числа переносятся. В светлой и тёмной темах цвет букв меняется по границе заливки.
В портрете доступная экономия высоты увеличивает промежуток после истории,
в альбомной ориентации — под шкалой справа. При нехватке высоты добавка сокращается.
Числа обновляются сразу. Заливка движется к новому значению за 400 мс в обе стороны.
Следующий ход меняет направление от текущей видимой позиции.
Сумма изменения движется вниз и затухает за секунду. Множитель находится справа от сообщения.

Интервалы и занимаемое очками место меняются плавно за 200 ms; редактор остаётся тем
же элементом композиции. Видимость/слоты не создают другой TextField. Переход можно
прервать новым target. После C внешний scroll возвращается к базовому положению.
Настройка `observationsEnabled` отключает наблюдения при неигровом модальном окне;
в AppRoot наблюдения отключаются на всё время диалога/неигрового маршрута. На API 24 завершённым считается
размер, не изменявшийся 350 ms по нативному `View.postDelayed`, с отменой callback при
новом viewport. Compose animation clock не ускоряет этот таймер. Во время проверки
обнаружено, что обычный coroutine delay в Compose-тесте принимал промежуточную A;
это исправлено, окончательные снимки подтверждают B(785)/base=null после первого открытия.

В debug GamePrototypeActivity используется ViewModel с PreviewImeCache, без обращения
к production DataStore. `--ei baseHeight 1000` моделирует уже загруженную A;
`--ei availableHeight 785 --ei closedHeight 1560` задаёт контролируемую открытую
область, без настоящей системной клавиатуры. Такие PNG помечены controlled=true.
Нормальный запуск без этих override измеряет настоящую IME. Кэш не гарантирует размер
ещё не открытой или заменённой клавиатуры; новый реальный замер имеет приоритет.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SERIAL = 'emulator-5554'
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
.\gradlew.bat :app:assembleDebug
& $adb -s $env:ANDROID_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s $env:ANDROID_SERIAL shell am start -S -W -n com.cosmicpickle.citychain/.design.GamePrototypeActivity --ez resize true --es fixture three-lines
```

Проверки: 58 app unit tests прошли, включая 3 ImeCacheRepositoryTest с настоящим
временным DataStore (900→600→новый владелец = 600/900), очередью/дедупликацией,
конкуренцией со сложностью, поздней эмиссией, ошибкой и отменой. Два ImeResizePolicyTest
проверяют реальные границы и восстановление базы. Логи: build/ime-resize-unit.log,
ime-resize-verified.log. Целевые UI-проверки: ImeResizePresentationTest (4),
SettingsStorageTest (2), ImeResizeEvidenceTest (1); проверены геометрия, A/B/C/возврат,
recreation, native IME/фокус/EditorInfo/composition кириллицы, busy/gates, история/append,
крупный текст 2.0 и оригинальные диапазоны букв. Старые независимые тесты не удалены.

Снимки/покадровые положения/параметры: `build/design-previews/main-game-screen-ime-resize/iteration-001/`.
API 24, CityGame_API_24, 1080×1920 px, 420 dpi, portrait, fontScale 1.0. Реальная IME:
LatinIME 7.0/English QWERTY, открытое тело Hime=785, сценарий B; исходное H0=1560,
T0=1040. Контролируемая A=1000 сохраняется после B=785 и C=500 и после recreation;
PNG A open/closed/reentry имеют одинаковую геометрию. Переход записан в transition-00..06.
Чёрный/белый 21:1, серый #626262/белый 6.10:1; действия не меньше 48 dp.
TalkBack на AVD не установлен, ручная озвучка не проверялась. Глобальные настройки
IME/fontScale/rotation не меняются прототипом; временный show_ime_with_hard_keyboard
в тестах восстанавливается. Утверждение и эталоны: `ui-design/approved/main-game-screen-ime-resize/`.

После подключения GameViewModelFactory передаёт общий ImeLayoutCachePort из того же
SettingsStorage в GameViewModel; MainActivity передаёт его в AppRoot, который владеет
ImeResizeController вне GameContent. Отдельная проекция высот не изменяет игровые
настройки/токены. Standalone previews и изолированные test-host используют memory-port.
GameContent имеет только новое размещение, прежний PlayedHistory также удалён;
позиционная карусель, EditorInfo, квадрат и подпись переиспользуются.

Финальные проверки подключения:

- 56 app unit tests прошли. До удаления старой политики их было 58: удалены только
  GameLayoutTest и старый тест порогов CorrectionPolicyTest; positionalZoom сохранён.
- Проверены 43 уникальных UI-сценария. В общем запуске 40 успешны; два теста крупного
  шрифта ожидали окончательное положение до завершения новой C-прокрутки, один тест
  повторного города нажимал на перемещающийся входной квадрат. Исправлено ожидание
  полного квадрата и стабильных bounds перед настоящим touch; допуски/бизнес-assertions
  не ослаблены. Целевой повтор этих 3 тестов прошёл. Логи:
  build/ime-resize-integration.log и build/ime-resize-targeted.log.
- ImeCacheIntegrationTest использует настоящий временный DataStore и штатный
  MainActivity/AppRoot/GameScreen через изолированный test-host: контролируемая A=1000,
  реальная IME даёт B=785, наблюдение C=500 не заменяет базу. Новый владелец DataStore
  восстанавливает 500/1000 и прежнюю геометрию; Hard сохраняется. Обновление кэша не
  меняет actionToken/session; диалог рекорда не пишет измерения игрового тела.
- GameRealCatalogTest проверил настоящую MainActivity с каталогом, fuzzy-подсказку,
  ход человека/AI, счёт и отмену выхода. CompletionActivityTest проверил прежние правила
  клавиатуры/Back/выхода/рекордов. Пользовательские записи не очищались для сравнения.
- В `build/design-previews/main-game-screen-ime-resize/integrated/` находятся настоящие
  PNG/геометрия/IME/metadata рабочего экрана с полной историей «Киев / Волгоград / Днепр».
  Закрытая игра, меню и рекорды: 0 различий в области приложения. Открытая игра:
  285 пикселей курсора (x=116..120,y=878..934), прочих различий нет; проверены оба цвета
  чёрный/белый, PNG не редактировались. Системные часы/панели исключены из сравнения.
- Debug/release собраны, lintDebug: 0 ошибок/20 предупреждений. Release manifest/DEX
  не содержат debug/test-host/fixtures; локальный Russo One и SIL OFL сверены по SHA-256
  внутри APK. Отчёты: build/ime-resize-release-manifest.txt, ime-resize-release-dex.txt,
  ime-resize-release-resources.json. Настройки эмулятора восстановлены. Ограничение
  сторонних IME и отсутствие ручного TalkBack остаются описанными выше.

Для обычной игры после установки APK запускать `.MainActivity` вместо debug-прототипа.

### Подписи истории: dummy-text-in-history-carousel

Итерация 001 утверждена пользователем 2026-11-12. Основной игровой экран и debug-прототип
используют общий PositionedCityHistory без переключателя старого/нового вида.
Под каждым городом выводится одинаковая подпись «Страна»: Russo One 14/20 sp,
onSurfaceVariant #626262, промежуток 4 dp. Это визуальная заглушка без чтения country_names.
Высота истории измеряется для двух однострочных городов с подписями. Длинные города
переносятся целиком и доступны прокруткой; весь список ходов сохраняется. Масштабирование,
затухание и доступность объединяют город с подписью. Выделение игровой буквы сохраняется.
Padding сообщения/подсказки: 9,6 dp вместо 12; минимум кликабельной подсказки — 48 dp,
поэтому короткая строка может не стать ниже. Политика IME и ключи DataStore прежние.

Утверждённые материалы: ui-design/approved/dummy-text-in-history-carousel/.
Проверки и ограничения описаны в openspec/changes/dummy-text-in-history-carousel/iteration-001.md.
Снимки подключённого экрана: build/design-previews/dummy-text-in-history-carousel/integrated/.

### Страны в принятой истории

City.countryNames хранит необязательную неизменяемую карту полных названий страны
по строковым кодам языка. Android CatalogSnapshot читает country_names один раз при
подготовке каталога в worker-контексте с отменой. Точная выдача/алиасы и AI используют
City из того же снимка. Дополнительных SQL-запросов на город или при прокрутке нет.
Отсутствующий перевод не удаляет город, существующая валидация повреждений сохраняется.
GameScreen передаёт в PlayedCity страну из Move.city: язык хода → en → countryCode → «—».
Выбор города по ID и сыгранное имя/диапазон игровой буквы сохраняются. Импорт, asset,
схема SQLite и игровые алгоритмы не изменяются; ядро по-прежнему не зависит от Android.

Подписи используют одну строку и буквальный суффикс `...` при нехватке ширины.
CountryCaption измеряет текущий шрифт/ширину до эффекта scale; полное название сохраняется
для доступности. Размер окна не зависит от длины страны. Сокращение пересчитывается
при смене ширины или fontScale. Обычный TextOverflow.Ellipsis не используется, поскольку
он даёт U+2026 вместо трёх точек. Снимки новой итерации и metadata:
build/design-previews/add-country-name-under-city-name-in-history-carousel/iteration-001/.
Отчёт: openspec/changes/add-country-name-under-city-name-in-history-carousel/iteration-001.md.
На API 24 прошли 21 адресная Android-проверка, 146 тестов ядра и 3 JVM-проверки
отображения страны/сокращения; debug-сборка успешна. Новые эталоны ожидают визуальной
оценки пользователя; ранее утверждённые PNG не заменены.

### Ландшафтная компоновка главного меню

Итерация landscape-orientation-components-layout утверждена пользователем 2026-11-13.
MainMenuContent автоматически выбирает компоновку по текущей ориентации:
в ландшафте сложность слева и язык справа занимают равные доли одной строки
с промежутком 14 dp. «Старт» и «Рекорды» сохраняют полную ширину; портретная
компоновка прежняя. Временный переключатель debug-прототипа удалён.

Значения ландшафтных селекторов измеряются текущим шрифтом и сокращаются до
максимального помещающегося префикса с буквальным `...`; доступное значение полное.
Области стрелок остаются 48×48 dp. При крупном шрифте доступна прежняя прокрутка.
Общий чистый алгоритм shortenWithDots также используется CountryCaption,
поведение подписей стран сохранено. Поворот не создаёт событий выбора или записи;
состояние и асинхронное сохранение по-прежнему принадлежат coordinator/ViewModel.

Утверждённые PNG/metadata: ui-design/approved/landscape-orientation-components-layout/iteration-001/.
Контрольные снимки MainActivity и журналы: build/design-previews/landscape-orientation-components-layout/integrated/.
Отчёт: openspec/changes/landscape-orientation-components-layout/iteration-001.md.
После подключения прошли 22 адресных Android UI-теста и 10 JVM-тестов;
debug APK и test APK собраны. Проверены поворот при отложенной записи,
немедленный старт с актуальной сложностью и штатная MainActivity с каталогом.

### Ошибки записи необязательных настроек

При ошибке фоновой записи настроек меню не показывает сообщение или кнопку повтора.
Текущий выбор сложности остаётся в coordinator/ViewModel, используется при Start
и при возврате из игры. Следующее изменение сохраняется обычной очередью; ошибка
не запускает автоматический цикл повторов. Ошибки чтения настроек и запуска игры
по-прежнему отображаются с соответствующими действиями.

При ошибке записи imeAvailableHeightPx/baseAvailableHeightPx актуальная пара остаётся
в памяти общего владельца кэша. Новые игровые экраны в том же процессе используют
её с прежней проверкой пригодности. Ошибка записи высот не отображается на экранах.
После перезапуска процесса настройки и высоты загружаются из фактически сохранённых
данных DataStore; неудачная запись не гарантирует сохранения между запусками.
Правила IME-компоновки и формат хранилища не меняются.

### Курсор после подстановки подсказки

Принятая подсказка подставляет полное название и ставит свёрнутый курсор в конец,
включая более короткую, длинную, равную по длине и идентичную строку.
Координатор передаёт запрос с id/сессией/версией draft; UI применяет его один раз.
Обычное перемещение курсора и выделение не меняют draftVersion и не отменяют hint.
После ручного переноса курсора можно редактировать середину слова без скачка в конец
при обновлении сообщения или счёта. TextFieldValue и обработанный id сохраняются
при recreation; текст партии остаётся у coordinator/ViewModel.

Подстановка не принимает ход: требуется отдельное подтверждение. Прежняя политика
фокуса/IME сохранена, устаревший hint не меняет текст или selection.

### Ландшафтный игровой экран

Итерация 002 утверждена пользователем 2026-11-13 и подключена к штатному GameContent.
Текущая ориентация выбирает layout без временного переключателя. После вычета
промежутка 16 dp история и блок очков/сообщений занимают равные доли 50/50.
Строка ввода с подтверждением остаётся ниже на полную ширину тела.

LandscapeGameLayout использует текущую доступную высоту: сокращает gap с 24 до 8 dp
(A), затем включает внешнюю прокрутку (C). Карусель прокручивается отдельно;
очки не скрываются, шрифт не уменьшается. Поле доступно над IME.
Портретные A/C используют сохранённую базу. Ландшафт не получает порт
кэша и не использует/не записывает оба ключа высот; AppRoot разрешает наблюдения
только активной портретной игре вне диалога. Общие история/редактор/callbacks
переиспользуются, игровые алгоритмы и DataStore не меняются.

Утверждённые PNG/metadata: ui-design/approved/main-game-screen-landscape-orientation/iteration-002/.
Контрольные снимки штатного UI и журналы: build/design-previews/main-game-screen-landscape-orientation/integrated/.
После подключения прошли 5 адресных UI-проверок, debug/test APK собраны.
Отчёт: openspec/changes/main-game-screen-landscape-orientation/integrated-report.md.

## Этап 18: утверждённые диалоги и debug-прототип

Штатный CompletionDialog использует утверждённое общее представление. Оно же доступно в debug-оболочке; фикстуры не используют каталог, координатор или Room.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5564 install -r .\app\build\outputs\apk\debug\app-debug.apk
& $adb -s emulator-5564 shell am start -S -n com.cosmicpickle.citychain/.design.CompletionPrototypeActivity --es fixture exit
```

Serial заменить на выбранный. Фикстуры: `exit`, `exit-close`, `level`, `full`.
После двоеточия: `ready` (по умолчанию), `named`, `long`, `saving`, `save-failed`,
`finalizing`, `finalize-failed`. Например `level:long`, `full:finalize-failed`.
Для смены фикстуры повторить команду запуска с `-S`; это пересоздаёт только процесс
приложения в выбранном AVD. Ввод/очистка используют существующий HighScoreValidation;
confirm/dismiss только закрывают демонстрационное окно, retry только регистрирует событие.
Наблюдение: `adb -s SERIAL logcat -s CompletionPrototype:I`.

Связанные тесты запускаются адресно, не на всех подключённых устройствах:

```powershell
& $adb -s emulator-5564 install -r .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
& $adb -s emulator-5564 shell am instrument -w -r -e class com.cosmicpickle.citychain.ui.completion.CompletionDialogPresentationTest com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```

Текущие снимки/параметры итераций: корневой `build/design-previews/stage_18/`.
Оформление подключено к настоящим confirm/dismiss/retry после утверждения. Связанные CompletionActivityTest и presentation-проверки пройдены (19 тестов), включая прежний максимальный режим, запись рекорда и возврат к игре в обеих ориентациях. Сам прототип остаётся изолированным от настоящих данных.

Уточнение этапа 18: в SaveFailed и FinalizeFailed есть «Выйти».
Она пропускает новые попытки сохранения/команды завершения и покидает RAM-партию
по исходной цели Menu/CloseApp, даже если best-effort освобождение снова вернуло ошибку.
Уже committed рекорд не удаляется. Действие недоступно во время Saving/Finalizing.
Debug-оболочка регистрирует событие exit-after-failure; production использует отдельное
guarded событие координатора. Штатный диалог использует утверждённое оформление.

В SaveFailed/FinalizeFailed основная кнопка меняется на «Повторить» (completion-retry); отдельного дублирующего повтора нет. «Выйти» остаётся отдельной кнопкой. В Ready основной текст — «Сохранить и выйти», во время операции действие заблокировано.

## Открытие диалогов после IME (main-game-screen-dialogs)

Перед первым показом нового completion DialogOpeningGate ждёт скрытых root-insets
и завершения активной IME-анимации. Observation view — нетекстовый sibling, не меняет
callbacks AndroidComposeView. Скрытие через контроллер окна работает независимо от
активного Compose-сеанса ввода. Пока идёт ожидание, нейтральный focus target не даёт
игровому редактору вернуть IME; логическая блокировка остаётся у координатора.
В Dialog имя не получает начальный фокус: клавиатура открывается явным тапом.
Visible сохраняется при обновлениях и recreation; новая операция keyed по modal.id.

В строке имя/счёт ширина поля = min(70% внутренней ширины, ширина − gap − полный score).
При нехватке пригодной ширины сохраняется вертикальный fallback. FontScale не меняется.

Прототип перехода с игрового ввода, без немедленного открытия окна:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5564 shell am start -S -n com.cosmicpickle.citychain/.design.CompletionPrototypeActivity --es fixture exit --ez deferDialog true
```

Нажать поле города, открыть IME, затем стрелку/крестик. Настоящие игровые сценарии
проверяются CompletionActivityTest.handoffFromRealEditorClosesImeBeforeAllKindsAndKeepsFirstTarget
(контролируемый runtime, реальное окно/IME). Запись/trace/PNG/параметры:
корневой build/design-previews/main-game-screen-dialogs/. Временные анимационные
параметры теста no-animation и show_ime_with_hard_keyboard восстанавливаются.

## Явное закрытие через крестик (top-app-bar-exit-button)

Крестики меню/рекордов и одноразовый CloseApp после игрового подтверждения
используют общий callback MainActivity с finishAndRemoveTask(): задача закрывается
и удаляется из недавних. Системные Back/Home, отмена диалога и цель Menu
сохраняют свои правила. Процесс Android может оставаться в кэше.

Адресный набор проверяет наличие taskId до действия и его отсутствие после,
до teardown; закрытие Activity само по себе недостаточно. Данные игровых
сценариев изолированы от пользовательских, системные настройки не меняются.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5564 install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s emulator-5564 install --no-streaming -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
& $adb -s emulator-5564 shell am instrument -w -r -e class com.cosmicpickle.citychain.session.AppTaskExitTest com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```

Артефакты проверки: build/design-previews/top-app-bar-exit-button/.

## Оформление приложения

Кнопка палитры в app bar меню, рекордов и игры переключает light/dark без пересоздания Activity или партии. `AppearanceSettingsPort` — отдельное состояние, не часть LastGameSettings/SessionConfig. `SharedSettingsRepository` хранит ключ `theme_mode` (`light`/`dark`) в том же Preferences DataStore. Отсутствующее/неизвестное значение и ошибка начального чтения означают light. Основной экран ждёт первого чтения асинхронно, чтобы не мигать светлой темой перед dark; системный launch splash отдельно не перекрашивается.

Выбор применяется в памяти сразу. Один писатель сохраняет переключения по порядку в process scope; эмиссии старых значений не откатывают локальный выбор. Ошибка записи тихая: текущая тема сохраняется на всех экранах этого процесса, после перезапуска используется последнее успешно записанное значение. Запись не меняет язык, сложность и кэш высот IME.

Токены определены в `ui/theme/CitiesPalette.kt`, совместимый `MenuDesignTheme` наследует выбор приложения. Внешняя тема не использует dynamic/system colors. Размеры, Russo One, отступы, формы и алгоритмы IME одинаковы в обеих темах.

| Роль | Light | Dark |
| --- | --- | --- |
| Фон | #FFFFFF | #000000 |
| Основной текст/контур | #000000 | #FFFFFF |
| Подписи | #626262 | #9D9D9D |
| Разделитель | #D0D0D0 | #2F2F2F |
| Красный | #B3261E | #B3261E |

Точный красный сохранён по явному решению пользователя. Его контраст на чёрном около 3,21:1: красные ошибки/игровые буквы в dark не заявляются соответствующими WCAG AA. Нейтральный активный текст проверяется на 4,5:1. Цвет сторонней IME не управляется приложением; API 24–25 сохраняет чёрный фон navigation bar для светлых системных значков.

Фон `CitiesTopAppBar` рисуется напрямую через background из surface. Внутренние `containerColor` и `scrolledContainerColor` Material app bar постоянно прозрачны: Material 3 1.4.0 иначе запускает отдельный animateColorAsState и панель отстаёт от мгновенного переключения рабочей области. Единую тему или системные анимации ради этого не меняем. `ThemeFrameSynchronizationTest` проверяет свободные фоновые участки в первом и промежуточных кадрах с остановленным autoAdvance; ожидание финального idle не является проверкой синхронности. Гарантия относится к фонам одного Compose-окна, а не к системным панелям, ripple или сторонней IME.


Значок переключения — `res/drawable/ic_palette.xml`, VectorDrawable 24×24 dp, преобразованный из `ui-design/palette.svg`. SVG остаётся исходником; круги переведены в path-дуги, контур и размеры сохранены. Compose применяет tint `MaterialTheme.colorScheme.onSurface` (чёрный/белый). Родительский IconButton остаётся 48×48 dp; Icon имеет `contentDescription = null`, поскольку локализованное действие и состояние уже заданы кнопке. Фоны app bar по-прежнему переключаются синхронно.
