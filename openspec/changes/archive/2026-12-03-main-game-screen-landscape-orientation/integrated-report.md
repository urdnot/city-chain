# Подключение утверждённого варианта

GameContent выбирает LandscapeGameLayout по текущей ориентации без временного landscapePrototype. В debug-host и тестах этот переключатель также удалён. AppRoot ограничивает observationsEnabled портретной активной игрой вне completion-диалога. Landscape layout по-прежнему не принимает порт кэша и не запускает портретные измерительные effects.

Обновлены app/README.md и область применения codex-artifacts/main_game_screen_ime_reaction.md. В утверждённую папку скопированы исходные PNG/JSON итерации 002; SHA-256 совпадают с оригиналами. Двигатель, поиск, AI, схема DataStore и портретные политики не изменены.

Debug APK и test APK собраны. После подключения успешно проверены 5 адресных UI-методов на одном emulator-5554/API 24:

- GameInputActivityTest.landscapeRoundTripRetainsSessionAndDraftWithoutWritingPortraitCache — portrait → landscape → portrait, одна и та же ViewModel/session, draft/история/счёт, неизменный список команд, реальные IME insets и отсутствие ландшафтных записей высот.
- GameInputActivityTest.hintTapRecreationAndImeSubmissionRequireSeparateAcceptance — подстановка/конечный курсор и отдельное принятие.
- GamePresentationTest.baselineGeometryAccessibilityAndDistinctCallbacks — портретный smoke.
- StableImePresentationTest.bAndCFreezeUntilClosedAndRestoreOnce — прежние портретные B/C.
- LandscapeGamePresentationTest.cacheIsNeverReadAndLargeFeedbackAndHistoryRemainScrollable — новый layout без флага, запрет любых обращений к кэшу, крупный текст и обе прокрутки.

В начальном интеграционном прогоне 4 метода прошли; новый round-trip потребовал уточнения тестового окружения: при пересоздании Activity Android открывал IME и score находился вне видимой прокрутки, поэтому ширины проверяются после явного скрытия IME. Затем fake-порт считал повторное наблюдение одинаковой пары новой записью; он приведён к действующей дедупликации SharedSettingsRepository. Production-логика при этих исправлениях не менялась. Финальный повтор нового метода прошёл: OK (1 test), 11,748 секунды; журнал round-trip-deduplicated.txt. Предыдущие попытки сохранены для прозрачности.

Контрольные PNG/metadata: build/design-previews/main-game-screen-landscape-orientation/integrated/portrait, landscape-closed, landscape-ime, portrait-return. Это штатная MainActivity/AppRoot через наследника MenuTestHost с InputRuntimeFactory (настоящий движок, тестовый каталог). Fixture/host явно указаны в JSON; снимки не выдаются за партию из полного GeoNames-каталога. Закрытый ландшафт и IME просмотрены: равные колонки, полная строка ввода, в C ввод доступен над IME. Метаданные API/размеров/fontScale/ориентации приложены.

Исходные настройки ориентации восстановлены: accelerometer_rotation=1, user_rotation отсутствует. Размер/density не менялись; временная настройка IME восстанавливается finally теста. Телефон не использовался. Полные наборы/матрица/бенчмарки и следующие этапы не запускались. Новых JVM-прогонов для неизменённой A/C-политики не потребовалось. git diff --check и строгая проверка OpenSpec пройдены; все 6 задач завершены.
