# Результаты по средам

Таблица фиксирует исходную кампанию. После исправления ReleaseAcceptanceTest на Wide при 320 dpi прошли все 9 из 9 пар. См. [повторную проверку](verification.md).

Кандидат и методика указаны в [отчёте](verification.md). В первых четырёх столбцах приведены исходные результаты debug. Повтор учитывается отдельно. QA считает пары ориентаций, release считает каждую ориентацию отдельно. Прочерк означает отсутствие такого прогона.

| Среда | Прошли | Ошибки | Пропуски | Без окончания | Повтор прошёл | Повтор упал | QA успешно / запущено | Release успешно / план |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Compact | 262 | 36 | 8 | 1 | 32 | 5 | 9/9 | 18/18 |
| Standard | 292 | 6 | 8 | 1 | 2 | 5 | 9/9 | 18/18 |
| Large | 295 | 5 | 7 | 0 | 0 | 5 | 9/9 | 18/18 |
| Wide | 288 | 12 | 7 | 0 | 1 | 11 | 0/9 | 18/18 |
| Wide240 | 293 | 12 | 2 | 0 | 1 | 11 | 9/9 | 18/18 |
| Landscape_A | 290 | 13 | 2 | 2 | 2 | 13 | 9/9 | 18/18 |
| Medium | 286 | 14 | 7 | 0 | 3 | 11 | 7/9 | 18/18 |
| Tablet | — | — | — | — | — | — | — | 18/18 |
| Phone | — | — | — | — | — | — | — | 18/18 |

## Повторные ошибки

- `ExampleInstrumentedTest#useAppContext` — Compact, Standard, Large, Wide, Wide240, Landscape_A, Medium.
  - ExampleInstrumentedTest.kt:22 org.junit.ComparisonFailure: expected:&lt;com.[example.citygame]&gt; but was:&lt;com.[cosmicpickle.citychain]&gt;
- `CatalogMemoryQualificationTest#repeatedRealCatalogStartsReleasePayloadOn256MiBHeap` — Landscape_A, Medium.
  - CatalogMemoryQualificationTest.kt:34 java.lang.AssertionError: Acceptance requires the original 256 MiB managed heap expected:&lt;268435456&gt; but was:&lt;402653184&gt;
  - CatalogMemoryQualificationTest.kt:34 java.lang.AssertionError: Acceptance requires the original 256 MiB managed heap expected:&lt;268435456&gt; but was:&lt;201326592&gt;
- `OnDemandCatalogPerformanceTest#boundedThreeLanguageSearchLatencyAndParity` — Compact, Standard, Large, Wide, Wide240, Landscape_A, Medium.
  - OnDemandCatalogPerformanceTest.kt:33 java.lang.IndexOutOfBoundsException: Index: 10, Size: 9
  - OnDemandCatalogPerformanceTest.kt:33 java.lang.IndexOutOfBoundsException: Index 10 out of bounds for length 9
- `CaptionHistoryPresentationTest#longCountryReflowsByWidthAndFontScaleWithFullAccessibleText` — Landscape_A.
  - CaptionHistoryPresentationTest.kt:423 java.lang.AssertionError
- `CorrectionEvidenceTest#intermediateScrollFramesKeepNamesAndChangeMain` — Landscape_A.
  - CorrectionEvidenceTest.kt:72 java.lang.AssertionError
- `CorrectionPresentationTest#hintDoesNotSubmitAndBusyRejectsEditsWithoutLosingIme` — Compact, Standard, Large, Wide, Wide240, Landscape_A, Medium.
  - CorrectionPresentationTest.kt:145 java.lang.AssertionError: Failed to perform text input.
  - CorrectionPresentationTest.kt:152 java.lang.AssertionError: Failed to perform text input.
  - CorrectionPresentationTest.kt:152 java.lang.AssertionError: Failed to assert the following: (Text + InputText + EditableText contains 'Рыбинск' (ignoreCase: false))
- `GamePresentationTest#hintDoesNotSubmitAndBusyRejectsEditsWithoutLosingIme` — Compact, Standard, Large, Wide, Wide240, Landscape_A, Medium.
  - GamePresentationTest.kt:179 java.lang.AssertionError: Failed to perform text input.
  - GamePresentationTest.kt:186 java.lang.AssertionError: Failed to perform text input.
  - GamePresentationTest.kt:186 java.lang.AssertionError: Failed to assert the following: (Text + InputText + EditableText contains 'Рыбинск' (ignoreCase: false))
- `HighScoresPresentationTest#largeFontPreservesFullExtremeValuesAndLastRow` — Wide, Wide240, Landscape_A.
  - HighScoresPresentationTest.kt:829 java.lang.AssertionError
