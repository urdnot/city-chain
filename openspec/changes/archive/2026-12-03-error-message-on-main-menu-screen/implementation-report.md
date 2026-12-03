# Результат реализации

## Изменения

MenuScreen больше не преобразует SettingsChange.Failed в сообщение и кнопку повтора. Неиспользуемая связка onRetryWrite удалена из MenuScreen/AppRoot и вызова теста. Enum WriteSettings сохранён для standalone debug fixtures; штатный экран не создаёт таких notices и не вызывает retry. Внутренние coordinator/repository API не переписывались.

Текущий выбор остаётся в coordinator/ViewModel. SharedSettingsRepository уже сохраняет актуальные высоты в памяти при отказе записи; production-логика кэша не менялась. Ошибки чтения и запуска продолжают отображаться. Правила описаны в app/README.md.

## Адресные проверки

Debug APK и test APK собраны. Успешно прошли только четыре выбранных JVM-метода:

- MenuCoordinatorTest.latestErrorRetainsSelectionAndAllowsStartAndRetryOnlyLatestVersion
- MenuCoordinatorTest.oldWriteFailureDoesNotStopNewerWritesAndLateEmissionsCannotRollback
- ImeCacheRepositoryTest.failureAndCancellationKeepMemoryWithoutRetryLoop
- ImeCacheRepositoryTest.failedWritesKeepCurrentMemoryButFreshOwnerLoadsDurableSettingsAndHeights

Новый repository-тест внедряет отказ записи через FakeStore: подтверждённая пара 900/900 и Medium, неудачная запись Hard и пары 1000/1000, новая пара в памяти без дополнительных чтений/повторов, независимый владелец восстанавливает Medium и 900/900. Последующее отличающееся измерение успешно сохраняется. FakeStore моделирует постоянный снимок DataStore между владельцами, тест не перезапускает процесс Android и не внедряет физическую неисправность диска.

MenuActivityTest обновлён для отсутствия write-error/retry, сохранения Expert при старте и после завершения партии, отсутствия новых подписок/чтений/записей при возврате, успешного следующего выбора Hard. MenuScreensTest проверяет отсутствие write-error/retry, сохранение контролов и прежние read/start errors. Оба метода прошли: OK (2 tests), 11,569 секунды, ui-tests-retry.txt.

Первый запуск прервался до результатов тестов из-за SIGSEGV в android.display процесса system_server эмулятора API 24. Android автоматически восстановился; те же два метода успешно повторены без смены конфигурации. Первичный журнал ui-tests.txt и системный стек emulator-crash.txt сохранены. Эмулятор: emulator-5554, API 24, 1080×1920 px, 420 dpi. Настройки/размеры эмулятора не менялись, пользовательские данные не очищались.

Журналы UI и параметры единственной конфигурации: build/reports/error-message-on-main-menu-screen/. JVM XML: app/build/test-results/testDebugUnitTest/.

## Границы

Ни одного изменения в IME-политиках/геометрии, SharedSettingsRepository, схеме/ключах DataStore, движке, AI или каталоге. Не запускались полные наборы, матрица эмуляторов, бенчмарки и ручной этап 17. Снимки/визуальное переутверждение не требуются. Подключённый неавторизованный телефон не использовался; выбран явно emulator-5554.
