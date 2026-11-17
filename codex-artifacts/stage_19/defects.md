# Реестр находок этапа 19

## ACC-001 — устаревшая версия генератора в PriorityReleaseTest

- Статус: Closed — пользователь разрешил исправление; ожидание заменено на catalog-tool-4, пять тестов класса и полный набор 42 каталожных тестов прошли. Доказательства повтора: acc001-retest.log, PriorityReleaseTest-retest.xml, gradle-main-retest.log. Исходный отказ ниже сохранён как история.
- Кандидат: `a72d791cad7aba610a46c4b84dd150ce09d4a57d`; production-код не изменялся.
- Среда: Windows, JBR Android Studio; JVM, `:catalog-tool:test`.
- Воспроизведение: `JAVA_HOME` = `C:\Program Files\Android\Android Studio\jbr`; запустить `./gradlew.bat :catalog-tool:test --console=plain`.
- Тест: `com.example.citygame.catalog.PriorityReleaseTest.completeCoverageCanHaveExcludedAliasesAndPolicyProvenance`, строка 30.
- Expected в текущем тесте: `catalog-tool-3`; actual: `catalog-tool-4`.
- Контракт: `Database.kt` объявляет `GENERATOR_VERSION = "catalog-tool-4"`; поставляемый `catalog-manifest.json` также содержит `catalog-tool-4`. Переход согласован с текущим пересчётом familiarityRank.
- Предлагаемое отдельное исправление: заменить в строке 30 ожидаемое `catalog-tool-3` на `catalog-tool-4`, сохранив проверку provenance и все остальные проверки. Каталог и production-код не менять.
- Проверка исправления: повторить тестовый класс, затем ещё не завершённую регрессию; записать новый fingerprint кандидата. До исправления не ставить Passed и не ослаблять проверку.
- Доказательства: `build/acceptance/stage_19/logs/gradle-main.log`, `PriorityReleaseTest.xml`, `gradle-main.exit` (=1). В каталожной группе 42 теста, 1 failure; выполнение остальных запланированных Gradle-задач не объявлено успешным по этому прогону.

## ACC-002 — тайм-аут Android-проверки после поворота экрана

- Статус: Closed — пользователь разрешил разбор и исправление; барьер отрисовки нового окна устранил зависание. Изолированный тест прошёл за30.614секунды, в полном наборе89 тестов handoff также Passed. Production-код не менялся. Подробности: [acc002-resolution.md](acc002-resolution.md). Исходная диагностика ниже сохранена как история.
- Кандидат: исходная ревизия плюс согласованное исправление ACC-001; production-код неизменён. Среда: собственный Standard API24 AVD, 393×852 dp, LatinIME, реальные анимации.
- Тест: `CompletionActivityTest.handoffFromRealEditorClosesImeBeforeAllKindsAndKeepsFirstTarget`.
- Expected: после установки requestedOrientation и подтверждения ориентации waitForIdle завершается, затем проверяются IME и все виды диалогов.
- Actual: ожидание Espresso.onIdle из ui.waitForIdle в CompletionActivityTest.kt:385 не завершается. В исходном пакете завершены 54 проверки, тест 55 не завершился более пяти минут; пакет остановлен явно, это не объявлено crash продукта. При отдельном повторе с timeout_msec=180000 получен TestTimedOutException, 1 test / 1 failure.
- Воспроизведение после установки текущих debug/test APK: `adb -s emulator-5560 shell am instrument -w -r -e class com.example.citygame.session.CompletionActivityTest#handoffFromRealEditorClosesImeBeforeAllKindsAndKeepsFirstTarget -e timeout_msec 180000 com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner`.
- Доказательства: logs/android-session-data.log, android-session-data-interruption.txt, android-handoff-isolated.log, android-handoff-diagnostic.log, handoff-isolated-waiting.png и dialog-handoff-partial/ внутри build/acceptance/stage_19. Важно: adb transport exit=0 сам по себе не означает успех instrumentation; повтор содержит STATUS_CODE=-2 и FAILURES.
- Следующее действие: отдельно установить причину непрекращающегося idle после rotation и согласовать исправление. Не удалять сценарий, не отключать анимации, не объявлять его Passed и не менять production UI ради результата приёмки.

## ACC-003 — диалог выхода иногда не появляется при прогоне класса

- Статус: Closed — пользователь разрешил исправление. Добавлено ожидание готового окна/первого кадра новой задачи перед синтетическим вводом. Без диагностической трассировки: класс и ACC-004 —9/9, полный набор Standard —88/88, presentation —11/11+1/1. См. acc003-004-resolution.md; исходная диагностика ниже сохранена.
- Тест: AppTaskExitTest.confirmedGameCrossRemovesTaskAfterOptionalSave, ожидание completion-dialog в AppTaskExitTest.kt:93 из строки160.
- Expected: после нажатия игрового крестика появляется диалог, затем необязательная запись и удаление задачи.
- Actual: модель completion уже доступна, но UI-диалог не найден за10секунд. Отказ воспроизведён в полном наборе Standard и при повторе класса на Compact. Изолированный метод на Standard прошёл за6.163секунды, что не устраняет контекстный сбой.
- Доказательства: logs/android-session-data-acc002-fixed.log (current42), task-exit-retest-standard.log, android-compact-followup.log внутри build/acceptance/stage_19.
- Compact фактически был720×1280px/360dpi/fontScale1.3 (320×568.89dp), не исходная строка360×640dp. Эта среда явно зарегистрирована в inventory/compact; результат не подменяет обязательную ручную матрицу.
- Исторический следующий шаг (до исправления): выяснить влияние предыдущего теста/окна/IME и поведение gate; не увеличивать timeout и не удалять проверку вместо исправления. Изменение этого теста или production-диалога пока не внесено.

