# Матрица приёмки кандидат02

AppAcceptance: **Ready**. PlayPreparation: **Pending**.

C1 full baseline retained with explicit resultCandidate per row; C2 targeted layout rechecks and final portrait RU/UK/EN release smoke. Phone C2 installed SHA verified, no claim of repeated full phone matrix.

Пути evidence относительно rawRoot кандидат02; ../candidate-01 обозначает сохранённый исходный результат.

| ID | Кандидат результата | Итог | Обязательна | Свидетельство |
|---|---|---|---|---|
| JVM | candidate-01 | Passed | Да | ../candidate-01/jvm-results.json, ../candidate-01/reports/ |
| LINT | candidate-01 | Passed | Да | ../candidate-01/reports/lint/ |
| ANDROID | candidate-01 + candidate-02 | Passed | Да | ../candidate-01/android-method-results.json, ../candidate-01/android-result-history.json, logs/qa001-standard-recheck.txt, logs/qa001-compact-recheck.txt |
| CATALOG | candidate-01 | Passed | Да | ../candidate-01/catalog-package-report.json, ../candidate-01/logs/android-functional.txt |
| PERF | candidate-01 | Passed | Да | ../candidate-01/logs/phone-on-demand-performance.txt, ../candidate-01/performance/ |
| MEMORY | candidate-01 | Passed | Да | ../candidate-01/performance/memory-256m.json |
| STARTUP | candidate-01 | Passed | Да | ../candidate-01/startup-samples.json, ../candidate-01/startup-summary.json, ../candidate-01/warm-app-samples.json, ../candidate-01/warm-app-samples.json, ../candidate-01/logs/warm-app-measurements.txt |
| UPDATE | candidate-01 | Passed | Да | ../candidate-01/logs/update-seed-previous.txt, ../candidate-01/logs/update-verify-current.txt |
| PACKAGING | candidate-02 + byte-identical C1 native audit | Passed | Да | package-verification.json, logs/signature.txt, logs/badging.txt, logs/zipalign-16kb.txt, ../candidate-01/elf-alignment.json |
| UI-ru-light-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-ru-light-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-ru-dark-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-ru-dark-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-ru-notebook-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-ru-notebook-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| RELEASE-Standard-ru-portrait | candidate-01 | Passed | Да | ../candidate-01/initial-results/standard-release-dialog-handoff-race.txt, ../candidate-01/logs/standard-release-en-landscape-recheck.txt, ../candidate-01/evidence/compact/ |
| RELEASE-Standard-ru-landscape | candidate-01 | Passed | Да | ../candidate-01/initial-results/standard-release-dialog-handoff-race.txt, ../candidate-01/logs/standard-release-en-landscape-recheck.txt, ../candidate-01/evidence/compact/ |
| RELEASE-physical-ru-portrait | candidate-01 | Passed | Да | ../candidate-01/ui/RZCY1034EGR/, phone-observations.md |
| RELEASE-physical-ru-landscape | candidate-01 | Passed | Да | ../candidate-01/ui/RZCY1034EGR/, phone-observations.md |
| OFFLINE-ru | candidate-01 | Passed | Да | ../candidate-01/logs/compact-confirmed-offline-release.txt, ../candidate-01/logs/compact-offline-confirmed.txt, ../candidate-01/logs/compact-offline-after.txt, ../candidate-01/evidence/compact-offline/ |
| COMPACT-ru | candidate-01 | Passed | Да | ../candidate-01/logs/compact-final-boundary-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-150.txt, ../candidate-01/logs/resume-compact-dialogs-uk-150-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-en-200.txt, ../candidate-01/evidence/compact-dialogs/ |
| UI-uk-light-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-uk-light-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-uk-dark-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-uk-dark-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-uk-notebook-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-uk-notebook-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| RELEASE-Standard-uk-portrait | candidate-01 | Passed | Да | ../candidate-01/initial-results/standard-release-dialog-handoff-race.txt, ../candidate-01/logs/standard-release-en-landscape-recheck.txt, ../candidate-01/evidence/compact/ |
| RELEASE-Standard-uk-landscape | candidate-01 | Passed | Да | ../candidate-01/initial-results/standard-release-dialog-handoff-race.txt, ../candidate-01/logs/standard-release-en-landscape-recheck.txt, ../candidate-01/evidence/compact/ |
| RELEASE-physical-uk-portrait | candidate-01 | Passed | Да | ../candidate-01/ui/RZCY1034EGR/, phone-observations.md |
| RELEASE-physical-uk-landscape | candidate-01 | Passed | Да | ../candidate-01/ui/RZCY1034EGR/, phone-observations.md |
| OFFLINE-uk | candidate-01 | Passed | Да | ../candidate-01/logs/compact-confirmed-offline-release.txt, ../candidate-01/logs/compact-offline-confirmed.txt, ../candidate-01/logs/compact-offline-after.txt, ../candidate-01/evidence/compact-offline/ |
| COMPACT-uk | candidate-01 | Passed | Да | ../candidate-01/logs/compact-final-boundary-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-150.txt, ../candidate-01/logs/resume-compact-dialogs-uk-150-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-en-200.txt, ../candidate-01/evidence/compact-dialogs/ |
| UI-en-light-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-en-light-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-en-dark-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-en-dark-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-en-notebook-portrait | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| UI-en-notebook-landscape | candidate-01 | Passed | Да | ../candidate-01/logs/standard-settled-evidence-and-window.txt, ../candidate-01/evidence/standard/pre-release-matrix/ |
| RELEASE-Standard-en-portrait | candidate-01 | Passed | Да | ../candidate-01/initial-results/standard-release-dialog-handoff-race.txt, ../candidate-01/logs/standard-release-en-landscape-recheck.txt, ../candidate-01/evidence/compact/ |
| RELEASE-Standard-en-landscape | candidate-01 | Passed | Да | ../candidate-01/initial-results/standard-release-dialog-handoff-race.txt, ../candidate-01/logs/standard-release-en-landscape-recheck.txt, ../candidate-01/evidence/compact/ |
| RELEASE-physical-en-portrait | candidate-01 | Passed | Да | ../candidate-01/ui/RZCY1034EGR/, phone-observations.md |
| RELEASE-physical-en-landscape | candidate-01 | Passed | Да | ../candidate-01/ui/RZCY1034EGR/, phone-observations.md |
| OFFLINE-en | candidate-01 | Passed | Да | ../candidate-01/logs/compact-confirmed-offline-release.txt, ../candidate-01/logs/compact-offline-confirmed.txt, ../candidate-01/logs/compact-offline-after.txt, ../candidate-01/evidence/compact-offline/ |
| COMPACT-en | candidate-01 | Passed | Да | ../candidate-01/logs/compact-final-boundary-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-150.txt, ../candidate-01/logs/resume-compact-dialogs-uk-150-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-en-200.txt, ../candidate-01/evidence/compact-dialogs/ |
| COMPACT-en-200 | candidate-01 | Passed | Да | ../candidate-01/logs/compact-final-boundary-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-150.txt, ../candidate-01/logs/resume-compact-dialogs-uk-150-recheck.txt, ../candidate-01/logs/resume-compact-dialogs-en-200.txt, ../candidate-01/evidence/compact-dialogs/ |
| BOUNDARY-Large | candidate-01 | Passed | Да | ../candidate-01/logs/large-prepared-avd-release.txt, ../candidate-01/evidence/large/ |
| BOUNDARY-Wide | candidate-01 | Passed | Да | ../candidate-01/logs/resume-wide-320dpi-release.txt, ../candidate-01/logs/resume-wide-effective-density.txt, ../candidate-01/evidence/wide-320dpi/ |
| IME-CACHE-READINESS | candidate-02 | Passed | Да | logs/qa001-standard-recheck.txt, logs/qa001-compact-recheck.txt |
| DIAGNOSTIC-CatalogNameReadProfilingTest | candidate-01 | NotRun | Нет |  |
| DIAGNOSTIC-CatalogPerformanceTest | candidate-01 | NotRun | Нет |  |

Финальный C2 smoke: портрет RU/UK/EN, распределённые темы; Passed. Полная C1 матрица не выдаётся за повторённую на C2. Optional NotRun не равны Passed. Ручной TalkBack исключён; принятое ограничение красного на чёрном сохранено.
