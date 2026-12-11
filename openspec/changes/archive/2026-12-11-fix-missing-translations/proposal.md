## Why

Android Lint reports 149 MissingTranslation errors because the Russian interface currently lives in unqualified resources while values-ru defines only the launcher name. English should provide the complete Android fallback so missing translations remain detectable.

## What Changes

- Move existing English text into values and Russian text into values-ru. Preserve Ukrainian resources and all localized application labels.
- Remove redundant English overrides. Preserve the selected game language, catalogs, formatting and offline availability.
- Expand JVM resource tests and verify a fresh debug Lint report with no MissingTranslation findings. Use host checks only.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `localized-game-presentation` requires complete English fallback resources and explicit Russian and Ukrainian translations.

## Impact

Affects strings.xml, statistics.xml and milestones.xml under app/src/main/res and EnglishResourcesTest. No copy edits, catalog updates, settings migration, lint suppression or emulator runs.