## ACC-004 — контракт round-trip теста не учитывает наблюдение IME после возврата в портрет

- Статус: Closed — тест сверён с действующим контрактом: запрет записей во время ландшафта сохранён, после возврата проверяется реальная высота/геометрия портретного IME и сохранность сессии. Адресный9/9 и общий88/88 успешны; production-код не менялся. См. acc003-004-resolution.md; исходный отказ ниже сохранён.
- Тест: GameInputActivityTest.landscapeRoundTripRetainsSessionAndDraftWithoutWritingPortraitCache, строка305.
- Expected в текущем тесте: оба значения кэша и число записей после полного round-trip совпадают с сохранённой парой700/900.
- Actual: ландшафтные assert строки297 проходят; после возврата в портрет с восстановленным полем/IME регистрируется реальная доступная высота: Standard863/863, Compact418/900. Тест падает на сравнении с700/900 после портрета. Не доказано, что запись происходит именно в ландшафте; автоматическое исправление product/cache не выполнялось.
- Доказательства: logs/android-session-data-acc002-fixed.log и android-compact-followup.log. Воспроизведение: одноимённый метод отдельно через am instrument, текущий debug/test APK.
- Исторический следующий шаг (до исправления): разделить запрет записей во время ландшафта и допустимость нового измерения после стабильного портретного IME, сверив действующий контракт. Не менять expected на произвольные418/863.

## ENV-001 — режим A/B/C зависит от фактической геометрии

ImeCacheIntegrationTest.latestAReopensAfterBAndCWithoutInvalidatingGameOrDifficulty на Standard получает реальный A и обновлённую базу863 вместо ожидаемого B/C с базой1000. На зарегистрированной тесной Compact-среде тест прошёл без изменения assert. Это свидетельство сценария тесного IME, а не универсальная проверка для каждого размера. Назначение подходящих сред должно сохраняться в команде/матрице.

## CAT-KNOWN — ранее известные ограничения каталога

«Алеппо» и отображение «Заир» остаются известными ограничениями из design; в этом прогоне не перепроверялись, не исправлялись и не считаются одобренными пользователем.

## ACC-005 — объявления динамических сообщений

Статус: Closed, отдельное исправление явно одобрено пользователем. Исходная проверка semantics Failed: для статуса/подсказки/сообщения отсутствовала LiveRegion.Polite. Добавлены только три аннотации в GameContent; макет и правила не менялись. GameFeedbackAccessibilityTest проверяет обновляемые сообщения, подсказку и завершённое состояние: Passed в двух адресных наборах по 10/10. Ручной TalkBack не проводился по указанию пользователя. См. acc003-004-resolution.md и proposed-fixes/acc005-feedback-announcements.patch.

## Уточнение закрытия ACC-003

После первоначального закрытия воспроизведён более точный отказ BringIntoViewRequester на Compact. Исправлен путь тестового ввода (нажатие перед заменой текста), ожидание видимого поля диалога; два повторных набора 10/10 Passed. Первый кадровый барьер сам по себе не объявляется достаточным исправлением. Исторические «Следующий шаг» выше описывают исходную диагностику; актуальная резолюция — в acc003-004-resolution.md.


## ACC-006 — устаревший presentation-тест размера истории

Статус: Closed — пользователь одобрил правку; связанный повтор13/13 Passed, резолюция ниже. Историческая диагностика: Адресный набор оформления:37/38 Passed, один отказ `CorrectionPresentationTest.mixedHistoryFitsAndManualZoomFollowsPosition`, move-0 not displayed на строке277. Он требует одновременно видеть смешанные длинные строки, а затем все три города. Действующий утверждённый контракт после dummy-text-in-history-carousel — окно двух однострочных пар с подписями, длинные элементы доступны прокруткой. Новый CaptionHistoryPresentationTest с этим контрактом прошёл в том же наборе.

Предложение: только заменить устаревшие проверки на доступность длинных городов через scroll, сохранение фиксированной высоты и видимость последних двух однострочных пар; оставить все проверки плавного масштаба/ручного скролла/счёта/буквы. Конкретное изменение — proposed-fixes/acc006-current-history-window.patch. Production-код и утверждённая высота не меняются. Лог: build/acceptance/stage_19/logs/design-accessibility-related.log,38 tests/1 failure,84.718s. До отдельного согласования исходный тест не изменён.

### ACC-006 — резолюция

Closed: пользователь одобрил ограниченную правку только теста. После изменения CorrectionPresentationTest повторены весь связанный класс и CaptionHistoryPresentationTest:13/13 Passed33.243s (`logs/acc006-history-related-retest.log`), build/lint exit0 (`acc006-test-build-lint.log`). Все проверки длинных имён, фиксированной высоты, последних двух пар, ручного масштаба/счёта/буквы сохранены. Первый набор37/38 остаётся историческим, не переписан. Production не менялся.
