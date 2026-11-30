# Повторный прогон CityChain после восстановления среды

30 ноября 2026 года. Ревизия `4afff6314e69af32be6ee72f5df14826e23081f5`, Windows 10.0.19045, Gradle Wrapper 9.4.1, JDK 21 для сборки, JBR 25 для запуска Wrapper, Android SDK 36.1 и Build-Tools 36.0.0. [Паспорт среды](../../../build/verification/standard-api24-1796050101421/environment.txt).

## Хост

| Набор | Прошли | Упали | Свидетельство |
|---|---:|---:|---|
| app, debug JVM | 124 | 7 | [Первичные XML](../../../build/verification/standard-api24-1796050101421/first-app/testDebugUnitTest) |
| game-core | 168 | 0 | [XML](../../../build/verification/standard-api24-1796050101421/first-game-core/test) |
| console-game | 24 | 0 | [XML](../../../build/verification/standard-api24-1796050101421/first-console-game/test) |
| catalog-tool | 60 | 0 | [XML](../../../build/verification/standard-api24-1796050101421/first-catalog-tool/test) |
| catalogSanityTest | 3 | 0 | [XML](../../../build/verification/standard-api24-1796050101421/first-catalog-tool/catalogSanityTest) |
| exact-and-fuzzy-search | 16 | 0 | [XML последовательного повтора](../../../build/verification/standard-api24-1796050101421/benchmark-repeat-xml) |
| translation_tool | 10 | 0 | [Python unittest](../../../build/verification/standard-api24-1796050101421/python.log) |

У приложения зарегистрирован один вариант JVM-тестов, debug. Первая команда с предполагаемыми задачами release/benchmark завершилась на выборе задач, до запуска методов. После сверки с каталогом Gradle выполнена команда ниже. Код возврата 1 обусловлен семью отказами app. Остальные четыре тестовые задачи и три сборки APK завершились успешно. В standalone benchmark первая попытка завершилась до тестов с unresolved reference при пересекающихся сборках общего game-core. Изолированный по времени повтор на тех же исходниках прошёл, первопричина ошибки компилятора отдельно не доказана. [Задачи](../../../build/verification/standard-api24-1796050101421/tasks.log) · [Основной журнал](../../../build/verification/standard-api24-1796050101421/main.log) · [Первая попытка benchmark](../../../build/verification/standard-api24-1796050101421/benchmark.log).

```powershell
.\gradlew.bat :app:testDebugUnitTest :game-core:test :console-game:test :catalog-tool:test :catalog-tool:catalogSanityTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease --continue --rerun-tasks --no-build-cache --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --rerun-tasks --no-build-cache --console=plain
python -m unittest discover -s openspec/changes/tsv-with-translation-from-ru-to-uk -p test_translation_tool.py -v
```

### Семь прежних отказов

| Тест | Первый прогон и адресный повтор |
|---|---|
| AppearanceSettingsTest.realStoreReopensThemeWithoutLosingGameOrHeightKeys | IOException при переименовании временного файла |
| SettingsRepositoryTest.unknownFieldsAreReadWithoutRewritingAndSettersTouchOnlyTheirKey | та же IOException |
| SettingsRepositoryTest.allModesPersistAcrossIndependentOwners | та же IOException |
| SettingsRepositoryTest.explicitlyPreparedLanguagePersistsAndUnavailableReadDoesNotRewrite | та же IOException |
| SettingsRepositoryTest.orderedWritesAndConcurrentFieldsDoNotOverwriteEachOther | та же IOException |
| SettingsRepositoryTest.failedWritePreservesFileAndStateAndAllowsRetry | та же IOException при повторной записи |
| ImeCacheRepositoryTest.decodeIsIndependentAndRealStoreReopensTwoValues | после открытия файла обе высоты null при ожидаемых 1100 и 1000 |

Для первых шести методов причина видна в цепочке FileStorage → FileMoves.android → File rename failed. Для седьмого установлен результат чтения, связь с неудачной фоновой записью косвенная. [Оба исхода каждого метода](../../../build/verification/standard-api24-1796050101421/seven.txt) · [XML повтора](../../../build/verification/standard-api24-1796050101421/rerun-host-xml).

## Android и условия прогона

Использован CityGame_Manual_Standard_API24, serial `emulator-5560`, Android 7.0, физическая геометрия 786×1704 px при 320 dpi. При старте ADB показывал пустой список, эмулятор был запущен для проверки. До установки пакетов игры на нём не было. [Исходные настройки](../../../build/verification/standard-api24-1796050101421/avd-start.txt) · [Установка APK](../../../build/verification/standard-api24-1796050101421/install.log) · [Зарегистрированный runner](../../../build/verification/standard-api24-1796050101421/runner.log).

```powershell
adb -s emulator-5560 shell am instrument -w -r com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
```

