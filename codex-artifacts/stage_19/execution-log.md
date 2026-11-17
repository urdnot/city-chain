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

## Android-регрессия текущего кандидата

Задача2.2 закрыта: android-standard-final.log —88/88. Единственный отдельный сценарий тесного B/C, ImeCacheIntegrationTest.latestAReopensAfterBAndCWithoutInvalidatingGameOrDifficulty, имеет Passed в android-compact-followup.log (current1, STATUS_CODE0) на зарегистрированной Compact variant. Его код, InputRuntimeFactory и production APK не изменены исправлениями ACC-003/004; незатронутое свидетельство сохранено с исходным fingerprint, без выдачи его за запуск нового APK. Для исходной геометрии Compact360×640dp ещё нужен ручной прогон.

Задача2.3 закрыта: session completion/exit —Passed в88/88, presentation11/11, isolated no-animation1/1, после полного восстановления snapshot native handoff1/1 с действующими анимационными кадрами. Числовые поля WindowManager на API24 через dumpsys не выведены; подтверждение восстановления основано на полном снимке RAM/настроек и фактическом native animation trace, не только удалении ключей.

Release-real на телефоне (5.1) завершён: все4 сложности, три экрана, две ориентации/реальные IME, точный/нечёткий ввод, курсор/подсказка, история/страны, отмена/выход в меню/CloseApp, удаление task5579 из Recents и новый запуск меню без игры. Установленный APK извлечён и SHA совпал с QA release. Hard: Хельсингборг → Газа(40) → Адмиралтейский; Expert: Джехром → Минск(20) → Коганеи. Исходная Easy восстановлена, TOP10 не изменился. Raw Recents evidence оставлен только со строками CityGame, без прочих задач телефона.