- `LandscapeGamePresentationTest#realImeGeometryHintAndPortraitRoundTrip` — Wide.
  - LandscapeGamePresentationTest.kt:110 java.lang.AssertionError: Failed to assert the following: (Text + InputText + EditableText contains 'Рыбинск' (ignoreCase: false))
- `LandscapeMenuPresentationTest#longOptionsUseThreeDotsWithFullSemanticsAndScaleRecalculation` — Wide240, Landscape_A.
  - LandscapeMenuPresentationTest.kt:118 java.lang.AssertionError
- `NotebookBackgroundTest#gridAndSingleMarginKeepTheirDpSizeInBothOrientations` — Wide240.
  - NotebookBackgroundTest.kt:51 java.lang.AssertionError: vertical grid at 2*24
- `ScoreGainPresentationTest#popupNeverErasesRingPixels` — Medium.
  - ScoreGainPresentationTest.kt:480 java.lang.AssertionError: expected:&lt;-793373&gt; but was:&lt;-793630&gt;
- `ScoreGainPresentationTest#ringMatchesScoreTrackAndHistoryLetterAcrossThemes` — Landscape_A.
  - ScoreGainPresentationTest.kt:398 java.lang.AssertionError: expected:&lt;4288413&gt; but was:&lt;12507892&gt;
- `StableImePresentationTest#nativeCompactCClosingFreezesScrolledPoseAndRestoresBase` — Large, Wide240, Landscape_A, Medium.
  - StableImePresentationTest.kt:231 java.util.NoSuchElementException: List is empty.
  - StableImePresentationTest.kt:231 java.lang.AssertionError: This scenario requires the compact profile expected:&lt;C&gt; but was:&lt;A&gt;
- `CompletionActivityTest#exitKeepsGameGeometryUntilMenu` — Compact, Standard, Medium.
  - CompletionActivityTest.kt:108 androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 20000 ms
- `EnglishAcceptanceTest#productionEnglishCatalogPresentationPersistenceAndGame` — Medium.
  - EnglishAcceptanceTest.kt:120 androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 15000 ms
- `GameInputActivityTest#landscapeRoundTripRetainsSessionAndDraftWithoutWritingPortraitCache` — Wide.
  - GameInputActivityTest.kt:553 java.lang.AssertionError: expected:&lt;651&gt; but was:&lt;900&gt;
- `ImeCacheIntegrationTest#acceptedImeBaseSurvivesReopenWithoutInvalidatingGameOrDifficulty` — Wide.
  - ImeCacheIntegrationTest.kt:166 java.lang.AssertionError: Failed: assertExists.
- `PortraitTypographyTest#english` — Wide.
  - PortraitTypographyTest.kt:421 androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 10000 ms
- `PortraitTypographyTest#russian` — Wide.
  - PortraitTypographyTest.kt:421 androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 10000 ms
- `PortraitTypographyTest#ukrainian` — Wide.
  - PortraitTypographyTest.kt:421 androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 10000 ms
- `ThemeActivityTest#dividerFollowsThemeAcrossScreensAndRotation` — Wide240.
  - ThemeActivityTest.kt:89 java.lang.AssertionError: light x=0 channel=16 expected:&lt;255.0&gt; but was:&lt;0.0&gt;
- `UkrainianAcceptanceTest#ukrainianPresentationGameAndKeyboardInBothOrientations` — Medium.
  - UkrainianAcceptanceTest.kt:111 androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 15000 ms
- `CompletionDialogPresentationTest#initialFocusAndNameWidthsRespectSeventyPercentAndFullScore` — Wide240, Landscape_A.
  - CompletionDialogPresentationTest.kt:165 java.lang.AssertionError
- `CompletionDialogPresentationTest#largeScoreStacksInsteadOfSqueezingName` — Wide240, Landscape_A.
  - CompletionDialogPresentationTest.kt:79 java.lang.AssertionError: Failed: assertExists.
- `CompletionDialogPresentationTest#removingPendingDialogCancelsItsLateImeCompletion` — Medium.
  - CompletionDialogPresentationTest.kt:211 java.lang.AssertionError

## Прошли при повторе

