# Продолжение приёмки, 2026-11-17

## Кандидат и ACC-001

Исходная ревизия `a72d791cad7aba610a46c4b84dd150ce09d4a57d` плюс явно разрешённое пользователем исправление единственного ожидания версии в `PriorityReleaseTest.kt:30`: `catalog-tool-3` → `catalog-tool-4`. Production-код и каталог не менялись. Дифф: `build/acceptance/stage_19/inventory/acc001-approved-fix.diff`.

Адресный повтор пяти тестов PriorityReleaseTest успешен, exit=0 (`logs/acc001-retest.log`, `PriorityReleaseTest-retest.xml`). ACC-001 закрыт этим повтором и последующим полным каталожным набором.

## JVM — задача 2.1 выполнена

| Модуль | Тесты | Failures/errors |
| --- | ---: | ---: |
| game-core | 146 | 0/0 |
| app | 82 | 0/0 |
| catalog-tool | 42 | 0/0 |
| console-game | 20 | 0/0 |
| standalone exact-and-fuzzy-search | 13 | 0/0 |

Всего 303. Доказательства: `logs/jvm-results.json`, `gradle-main-retest.log`, `benchmark-test.log` (exit=0). `app:testDebugUnitTest` во втором основном прогоне up-to-date после выполнения в первом прогоне той же сессии; единственное изменение после него затрагивает тест другого модуля. Длинный benchmark run не выполнялся. Новые тесты не понадобились: существующие наборы покрывают перечисленные JVM-контракты.

## Lint и APK — задача 2.4 выполнена

Первый совместный прогон Lint столкнулся с перезаписью game-core.jar отдельным standalone Gradle-проектом (ZipException: zip file is empty). Это ошибка организации прогона; результаты этого Lint не засчитаны. После окончания обоих процессов Lint и сборки повторены последовательно, `--max-workers=2`: `logs/build-lint-serial.log`, exit=0. Подавления/новый baseline не добавлялись.

Debug: 0 errors, 21 warnings; release: 0 errors, 22 warnings. Предупреждения об обновлениях Gradle/dependencies/SDK не означают изменение зафиксированной среды и оставлены для отдельного сопровождения; RedundantLabel, UnusedResources и ViewConstructor не исправляются этим тестовым изменением. Полный список с путями/строками — `build/acceptance/stage_19/logs/lint-results-{debug,release}.xml`; приёмка продукта не объявлена завершённой только на основании отсутствия lint errors. Kotlin также сообщает прежнее unused expression в тесте PriorityReleaseTest:81 — к изменённой строке версии не относится.

APK текущего кандидата сохранены в `build/acceptance/stage_19/apk/`, SHA — hashes.json. Настоящий release собран через assembleRelease, отдельная QA-копия подписана существующим локальным Android Debug сертификатом, v2/v3 verify успешен. Это не production signing и не benchmark build type. Сертификат SHA256 `05c68f5bcccd3b7cf85547759b014df933f12c79e2a0112ea6444adcc7dabff2` совпадает с установленным на телефоне.

`release-debuggable.txt` = false; manifest содержит только production MainActivity и библиотечные компоненты, без INTERNET permission и debug-only hosts. Оба classes*.dex проверены на package/классы debug-прототипов, SessionLifecycleHost, MenuTestHost, CompletionDialogPreview и PrototypeActivity — совпадений нет. Runtime-фабрика MainActivity создаёт обычный GameViewModelFactory; debug-only переопределения отсутствуют. Сохранённый стартовый TOP10 является согласованными продуктовыми данными. Каталог из APK по SHA совпадает с текущим pplc-bonus-v1. Доказательства: release-manifest.txt, release-dex-assets-check.txt, release-signature.txt, release-badging.txt.

## Android и ручная матрица

Текущий debug/test APK установлен поверх данных собственного Standard AVD emulator-5560; effective 786×1704 px, 320 dpi =393×852 dp, API24, fontScale1.0, AOSP LatinIME7.0. Существующий emulator-5554 не менялся. Android session/data набор выполняется с явным исключением CatalogPerformanceTest; результат будет добавлен после завершения. Записи системных параметров телефона запрещены, TalkBack исключён пользователем.

### Фактическое продолжение Android/телефона

Пакет 89 тестов был явно прерван после 54 успешно завершённых проверок из-за зависания теста55. Отдельный повтор handoff дал failure по timeout180000 на ui.waitForIdle после rotation (ACC-002). Полные задачи2.2/2.3 не закрыты; оставшиеся35 тестов и отдельный presentation/no-animation набор не объявляются пройденными.

Release установлен на телефон через install-r без очистки данных. После разблокировки сняты реальные меню и TOP10 (scores-before.xml/PNG); исходная сложность Легкая сохранена. Пользователь выполнил реальный русский ввод: после Астаны принята Анапа, счёт50, AI Абу-Даби, следующая буква и. Доказательства phone/game-easy-loaded.png, keyboard-easy.png, game-easy-after-user.xml/PNG. IME оставалась открытой после принятого хода. Открытие трёх экранов и один ход не заменяют полную release-матрицу четырёх сложностей/ориентаций/выхода.

Частичный аудит исходников: серый #626262 на белом6.1:1; с alpha0.9 у предыдущего элемента истории #727272 —4.81:1; красный #B3261E —6.54:1, при alpha0.9 #BB3C35 —5.51:1. Эти цвета удовлетворяют порогам обычного текста; heading top app bar и диалогов, 48dp селекторы/очистка и полное имя страны в semantics присутствуют. Это не полный аудит фокуса/всех состояний и не закрывает задачу4.5.

## Итог продолжения ACC-002

См. acc002-resolution.md: исправлена синхронизация тестового окна, исходный handoff Passed отдельно и в полном пакете. Полный пакет89:86Passed/3Failed; адресный повтор AppTaskExit на Standard Passed, повтор всего класса и двух IME-методов на Compact variant:8Passed/2Failed. CacheIntegration в тесной среде Passed; сохраняются ACC-003/ACC-004, не исправленные в рамках разрешённого ACC-002. Новые дефекты отделены от закрытого зависания. LintDebug после изменения теста exit0. Production/release APK не менялись.
