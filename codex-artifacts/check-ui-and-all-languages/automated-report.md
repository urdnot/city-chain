# Автоматические проверки

Кандидат02 исправляет только эффект записи IME-кэша. Полный baseline кандидат01 сохранён; на C2 повторены 11 связанных Android-проверок и один scoped release smoke RU/UK/EN. Это не повтор полного набора. JVM/lint и независимые тесты относятся к C1; основание переноса — неизменность их кода и данных. Отдельный debug observer живого InputConnection включается только extra `recordInputConnection=true`.

## JVM и lint

JVM: **262/262 Passed**, Failed/Skipped=0.

| Модуль | Tests | Failed | Skipped |
|---|---:|---:|---:|
| game-core | 168 | 0 | 0 |
| app | 10 | 0 | 0 |
| catalog-tool | 60 | 0 | 0 |
| console-game | 24 | 0 | 0 |

Lint: 0 ошибок, 25 предупреждений. Снимок XML/HTML/txt и JUnit — raw reports/. Сборки: logs/build-jvm-lint.log, build-remaining.log; catalog-tool-recheck.log подтверждает полный повтор60 тестов после исходного отказа фикстуры.

## Android — уникальные методы

| Группа | Passed | Failed | Skipped | NotRun |
|---|---:|---:|---:|---:|
| functional | 214 | 0 | 0 | 0 |
| special | 3 | 0 | 0 | 2 |
| supplemental | 5 | 0 | 0 | 0 |

Всего в источниках: 224 методов. Инвентарь с источником/строкой/последним результатом: android-test-inventory.json; вся история попыток: raw android-result-history.json. Это не сумма повторных прогонов.

Functional — исходные214 методов; special — bounded benchmark, heap/statistics и два незапущенных диагностических метода; supplemental — пять новых методов матрицы/release/update с явно ограниченным scope. Успех одного scoped ReleaseAcceptanceTest не выдаётся за один монолитный проход всех случаев.

## Сохранённые причины и адресные исправления

- EnglishFeatureTest: устаревшая RU/PPLX-фикстура; отдельный разрешённый RU-город и сохранённые отрицательные проверки.
- About: цикл трёх тем вместо прежних двух; runtime: актуальные SHA/version и сравнение значений вместо identity; GameRealCatalog: явный RU с возвратом исходного языка; GameInput: учтена задержка до dispatch AI.
- Кадры темы: сравнение геометрии после native settle, целиком старый кадр допускается только в t=0; далее оба слоя обязаны стать целевыми.
- AppTaskExit: стабильный app-bar-close вместо русской подписи; обязательны удаление task, DESTROYED и новый запуск. Физический крестик проверен отдельно.
- Снимки поворота/диалогов: ожидание native surfaces/окончательного IME viewport, исходные отказы сохранены.
- Спорный composing/commit: тест теперь использует живой InputConnection, полученный Android, а не создаёт параллельный вручную. Все прежние проверки строки/фокуса/IME сохранены; адресный повтор Passed.
- Готовность IME-cache: QA-001 исправлен после явного согласования; Standard7/Compact4 Passed на C2, затем release smoke3 языков Passed. Исходный отказ C1 сохранён. Логи: candidate-02/logs/qa001-*-recheck.txt и final-three-language-release-smoke.txt.

Операционные отказы: ошибочно включённые helper-классы без @Test, неподходящий Standard для native Compact-C, SystemUI ANR эмулятора, прерванный запуск About, устаревший test APK, неподтверждённое раннее offline-состояние, неудачное изменение wm-разрешения. Они сохранены; успешные подходящие повторы/границы приведены в coverage-map и matrix.json. Исторический телефонный OOM18.11 не относится к этому кандидату26.11.

Два optional диагностических метода не запускались. CatalogPerformanceTest использует текущий backend, но также удерживает RAM-эталон; не называть его несуществующим/старым backend. Текущая квалификация скорости — отдельный bounded on-demand тест всех3 языков.
