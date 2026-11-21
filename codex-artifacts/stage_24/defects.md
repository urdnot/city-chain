# Текущий итог:блокирующих дефектов нет

ACC24-005 закрыт после отдельно согласованного big-font-scale-hint-issue и release-повтора на кандидат02. Все описания OPEN/NotReady ниже сохранены как история кандидат01, а не текущий статус. ACC24-004 остаётся ограничением отчёта инструмента, не блокером продукта.

# Stage24 defect history

## ACC24-001 — obsolete RU count in EnglishAcceptanceTest (test, corrected)
Initial controlled run: 34/35 pass; expected33401 vs actual34831 at line47. Independent current SQL/manifest confirms34831. Only expected count updated; original failure retained in logs/android-controlled.txt.

## ACC24-002 — English test assumes RU initial menu (test, corrected)
Addressed retry then failed looking for Russian Next language while initial language was UK. Test now selects the direction and localized label using current availableLanguages/GameStrings, and restores any initial language. Final addressed retry: 1/1 Passed,52.461s (android-english-language-retest.txt). No main application change.

## ACC24-003 — benchmark instrumentation includes debug-only UI hosts (test configuration, user-approved correction)
Original benchmark compilation failed because design/UI/session tests reference debug hosts. First attempted exclude API was unavailable in AGP9.2; inspected installed AGP sources, then isolated benchmark source roots to data tests and shared fixtures only when stage7Benchmark=true. Debug source roots unchanged. User approved this scope. Final benchmark build successful30s; runtime benchmark1/1 Passed71.104s; exact p95=0.072500ms and fuzzy p95=6.195462ms, existing budgets passed. All failed build logs retained.

## ACC24-004 — benchmark fuzzyExecuted uses Russian normalizer for every language (tool reporting limitation)
Measurement.kt Outcome.of normalizes with RussianCityNameNormalizer. EN and some UK rows incorrectly say fuzzyExecuted=false even when actual resolution status is Fuzzy. Existing resolver timing/status/target-found data remain usable; preserve raw console and derive comparisons from actual status. Do not infer EN/UK fuzzy coverage from this boolean. Tool code not changed in stage24.

## Automation setup notes (not product failures)
Initial temporary UI helper assumed EditText and input contentDescription were the same node. Compose exposes the label on an ancestor. Corrected helper to locate label and editable text separately; initial helper logs retained. No product defect inferred from those automation errors.

No product crash/OOM/ANR established in completed controlled passes. This statement does not replace remaining release/matrix checks.

## ACC24-005 — English input caption overlap at Compact font150% (product, OPEN)

Major visual/accessibility defect, blocks mandatory Compact-en acceptance. The floating label wraps but is measured unconstrained; opaque background masks Wamba glyphs and clear control. Detailed cause/scope/evidence: proposed-fixes/acc24-005-input-caption.md. User chose to finish NotReady without product correction and asked reproduction steps. Compact semantic smoke results revised after image review; original preliminary JSON retained.

Localized dialog test initial assertion read an unmerged Button with text in its child. Corrected test to read merged semantics without dropping text checks; addressed retry1/1 Passed,9 language/kind renderings. AVD restoration initially needed reconnect after snapshot load; original Compact font1.3 subsequently verified after reopen from saved snapshot.

Signed release confirmation: compact-release-repro/021-en-release-caption-overlap.png, Wamba entered without Submit. Original Compact snapshot restored afterwards, font_scale1.3 verified, own emulator stopped. See acceptance-report.md; final NotReady.

## ACC24-005 — CLOSED на кандидат02

Фактическая release-регрессия исправлена:Wamba/Compact/API24/font150%/IME, буква в кавычках сохранена, перекрытия нет. RU/UK/EN Compact3/3 и финальный телефон3/3 Passed. Исходные отказы/снимки сохранены в candidate-01. Полный scope и ограничения:acceptance-report.md.
