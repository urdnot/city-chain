# Gate A — passed

Environment: dedicated CityGame_Manual_Standard_API24, emulator-5560, Android 7/API24, x86_64; system locale `en-US`. The existing emulator-5554 was not controlled. No physical phone was connected or changed. Initial emulator snapshot: stage19_before_no_animation. Only the dedicated emulator's temporary size/density/font configuration was used for tight screenshots; restore that snapshot after the stage's final checks.

The original catalog is unchanged: SHA-256 `80f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9`. It remains the accepted schema2 RU catalog, accessed through the existing adapter during block A.

## Automated evidence

- `-PcoreOnly=true :game-core:test`: 151 tests passed (logs/core-final.log). Existing RU normalization, Unicode, exact/fuzzy, engine, score, AI and surrender checks plus artificial language-profile tests. The first synthetic test run exposed a wrong reservoir-sampling expectation in the test; correcting its deterministic random fixture made the unchanged production algorithm pass.
- `:app:testDebugUnitTest`: 86 tests passed, no failures (logs/gate-a-unit-final.log). This includes language storage decoding/persistence, no read-time rewrite, FIFO switching, immediate Start, late emission and write-error retention. The focused settings/coordinator rerun passed 22 tests before the final full app unit run.
- `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`: passed.
- Native instrumentation: 36 tests passed in 76.878 s (logs/gate-a-native.txt). Classes: GameLocalizationTest, MenuScreensTest, GameInputActivityTest, CompletionDialogPresentationTest, HighScoresPresentationTest, SettingsStorageTest. Their assertions cover exact RU strings, resource parameters, context-scoped language/font replacement, selector boundaries, all input/cursor/hint tests, history, rotation, IME focus/back/gate, completion actions/errors, long name/score, Scores and independent durable settings owners.

Commands use `JAVA_HOME=C:\Program Files\Android\Android Studio\jbr`. Native runner command after installing both debug APKs:

```powershell
& "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" -s emulator-5560 shell am instrument -w -r -e class com.example.citygame.session.GameLocalizationTest,com.example.citygame.session.MenuScreensTest,com.example.citygame.session.GameInputActivityTest,com.example.citygame.ui.completion.CompletionDialogPresentationTest,com.example.citygame.design.HighScoresPresentationTest,com.example.citygame.data.settings.SettingsStorageTest com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
```

## Presentation and smoke evidence

Images and matching UI XML are under build/stage_20/screenshots. Inspected menu-standard.png, menu-tight.png, scores-tight.png, game-standard.png and dialog-standard.png/dialog-tight.png. Tight configuration is 720×1280,360dpi,font1.3; standard is 786×1704,320dpi,font1.0. Emulator screenshots can include letterboxing after a size override. An initial menu-tight capture still showed the foreground prototype dialog; it was replaced after explicitly relaunching the production activity.

Production smoke opened the menu, Scores, returned and started a real catalog game: Мадрид / Испания, required д. The screenshot shows the original Russo One, Russian labels and Cyrillic keyboard while the system locale stays English. Tight Scores retains its existing scrolling. Long-score dialog renders the full score with existing wrapping behavior. No layout, game rules, IME policy or visual redesign was introduced.

User-facing literal audit: production menu/game/Scores/completion/action/accessible text now resolves from default RU string resources, including full parameterized phrases. Remaining Cyrillic Kotlin literals under production UI are preview data and the two history text-measurement samples; they are explicitly allowlisted in presentation-and-settings.md. Completion errors are semantic enum values. Core has no Android resource dependency. Glyph evidence and limits are in glyph-audit.md.

Production runtime and presentation registries are both `[ru]`; the language arrows stay bounded/disabled. Known uk/en/es codes and synthetic test injections do not activate real rules, city data, translations or fonts. This gate does not claim block B metadata/import/consumer work is complete and does not repeat the full stage19 matrix.
