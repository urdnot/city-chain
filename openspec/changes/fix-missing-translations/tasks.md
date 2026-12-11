## 1. Resource migration

- [x] 1.1 Record the 149 debug MissingTranslation findings and snapshot effective EN, RU and UK text, including the separate Russian app_name, before editing.
- [x] 1.2 Move Russian strings, statistics and milestones into values-ru. Keep exactly one Russian label. Promote English equivalents to values and remove redundant values-en files. Preserve Ukrainian and unrelated resources.
- [x] 1.3 Compare the resulting language maps with the snapshots and run :app:processDebugResources. Resolve unexpected content changes or resource merge errors.

## 2. Host regression coverage

- [x] 2.1 Update EnglishResourcesTest for all three locales and files. Check typed key coverage, duplicates, nonempty translations, format arguments, localized plural quantities and launcher labels.
- [x] 2.2 Run :app:testDebugUnitTest and resolve regressions related to the resource move.

## 3. Lint acceptance

- [x] 3.1 Run :app:lintDebug with MissingTranslation enabled and inspect the regenerated app/build/reports/lint-results-debug.xml. Require zero findings for that ID across the report and confirm all 149 original findings are gone.
- [x] 3.2 Report before and after counts, JVM results and any unrelated lint issues separately. Do not start emulators or run device tests.