Offline release: загружен stage17_1_cold, установлен текущий QA release, на собственном AVD отключены wifi/data/eth0; ip route пуст, Active default network:none. Каталог загрузился, первый город Могадишо/Сомали, работает выход без имени и стартовый TOP10. Сеть/данные/APK AVD восстановлены загрузкой stage19_before_no_animation. Снимки offline/*.png/XML и connectivity/routes в inventory. Дополнительные layout presentation8/8: ime-layout-presentation.log, JSON с явно размеченными controlled/native кадрами в ime-frames-evidence/ и landscape-frames-evidence/.

### Продолжение после ACC-005

- Compact: новый отказ ACC-003 BringIntoViewRequester локализован в преждевременном семантическом фокусе. Нажатие на редактор перед заменой и ожидание видимого поля; два адресных набора 10/10, логи acc003-input-focus-fixed-{1,2}.log. ACC-004 и новый тест объявлений Passed в обоих.
- Пересобраны debug/release и test APK, оба lint успешны. ACC005 release QA C8DB86DE… установлен на телефон, извлечён и SHA совпал. Предыдущий кандидат и его свидетельства сохранены.
- Физические жесты прошли: рекорды→меню, клавиатура→закрыта, игра→диалог, Back→отмена без потери города/счёта. Пользователь вернул три кнопки; navigation_mode0, анимации1.0/1.0/1.0, font1.0, show_ime_with_hard_keyboard1. Автоматических системных записей на телефон не было.
- Начат ручной реальный Compact на правильных720×1280/320dpi/font1.0, новом ACC005 release; текущая матрица Standard8/8 сохранена с прежним незатронутым APK. Отчёт обновлён: 6/17, NotReady из-за оставшегося покрытия, а не открытых ACC003/004.

Текущий HEAD повторно считан: 89fc1ec0d1bca184701caf81a00f3bcefa6a4688 (Fix priority release test), содержит ранее согласованные ACC001/002 и исходные материалы приёмки. Исходная ревизия a72d791 сохранена как provenance, а не выдана за нынешний HEAD. Текущие изменения ACC003/004/005 не закоммичены агентом. Source fingerprints: inventory/acc005-final-source-fingerprints.json.

ENV-002: первый UI dump Large после запуска не создал XML; повторный dump и screenshot показали штатное меню. Обвязка повторяет только отсутствие remote XML максимум3 раза, не повторяет игровые отказы как успех. ENV-003: в landscape Large семантический узел hint был частично за app bar; координатное нажатие попало в перекрытую область. Read-ManualFeedback учитывает верхнюю границу и скрывает IME перед чтением/выбором такого узла. Исходный landscape-1-result.json Failed сохранён, результат повтора отдельный landscape-1-retry. Продуктовые изменения в этих случаях не вносились.

Compact и Large: по8/8 реальных партий, обе ориентации/все сложности; Compact — C8DB86DE, Large — тот же текущий QA. Три экрана, неизвестный город/неверная буква/fuzzy/alias/hint, числовой счёт по формуле, AI и выход подтверждены JSON/PNG/XML. Large штатно восстановлен в stage19_large_original; Compact — stage19_compact_original. Эти snapshots сохраняют прежние системные настройки/данные, а не рабочую тестовую конфигурацию.

Варианты Compact: font1.5, density400 (288×512dp), тёмный режим реально подтверждён mCurUiMode0x21 через UiModeService; первая cmd uimode попытка не поддерживалась и не считается Passed. Английская раскладка действительно выбрана через штатный picker, dumpsys mLocale=en_US; предварительные записи subtype0/числового хэша не переключили язык и не засчитаны. Финальные свидетельства dark-effective-* и english-selected.png, logs/compact-{dark-effective,english-selected}.txt. Русская клавиатура и её панель наблюдались во всех исходных реальных партиях. Всё изменялось только на собственном AVD, затем восстановлен полный original snapshot.

Задача3.2 закрыта: Large8/8 (с отдельным landscape-1-retry), Wide8/8, обе ориентации и четыре сложности, реальные партии/три экрана/диалоги; native ambiguity Wide: Неаполь IT ID3172394 rank0.6343726 против US ID4165565 rank0.2625506, фактически Италия/40 очков; повтор отклонён. JSON и XML/PNG в large-manual и wide-manual, новый QA-release C8DB86DE. Прогресс7/17. Исторические отказы обвязки не удалены.

Среда landscape-A: старый cold snapshot не загрузился (cache-диск); свежий original успешно восстановлен перед изоляцией и после неё. Тестовый текст «Млсква» вместо «Москва» вызван12-колоночной планшетной AOSP-раскладкой, не редактором приложения. Helper учитывает smallestWidth≥600dp; фактическая партия landscape-a-retry Passed, Тирана ID3183875→Асмэра,20 очков, IME сохранена. Все секции над IME687px: история221..475, счёт221..329, сообщение371..467, ввод532..644; обе колонки1080px с промежутком32px. Внешней scrollable-полосы нет (прокручивается только история), A подтверждён.

На свежих данных после чисто ландшафтной игры файл preferences отсутствует: inventory/landscape-a-preferences-presence.txt (ожидаемый ls exit1). Это подтверждает отсутствие ландшафтной записи портретной высоты; попытка декодировать сообщение cat как protobuf была ошибкой обвязки и не считается повреждением DataStore. Wide после портрета+ландшафта сохраняет imeAvailableHeightPx651 и expert; landscape не заменил651 своей высотой.

На Standard ambiguity-0 фактическое меню было «Средняя» (снимок сохранён); поле difficulty в JSON исправлено с ошибочной метки вызова1 на2 с явным difficultyEvidence. Рабат MA ID2538475 rank0.85727147 выбран вместо двух MT rank0.33449506/0.19466356, score20. Ход и результат не переписывались; helper теперь читает уровень из сохранённого меню.

ACC006: пользователь2026-11-17 одобрил обновление устаревшего теста. Применено только к CorrectionPresentationTest: длинные города проверяются через scrollToIndex, размер viewport остаётся фиксированным, последние две однострочные пары видимы, первая не видима. Проверка полного имени длинного города, ручного масштаба, счёта, буквы и отсутствия игровых событий сохранена. Production-код не менялся. Конкретный diff заменил предварительный эскиз patch; результат адресного повтора ещё ожидается.

Offline повтор на текущем release C8DB86DE: offline-current/offline-easy-result.json Passed, Анкара ID323786, expected/actual20/20, AI-ответ и следующая буквая, меню/рекорды доступны. Режим release-real, физические маршруты пусты и Active default network:none (inventory/offline-current-*). Проверка выполнялась после перезапуска из сохранённой среды, а не названа новым чистым владельцем. Отключение Wi-Fi на API24 не поддержано (svc exit1), поэтому оно не засчитано; мобильные данные отключены svc data disable, eth0 down. Транзитная запись default100/DISCONNECTED ждала фактического none перед запуском игры.

Runtime загрузка Standard cold-снимка зависла; gRPC-остановка также не ответила. Проверен точный собственный PID38272/qemu/Standard/port5560, завершён только этот процесс. Исходный stage19_before_no_animation восстановлен при запуске, повторная проверка и штатная остановка выполнены; телефон/старый5554 не адресовались. Отказ snapshot/ADB не назван дефектом приложения или успешным offline-прогоном. В дальнейшем восстановление Standard выполнялось при старте, не hot-load.

Compact nativeC1/1 Passed5.44s,11 Closing C кадров; fixed offsets/scroll/origin и возврат к прежним offsets после Closed подтверждены. В JSON controlled:false означает отсутствие override, fixture/known base1000 остаются debug-controlled данными. Native release-партия ambiguity-0 на Compact: Афины GR ID264371 rank0.86345767 против US ID4505542 rank0.27272157, expected/actual20/20; повтор отклонён. Standard/Compact обязательные16 партий + отдельные ambiguity теперь полностью прослеживаются; задача3.1 закрывается. IME сводка — ime-evidence.md.

Финальное восстановление: Compact original parameters matched (720×1280/360dpi/font1.3 — именно исходный variant, не тестовый baseline360×640dp); Standard original при старте —786×1704/320dpi/font1.0, сеть eth0 UP и mobile_data1 восстановлены после offline mobile_data0. Large/Wide/Landscape-A original snapshots восстановлены ранее. Все служебные AVD штатно завершены в финальном состоянии. Один зависший Standard во время hot-load был вынужденно завершён по проверенному PID, затем original восстановлен и штатный shutdown подтверждён; это сохранённая ошибка среды, не скрытый успешный hot-load.

Телефон final: navigation0, font1.0, window/transition/animator1.0, showIMEhardware1; автоматических системных записей не было, данные не очищались. Жесты включал/возвращал пользователь. Старый emulator5554 сохранён (transport13), own5560 после завершения отсутствует; итоговый список сохраняется в inventory/devices-final.txt. Задача5.2 закрывается по offline-current и свидетельствам восстановления.

Финальная сверка: обязательные строки matrix Passed, условные отсутствие среды/несовместимая подпись не возникли (NotApplicable), ручной TalkBack исключён пользователем и +N неприменим по плану. OpenSpec strict validate Passed; canonical/mirror proposal/design/specs/tasks byte-identical; git diff --check exit0. Итог Ready для согласованной русской версии,17/17 закрывается после фиксации отчёта. Пользовательское финальное утверждение и архивирование не выполнялись.
