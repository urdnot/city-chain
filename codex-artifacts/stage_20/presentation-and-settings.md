# Presentation and settings contracts

Production availability is `[ru]`, independently of the four known stable codes. `GameStrings` resolves whole phrases from Android resources through a configuration context for the selected game language; it never calls `Locale.setDefault`. Parameters use numbered resource placeholders. City/country names remain catalog data. Debug previews and the `Город`/`Страна` text-measurement samples in PositionedCityHistory are intentional non-production-message literals. Icons, numeric score formatting and diagnostic logs are not translations.

`CompletionError` carries semantic error cases across the coordinator boundary. The renderer supplies the existing Russian wording, action descriptions and accessibility text. Heading, live-region, full accessibility labels, focus, cursor requests and IME gates retain their existing behavior. `GamePresentationRegistry` supplies fonts and selector display names; production registers only RU with the original Russo One file. A different family is injected only by an Android test. See glyph-audit.md and its reproducible audit script for coverage and the U+02BC limitation.

DataStore retains the existing `difficulty`, `language`, `imeAvailableHeightPx` and `baseAvailableHeightPx` keys. Language is stored by explicit lowercase code, never enum ordinal/name or translated label. Missing, wrongly typed, unknown or unavailable language values decode to RU without writing anything. Other fields decode independently. No game session or TOP10 keys are added.

The ViewModel-owned coordinator's `selectedSettings` is authoritative after a local selection. Both selectors update it before an asynchronous FIFO write. Each intent writes only its changed preference; a blocked write cannot let a later intent overtake it. Late storage emissions cannot overwrite a locally selected value. Errors stay in internal state and preserve controls and the RAM selection. Start captures that same selection before storage finishes. Returning from Scores or a game uses the same coordinator value; a new process owner reads the durable value. The language selector stops at the ends of the explicitly available ordered list and cannot change a live game.

Related commands (with JAVA_HOME set to Android Studio's bundled JBR):

```powershell
.\gradlew.bat -PcoreOnly=true :game-core:test --max-workers=2
.\gradlew.bat :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin --max-workers=2
node codex-artifacts/stage_20/audit-font.cjs
```

Build/unit-test logs are in build/stage_20/logs. Native verification and screenshots are tracked separately in gate-a-report.md; this document does not substitute for those checks.