Инвентаризация текущих исходников и исторический перечень дали 224 метода. Первичный прогон включает все классы. Для отдельной проверки обновления взяты предыдущая ревизия `585ce14` и текущая `4afff63`. Обе release-сборки созданы из исходников и подписаны одним локальным debug-сертификатом для установки на AVD. [Сборка предыдущей ревизии](../../../build/verification/standard-api24-1796050101421/previous-release.log) · [Протокол первого инструментального запуска](../../../build/verification/standard-api24-1796050101421/android-first.log).

Runner завершил все 224 метода за 1 074,478 с. По индивидуальным статусам получено **216 Passed, 6 Failed, 2 Skipped**. Все шесть падений повторены отдельными процессами instrumentation. [Инвентаризация и результаты методов](../../../build/verification/standard-api24-1796050101421/inventory.json) · [Команды адресных запусков](../../../build/verification/standard-api24-1796050101421/commands.jsonl).

| Метод | Первый запуск | Адресный повтор |
|---|---|---|
| CorrectionEvidenceTest.realLatinImeKeysDoNotReplaceOrCompleteWord | Тайм-аут UI при проверке реальной клавиатуры | Прошёл |
| StableImePresentationTest.nativeCompactCClosingFreezesScrolledPoseAndRestoresBase | Ожидался сценарий C, наблюдался A | Тот же отказ. Предпосылка теста — профиль Compact |
| AppTaskExitTest.confirmedGameCrossRemovesTaskAfterOptionalSave | Тайм-аут 10 с при ожидании видимого диалога | Прошёл |
| AppTaskExitTest.failedRetryKeepsTaskUntilExplicitExitForEitherFailureAndTarget | Тайм-аут 10 с при ожидании видимого диалога | Прошёл |
| AppTaskExitTest.realLauncherActivityCrossRemovesTaskAndRelaunchesMenu | Тайм-аут 20 с при ожидании уничтожения Activity и исчезновения задачи | Прошёл |
| ImeCacheIntegrationTest.latestAReopensAfterBAndCWithoutInvalidatingGameOrDifficulty | Ожидал базовую высоту 1000 px, получил 863 px | Вновь 863 px, строка 64. Тест задаёт базу 1000, затем открывает настоящую клавиатуру. Источник расхождения между ожиданием и измерением требует отдельного разбора |

Четыре успешных повтора показывают зависимость результата от условий запуска. Конкретная причина нестабильности по этим журналам не установлена. Сбой ImeCacheIntegrationTest относится к геометрии на AVD и отличается от JVM-ошибки повторного чтения DataStore на Windows. [Повтор проверки геометрии](../../../build/verification/standard-api24-1796050101421/android-retry-005.log) · [Журнал выхода из Activity](../../../build/verification/standard-api24-1796050101421/task-exit-debug.txt).

Два пропуска debug-набора подтверждены исключениями JUnit Assume. CatalogPerformanceTest.measurePreparedCatalog требует benchmark-сборку и физическое устройство; итоговое измерение исключено заданным профилем. ReleaseAcceptanceTest.productionReleaseAllLanguagesBothOrientations требует release APK и вынесен в отдельные запуски. Результаты ручного TalkBack, Compact/Large/Wide, отдельного Landscape A и физического телефона не входят в покрытие этого прогона.

## Дополнительные сценарии и завершение

| Сценарий | Результат |
|---|---|
| Русский, украинский и английский release, портрет и альбом | 6/6. Для каждого сочетания включён qaBoundary с переходами в «Об игре» и таблицу рекордов |
| Обновление APK с сохранением данных | Шаги seed на предыдущей ревизии и verify после install -r текущей прошли. Проверены украинский язык, сложность Hard, тема Notebook, запись QAOLD и запуск с меню. Профиль уже использовался первичным debug-прогоном |
| Диалоги завершения с экранной клавиатурой | 3/3 запуска метода для системных font_scale 1.0, 1.5 и 2.0, в каждом использованы языки из теста |
| ScoreGainPresentationTest с параметром native IME | По 4/4 метода при переданном scoreGainFontScale 1.0 и 2.0 |

На хосте **405 прошли, 7 упали из 412** с учётом успешного отдельного прогона benchmark. По 224 уникальным методам Android после адресных повторов и запуска release для **221** есть успешное выполнение, **2** воспроизвели отказ, **1** требует физического устройства. Эта сводка объединяет результаты разных запусков; первичный полный прогон содержал шесть отказов.

После release-проверок на AVD вновь установлен debug APK. Тестовые данные остались в выделенном профиле. Восстановлены и сверены 14 системных параметров, включая ориентацию, масштаб шрифта, выбранную раскладку и видимость IME. Размер и плотность совпали с исходными. Эмулятор выключен штатно, конечный список ADB пуст. [Итоги release](../../../build/verification/standard-api24-1796050101421/release-run.log) · [Результаты по методам и сценариям](../../../build/verification/standard-api24-1796050101421/inventory.json) · [Сверка настроек](../../../build/verification/standard-api24-1796050101421/restore.txt) · [Устройства после завершения](../../../build/verification/standard-api24-1796050101421/devices-end.txt).
