# Итерация 001 — ландшафтный игровой экран

Статус: общий debug-прототип реализован и проверен. Ожидается визуальное утверждение задачи 2.2; штатный экран пока использует прежний путь. Временный параметр landscapePrototype включён только GamePrototypeActivity по Intent. Подключение, AppRoot gating и штатный round trip относятся к задаче 3.1 после утверждения.

## Геометрия и поведение

Те же четыре composable-секции GameContent передаются в LandscapeGameLayout вместо StableImeLayout только для debug-ландшафта. Второй редактор/история или тема не созданы. TextFieldValue, DraftCursorRequest, FocusRequester, callbacks, цвета и размеры шрифтов прежние. Добавлены лишь теги обратной связи/строки ввода и наблюдение фокуса для прокрутки.

Layout измеряет историю на 60%, очки/сообщения на 40% ширины после вычета gap 16 dp. Ввод — на полную ширину тела с полями 28 dp. Правая колонка начинается на общем верху истории, сообщение идёт после очков. Ширины/границы/минимум 48 dp подтверждены UI-проверкой. Города переносятся, подпись страны при нехватке ширины сокращается существующим helper с полным семантическим текстом.

Чистая landscapePlacement выбирает максимальный целый gap 8..24 dp, помещающий естественные высоты: max(history, score + feedback + gap) + input + 3×gap. При достаточной высоте — A и центрирование группы; иначе C с минимальным gap и внешней прокруткой. Нет базы, 2/3, B, скрытия очков или отдельной анимации. При открытии IME/фокусе ввод в C прокручивается в видимую область; ручной scroll не сбрасывается обычными рекомпозициями. Карусель сохраняет своё конечное окно LazyColumn.

Ландшафтный layout не получает cache/controller и не читает StateFlow кэша. Debug-host запрещает портретные observations по текущей ориентации; при смене ветви старый layout и его effects удаляются. Штатный AppRoot до утверждения не менялся. Портретный StableImePolicy и DataStore не менялись.

## Проверки

Сборка debug APK/test APK успешна. Запущены только 4 JVM-проверки:

- LandscapeGameLayoutTest: 2 метода (порог A/C, минимальные/обычные отступы, высокая обратная связь и возврат к A по текущей высоте).
- StableImePolicyTest: bAndCFreezeUntilClosedThenRestoreAndKeepBaseline и staleObservationCannotSurviveReopenAndResizeIsNotClosing.

Прошли 6 разных UI-методов на одном emulator-5554/API 24 (8 успешных выполнений с адресным повтором уточнённых методов):

- LandscapeGamePresentationTest: realImeGeometryHintAndPortraitRoundTrip, cacheIsNeverReadAndLargeFeedbackAndHistoryRemainScrollable, rotationBeforeOpenObservationKeepsPortraitPair.
- GamePresentationTest: baselineGeometryAccessibilityAndDistinctCallbacks, hintCursorEndsForEveryLengthAndManualSelectionSurvivesUpdates.
- StableImePresentationTest: bAndCFreezeUntilClosedAndRestoreOnce.

Порт с throwing getter/observe подтверждает отсутствие любых обращений в landscape даже при созданном controller. Реальный debug-round trip проверяет непустую пару 700/900 и отсутствие новых записей при IME/возврате; отдельный тест ставит открытое измерение и смену ориентации в один main-turn до обработки нового кадра. Портретные B/C и курсор проходят прежние assertions. History scroll проверен отдельно от тела, новый город снова доступен в конце. Скрытые очки B остаются только в портретном тесте.

Первый UI-прогон: ui-tests.txt — OK (5 tests). После усиления фикстур/проверки поворота: landscape-final-tests.txt — OK (3 tests). JVM XML: app/build/test-results/testDebugUnitTest/. Полные наборы, матрица устройств, каталог/AI и этап 17 не запускались. Ручной TalkBack не выполнялся; проверены Compose semantics/области действий.

## Материалы и просмотр

Все 8 PNG и JSON находятся в build/design-previews/main-game-screen-landscape-orientation/iteration-001/: landscape-closed-A, landscape-open-C, landscape-closed-restored-A, landscape-long-A, landscape-wrapped-city-A, landscape-font2-C-input, landscape-font2-C-score, portrait-control.

Снимки настоящие и не редактировались. API 24, 1080×1920 / 1920×1080 px, 420 dpi; Activity сообщает landscape 683×387 dp с системными панелями, IME учитывается отдельно. fontScale 1 и CompositionLocal fontScale 2; последний использует контролируемый viewport 140 dp и длинный статус/retry. Эти C-снимки показывают разные положения внешней прокрутки, не скрытие/удаление компонентов. В очень длинном городе часть строки видна через окно карусели; полное имя доступно прокруткой самой истории, высота окна намеренно остаётся прежней.

PNG просмотрены: основная полоса и строка ввода соответствуют эскизу; при реальной IME верх полосы уходит за границу прокрутки, ввод/подтверждение остаются над клавиатурой. Большой текст не уменьшается, полный статус/подсказка/retry достижимы прокруткой. Старые approved PNG и снимки AVD этапа 17.1 не перезаписывались.

Временная фиксация ориентации восстановлена: accelerometer_rotation=1, user_rotation отсутствует. Размер/density не менялись: Physical 1080×1920 / 420 dpi. show_ime_with_hard_keyboard восстанавливается finally теста. Телефон не использовался, пользовательские данные не очищались. git diff --check и строгая проверка OpenSpec пройдены.