- `AiReplyInputTest#hintGlassAndFiveRaysFollowThemeAndFadeTogether` — Compact.
- `CorrectionEvidenceTest#realLatinImeKeysDoNotReplaceOrCompleteWord` — Medium.
- `CorrectionPresentationTest#actualEditorFlagsAndCompositionRemainTextAndKeepGameHint` — Compact.
- `CorrectionPresentationTest#baselineGeometryAccessibilityAndDistinctCallbacks` — Compact.
- `CorrectionPresentationTest#historyEmptyOneTwoAppendAndReflowKeepFullNames` — Compact.
- `CorrectionPresentationTest#largeFontLongNamesAndRealImeFinalScrollKeepEditor` — Compact.
- `CorrectionPresentationTest#squareBoundsAndMarginsAcrossFontScalesAndWidths` — Compact.
- `FirstGameDrawTest#firstDrawWithFreshAndCompatibleSettings` — Compact.
- `GamePresentationTest#baselineGeometryAccessibilityAndDistinctCallbacks` — Compact.
- `GamePresentationTest#hintCursorEndsForEveryLengthAndManualSelectionSurvivesUpdates` — Compact.
- `GamePresentationTest#historyEmptyOneTwoAppendAndReflowKeepFullNames` — Compact.
- `GamePresentationTest#largeFontLongNamesAndRealImeFinalScrollKeepEditor` — Compact.
- `HighScoresPresentationTest#largeFontPreservesFullExtremeValuesAndLastRow` — Compact.
- `HighScoresPresentationTest#onlyExceptionalScoreMovesBelowName` — Compact.
- `ImeResizeEvidenceTest#captureMeasuredAndControlledStatesAndTransition` — Compact.
- `ImeResizePresentationTest#historyAndCompletedMeasurementsRemainIndependent` — Compact.
- `ImeResizePresentationTest#measuredScenariosPromoteOnlyAAndRestoreLastBase` — Compact.
- `ImeResizePresentationTest#realImeRetainsFocusHintSubmitBusyAndExplicitDismissal` — Compact.
- `MainMenuPresentationTest#largeFontPreservesReachability` — Compact.
- `MainMenuPresentationTest#referenceOrderAndEqualWidthsAndReachableReady` — Compact.
- `MainMenuPresentationTest#retryReturnsToReadyWithoutRealStorage` — Compact.
- `MessagePresentationTest#centeredReserveAndLocalFitSurviveRotation` — Standard, Landscape_A.
- `PreReleaseMatrixTest#languagesThemesOrientationsWithRealIme` — Medium.
- `ScoreBarPresentationTest#browsingEarlierMovesKeepsHeaderAndMultiplierInPlace` — Compact.
- `StableImePresentationTest#bAndCFreezeUntilClosedAndRestoreOnce` — Compact.
- `StableImePresentationTest#closeBeforeConfirmationKeepsPreviousBase` — Compact.
- `StableImePresentationTest#firstVisibleFrameAndFittingAStayStillThroughEveryControlledFrame` — Compact.
- `StableImePresentationTest#interruptedAnimationFreezesAndReopensFromShownPose` — Compact.
- `StableImePresentationTest#nativeCloseWithoutAnimationsRestoresConfirmedPose` — Compact.
- `StableImePresentationTest#nativeCompactCClosingFreezesScrolledPoseAndRestoresBase` — Compact.
- `StableImePresentationTest#nativeImeTrajectoryHintAndSubmit` — Compact.
- `ThemeFrameSynchronizationTest#gameBackgroundsSwitchInTheSameFrame` — Compact.
- `ThemeFrameSynchronizationTest#scoresBackgroundsSwitchInTheSameFrame` — Compact.
- `ThemePresentationTest#threeLanguagesLargeFontAndHistoryScrollKeepGeometry` — Compact.
- `AboutActivityTest#localizedNavigationPreservesSettingsAndAboutAcrossRotation` — Compact.
- `CompletionActivityTest#boosterTracksActiveTimeAcrossBackgroundRotationAndKeyboard` — Wide, Wide240.
- `CompletionActivityTest#lowScoreFromGameAppearsOnlyOnPersonalPage` — Landscape_A.
- `CompletionActivityTest#paidHintRowInCompactConfigurations` — Standard.
- `CompletionDialogPresentationTest#landscapeImeScrollKeepsControlsReachableAndInsideDoesNotDismissFullWin` — Medium.

## Не закрыты повтором


## Пропуски runner

- `CatalogPerformanceTest#measurePreparedCatalog` — Compact, Standard, Large, Wide, Wide240, Landscape_A, Medium.
- `HistoryTouchScrollTest#landscape` — Compact, Standard, Large, Wide, Medium.
- `HistoryTouchScrollTest#portrait` — Compact, Standard, Large, Wide, Medium.
- `HistoryTouchScrollTest#portraitAtBaseScale` — Compact, Standard, Large, Wide, Medium.
- `ScoreGainPresentationTest#scrollingPortraitUsesInputFrame` — Compact.
- `StableImePresentationTest#nativeCompactCClosingFreezesScrolledPoseAndRestoresBase` — Standard.
- `PortraitTypographyTest#tabletRecoversAfterLandscapeKeyboard` — Compact, Standard, Large, Wide, Medium.
- `PortraitTypographyTest#tabletRestoresRenderedSizesAfterRotation` — Compact, Standard, Large, Wide, Medium.
- `ReleaseAcceptanceTest#productionReleaseAllLanguagesBothOrientations` — Compact, Standard, Large, Wide, Wide240, Landscape_A, Medium.
