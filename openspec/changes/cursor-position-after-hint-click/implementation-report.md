# Реализация

DraftCursorRequest содержит уникальный id, sessionId, draftVersion и целевой текст. GameCoordinator выдаёт его только после принятия tapHint; GameScreen отсеивает несовпадающую версию draft. GameContent применяет новый запрос один раз, проверяет сессию и текст, хранит TextFieldValue и consumed id в rememberSaveable. Перенос selection без изменения текста не вызывает onDraft. Старая composition при принятой подстановке сбрасывается. Debug-host использует тот же контракт; отдельной реализации редактора нет.

JVM: GameInputTest.cursorRequestsFollowOnlyAcceptedHintsAndRepeatedTargetHasNewId прошёл. Проверены заблокированное/устаревшее нажатие, принятие, повтор старого hint без нового запроса и новая подстановка того же названия с другим id. До отдельного подтверждения история не меняется и Confirm не отправляется.

Debug APK и test APK собраны. Два адресных UI-теста прошли, OK (2 tests), 13,832 секунды:

- GamePresentationTest.hintCursorEndsForEveryLengthAndManualSelectionSurvivesUpdates: четыре пары длин, курсор/выделение, TextSelectionRange в конце, следующий символ в конце; затем вставка в середине и обновление сообщения/счёта без переноса. Проверены открытая и явно скрытая IME, отсутствие лишнего onDraft при изменении одного выделения, отсутствие автоматического Submit.
- GameInputActivityTest.hintTapRecreationAndImeSubmissionRequireSeparateAcceptance: штатный coordinator/ViewModel, курсор после «Анапа», неизменные история/счёт до подтверждения, recreation без повторной подстановки или Confirm, последующее отдельное принятие.

Всего запущены только 1 JVM-метод и 2 UI-метода. UI-журнал: build/reports/cursor-position-after-hint-click/ui-tests.txt; JVM XML: app/build/test-results/testDebugUnitTest/. Использован emulator-5554, API 24, исходные 1080×1920 px/420 dpi. Временная настройка показа IME с аппаратной клавиатурой восстановлена finally самого теста. Размер, density, ориентация не менялись.

Форматирование проверено git diff --check, OpenSpec strict validation пройдена. По diff не изменены поиск, ранжирование, AI/движок, IME-политики/компоновка, кэш высот и DataStore. Нет новой дисковой модели или шины событий. Остальные тесты, матрица конфигураций и скриншоты не запускались. Правило документировано в app/README.md.
