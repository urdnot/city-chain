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

- Статус: Open. Влияет на приёмку выхода, задача2.3 не закрыта.
- Тест: AppTaskExitTest.confirmedGameCrossRemovesTaskAfterOptionalSave, ожидание completion-dialog в AppTaskExitTest.kt:93 из строки160.
- Expected: после нажатия игрового крестика появляется диалог, затем необязательная запись и удаление задачи.
- Actual: модель completion уже доступна, но UI-диалог не найден за10секунд. Отказ воспроизведён в полном наборе Standard и при повторе класса на Compact. Изолированный метод на Standard прошёл за6.163секунды, что не устраняет контекстный сбой.
- Доказательства: logs/android-session-data-acc002-fixed.log (current42), task-exit-retest-standard.log, android-compact-followup.log внутри build/acceptance/stage_19.
- Compact фактически был720×1280px/360dpi/fontScale1.3 (320×568.89dp), не исходная строка360×640dp. Эта среда явно зарегистрирована в inventory/compact; результат не подменяет обязательную ручную матрицу.
- Следующий шаг: выяснить влияние предыдущего теста/окна/IME и поведение gate; не увеличивать timeout и не удалять проверку вместо исправления. Изменение этого теста или production-диалога пока не внесено.

## ACC-004 — контракт round-trip теста не учитывает наблюдение IME после возврата в портрет

- Статус: Open — требуется согласовать точное исправление теста либо продукта после проверки контракта.
- Тест: GameInputActivityTest.landscapeRoundTripRetainsSessionAndDraftWithoutWritingPortraitCache, строка305.
- Expected в текущем тесте: оба значения кэша и число записей после полного round-trip совпадают с сохранённой парой700/900.
- Actual: ландшафтные assert строки297 проходят; после возврата в портрет с восстановленным полем/IME регистрируется реальная доступная высота: Standard863/863, Compact418/900. Тест падает на сравнении с700/900 после портрета. Не доказано, что запись происходит именно в ландшафте; автоматическое исправление product/cache не выполнялось.
- Доказательства: logs/android-session-data-acc002-fixed.log и android-compact-followup.log. Воспроизведение: одноимённый метод отдельно через am instrument, текущий debug/test APK.
- Следующий шаг: разделить запрет записей во время ландшафта и допустимость нового измерения после стабильного портретного IME, сверив действующий контракт. Не менять expected на произвольные418/863.

## ENV-001 — режим A/B/C зависит от фактической геометрии

ImeCacheIntegrationTest.latestAReopensAfterBAndCWithoutInvalidatingGameOrDifficulty на Standard получает реальный A и обновлённую базу863 вместо ожидаемого B/C с базой1000. На зарегистрированной тесной Compact-среде тест прошёл без изменения assert. Это свидетельство сценария тесного IME, а не универсальная проверка для каждого размера. Назначение подходящих сред должно сохраняться в команде/матрице.

## CAT-KNOWN — ранее известные ограничения каталога

«Алеппо» и отображение «Заир» остаются известными ограничениями из design; в этом прогоне не перепроверялись, не исправлялись и не считаются одобренными пользователем.
