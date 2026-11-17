# Настройки, TOP10, жизненный цикл — задача3.3

Проверки изолированы от реальных пользовательских записей. Режимы: JVM и debug-controlled; физический release-real приведён отдельно. Все имена тестовых методов ниже — существующие тесты, не заявления о случайно возникшей ошибке в release.

| Контракт | Доказательство |
| --- | --- |
| Первые Easy/Russian; все четыре сложности | GameCoordinatorTest.initialStateAndAllModesPinSettingsAndStartExactlyOnce; JVM303 без failures/errors |
| Быстрый выбор/немедленный Start/порядок записей | MenuCoordinatorTest.rapidClicksAndImmediateStartUseLatestSelectionBeforeAnySaveOrRender, latestErrorRetainsSelectionAndAllowsStartAndRetryOnlyLatestVersion, oldWriteFailureDoesNotStopNewerWritesAndLateEmissionsCannotRollback |
| Тихая ошибка записи не сбрасывает RAM-настройки/высоты; новый owner читает durable | ImeCacheRepositoryTest.failedWritesKeepCurrentMemoryButFreshOwnerLoadsDurableSettingsAndHeights и failureAndCancellationKeepMemoryWithoutRetryLoop; SettingsRepositoryTest, MenuCoordinatorTest |
| DataStore повторно открыт независимым owner | SettingsStorageTest.independentOwnerReopensDurableSettingsWithoutGameOrCatalog, общий Android88/88 |
| Стартовый TOP10/границы/старые равные записи/вытеснение | TopTenPolicyTest.exactStartersAndQualificationBoundary; HighScoresStorageTest.initialBoundaryAndInvalidInputsDoNotInsert, pruningDuplicatesAndStalePreview, concurrentSavesKeepStrongestAndStableEqualUsers |
| Транзакции, отмена, rollback и открытие заново | HighScoresStorageTest.failuresAfterInsertAndPruneRollbackAndAllowRetry, controlledCancellationRollsBackAndSuccessfulCommitReturnsSaved, reopenRetainsOrderAndIdsAreNotReusedAfterDeletion |
| Фон/recreation против нового процесса/владельца | GameViewModelLifecycleTest, AppTaskExitTest.homeAndMenuBackUseSystemBehaviorWithoutExplicitTaskRemoval, relaunchUsesNewOwnerAndPreservesIsolatedDurableSettingsCacheAndRecord; Android88/88 |
| Новый каталог/живой старый snapshot/пользовательские хранилища | CatalogLifecycleTest.v1CachedCopyDoesNotReplaceV2OrTouchOtherStorage, reviewedAssetRetainsLivePreviousFixture, newVersionRetainsLiveOldSnapshot; Android88/88 |

Raw evidence: build/acceptance/stage_19/logs/jvm-results.json, gradle-main-retest.log, android-standard-final.log. Неназванные или невыполненные ручные строки матрицы не становятся Passed от этой таблицы.

На физическом release после CloseApp исчез task5579, повторный запуск открыл меню без игры с последней выбранной Expert. Затем исходная Easy восстановлена селектором. Текущий TOP10 после четырёх тестовых партий совпал с исходным по всем XML-текстам; записи не добавлялись и данные не очищались. Имена/счёт сохранения на границах проверены в test-owned Room, не засорением пользовательской таблицы.
