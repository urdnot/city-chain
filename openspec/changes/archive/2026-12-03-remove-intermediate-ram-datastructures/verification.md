# Проверка remove-intermediate-ram-datastructures

## Исходная точка

2026-11-22. Снята свежая before-серия на SM-A256B / API36 / RZCY1034EGR с актуальным запросом ORDER BY normalizedKey: EN два старта, затем RU и UK по одному. APK baseline `c53e2e8513b1e583411ee1a16aa68af7215f57474988d2d84b5da2fc4c62d867`; assets побайтово совпадают с исходными. Результаты и память: `build/profiling/remove-intermediate-ram-datastructures/before/`, происхождение/SHA — `baseline.json` рядом.

Свежая серия включает одинаковый для before/after sampler dumpsys meminfo с интервалами не менее 500 мс. Это выборочные максимумы PSS/Dalvik Heap Alloc, не абсолютный peak и не измерение строго живых объектов после GC. Системные настройки не менялись. Сэмплер добавляет нагрузку, поэтому свежие before сравниваются с after по тому же протоколу, не смешиваются с прошлой серией без сэмплера.

Старт до редактора: EN 6765,0 / 6514,3 мс; RU 2361,9 мс; UK 3165,9 мс. Каждый проход содержит крупные маркеры старта, raw meminfo до/после и memory-samples. Исходный установленный APK сохранён в phone-original.apk, SHA-256 `18ace914cfdece58bae1114a0dafbb4fffeb028682848d2afce9a9e5e0b5711b`. Исходный выбор меню сохранён в before/initial-menu.json и восстановлен before-сценарием.

Каталог SHA-256: `79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71`; manifest SHA-256: `f5764e613690f4b76c22b4740404f9f8837eda529ecf65fdb5e6fc01a5e463a1`.

## Статус

Реализация, адресные проверки, профилирование и восстановление телефона завершены. В Android production нет массовой подготовки каталога; точный/нечёткий поиск и получение моделей выполняются по запросу. Каталог и manifest не изменены.

## Контракты ядра

AICandidate теперь содержит ID, canonicalName и показатели, без City. Конструктор из City извлекает скаляры; тестовые источники имён отделены от AI-кандидатов. Добавлена фабрика CatalogName.fromStored с базовыми проверками для квалифицированных полей. Алгоритмы resolver, Levenshtein, AI и scoring не менялись.

Адресный JVM-прогон: 79 тестов, 0 ошибок/пропусков; включены StoredCatalogNameTest, CityGameplayDataTest, InMemoryAICitiesStoreTest, AIMovePlannerTest, CityNameResolverTest, PlayerMoveValidatorTest и Engine*Test. App benchmark production, console main и весь data/androidTest source set с новым контрактом скомпилированы. Nested search benchmark не потребляет AICandidate и сохраняет собственную независимую модель.

Первый Android-прогон (32 теста) выявил 6 связанных fuzzy-отказов из-за строковых bind-параметров границ length(); исправлено явным CAST в INTEGER. Остальные 26 сценариев прошли. Первоначальный log сохранён и не считается успешным итоговым прогоном; все шесть отказов успешно перепроверены ниже.

## SQL backend

Исправленный прогон CatalogRepositoryTest (9), CatalogAdaptersTest (3) и MultilanguageCatalogTest (2): все 14 прошли, 5,061 с. Успешные прежние 18 сценариев остальных классов не повторялись без необходимости: после них менялся только фильтр fuzzy. Итого покрыты 32 различных backend-сценария, включая первоначальные 6 отказов, которые прошли после исправления.

Две дополнительные адресные проверки прошли за 0,366 с: фактический SQL fuzzy→pending choice→повторное чтение модели→confirm и повтор того же command без двойного начисления; реальный EN Expert-старт с перебором всех 31 717 canonical-кандидатов и созданием ровно одной полной City. Данные не гидратируются для каждого AI-кандидата.

Финальная проверка API сохранила неизменяемость списков, возвращаемых SQLite lookup, как у прежнего backend. Добавлена явная защита и негативное ожидание мутации; адресный повтор parity по RU/EN/UK прошёл (1 тест, 0,155 с). Промежуточные замеры до этой обёртки сохранены отдельно в interim-after/interim-summary.json; итоговая серия снята на окончательном APK.

GameCoordinatorTest: 21 JVM-тест без ошибок/пропусков. Компиляция полного debug androidTest выявила ещё один тестовый доступ bundle.snapshot в GameRealCatalogTest; выбор канонических названий переведён на лёгкий поток aiStore. После адаптации полная debug androidTest Kotlin-компиляция, console main/test и обычный release прошли. Саму UI/IME-матрицу не запускали. Всего 100 различных JVM-тестов (79 core + 21 coordinator) и 35 различных Android-тестов (34 backend + 1 bounded performance), плюс адресные повторы после исправлений.

Проверены пакетная загрузка RU/EN/UK (два запроса на пачку до 400 ID), полнота моделей, стабильность алиасов/переводов/координат, отсутствие материализации на open и при переборе AI, создание одной модели для начального выбранного хода Expert, SQL exact/fuzzy parity, отсутствие SQL LIMIT, отказ в гидратации отброшенным Levenshtein именам, Unicode/апострофы/диапазоны, предпосылки prefix/length на asset, отмена/close/IO/восстановление и освобождение payload. NameRowsProfiling/PROFILE_NAME_ROWS и production CatalogSnapshot удалены. Эталон CatalogReference расположен только в androidTest и не вызывается Android runtime.

## Скорость поиска

Отдельный финальный OnDemandCatalogPerformanceTest: OK, 8,839 с. На язык 12 exact и 12 fuzzy-кейсов, один прогрев и пять измеряемых повторов (60 значений на режим), затем независимый RAM-эталон вне замеров. Включены alias/homonym/апострофы/плотная буква/границы длины и NoMatch. Корпус, каждый результат/время, первый запрос и null-letter сохранены в on-demand-ru/en/uk.json. Отдельные структуры эталона не участвовали в измерениях старта/памяти. Ранний успешный прогон 8,873 с сохранён отдельно в interim-latency; итоговые числа ниже относятся к окончательному коду с защитой списков.

| Язык | Exact p50 / p95 / max, мс | Fuzzy p50 / p95 / max, мс | Первый resolver, мс | Без буквы, мс |
|---|---:|---:|---:|---:|
| RU | 0,59 / 0,84 / 0,92 | 2,73 / 6,33 / 6,39 | 3,83 | 47,44 |
| EN | 0,67 / 1,01 / 1,11 | 6,62 / 24,81 / 24,86 | 5,43 | 170,54 |
| UK | 0,51 / 0,81 / 0,87 | 3,84 / 8,09 / 8,13 | 1,69 | 50,74 |

Действующие бюджеты exact p95 <=50 мс и fuzzy p95 <=200 мс соблюдены для всех трёх языков; null-letter показан отдельно. Это ограниченный воспроизводимый корпус на данном устройстве, не утверждение обо всех возможных именах и телефонах. Полная Stage7 AI/search-матрица не запускалась.

## Старт и память окончательной сборки

Тот же SM-A256B/API36, Easy, два EN-старта и по одному RU/UK. Полный интервал `start_requested` → `game_editor_frame_ready`; before/after используют одинаковый memory sampler, перезапуск процесса перед серией и новые партии в одном процессе. Кэш диска не очищался. Полная UI/IME/ориентационная приёмка не повторялась.

| Язык | Старт до, мс | Старт после, мс | Среднее до → после, мс |
|---|---:|---:|---:|
| EN | 6765,0 / 6514,3 | 156,2 / 119,3 | 6639,7 → 137,8 |
| RU | 2361,9 | 123,6 | 2361,9 → 123,6 |
| UK | 3165,9 | 119,2 | 3165,9 → 119,2 |

EN ускорился примерно на 6,50 с / 97,9%. С прежним опубликованным 5,84 с без memory sampler эти числа напрямую не смешиваются: свежая before-серия 6,64 с снята по тому же протоколу, что финальная after. Малое число запусков не является p95 старта и не вводит новый SLA.

После изменения лёгкое открытие каталога занимает 66–74 мс, первый ход движка 11–15 мс; остаётся время перехода и первых кадров UI. Старые snapshot.names_read_validate/city_models/search_index отсутствуют, а не скрыты под новой массовой подготовкой:

| Проход | Полные City | Прочитанные строки имён | Перебранные AI-кандидаты |
|---|---:|---:|---:|
| EN 1 | 1 | 18 | 315 |
| EN 2 | 1 | 18 | 315 |
| RU | 1 | 2 | 375 |
| UK | 1 | 2 | 318 |

Строки имён — выбранное canonical + полный набор его алиасов при гидратации; это не каталог целиком. Два EN-прохода случайно выбрали города с одинаковым числом имён. Для Expert отдельно проверены 31 717 лёгких кандидатов и одна полная модель, без гидратации каждого кандидата.

Память после готовности, средние EN двух проходов / единичные RU и UK:

| Язык | Dalvik Heap Alloc до → после, MiB | PSS до → после, MiB | Выборочный max Heap Alloc до → после, MiB | Выборочный max PSS до → после, MiB |
|---|---:|---:|---:|---:|
| EN | 53,32 → 3,48 | 156,37 → 75,58 | 77,60 → 3,53 | 219,67 → 75,58 |
| RU | 36,93 → 3,51 | 145,47 → 76,26 | 52,56 → 3,55 | 252,27 → 76,26 |
| UK | 36,70 → 3,51 | 154,99 → 76,56 | 56,92 → 3,58 | 216,04 → 76,56 |

Heap Alloc включает ещё не собранные объекты; это не точный retained size после GC. PSS включает native/код/графику/SQLite. Пиковые значения — максимум доступных dumpsys samples и точки после готовности, короткий пик между замерами мог быть пропущен (особенно при старте менее 500 мс). Строгое отсутствие удерживаемых полных карт подтверждено структурой owner/repository и счётчиками моделей; замеры показывают практическое снижение памяти процесса. RAM-эталон в этом процессе не создавался.

## Сборка, совместимость и восстановление

- Обычный release и verifyCatalogAsset завершились успешно, финальная сборка — 19 с. PROFILE_SESSION_START=false; PROFILE_NAME_ROWS удалён. Удалённые CatalogSnapshot и NameRowsProfiling отсутствуют и в dex окончательного APK. SQLite и manifest сохранили исходные SHA-256.
- Полная debug androidTest Kotlin-компиляция и console main/test прошли после адаптации оставшегося UI-тестового потребителя. Основной экран/диалоги/IME не изменялись. Матрица UI не запускалась.
- Signed диагностический APK: SHA-256 `68fc11375e8cb22ee228fca55b4df79096dfaf51435bb36d8e5983a730fead9c`, `after/app-release-profile.apk`.
- Обычный unsigned release: SHA-256 `4465b25e9443a85ef104b341fbbd2cef2e6f1e0ceea6f7babf281ed3b1c48339`, `app/build/outputs/apk/release/app-release-unsigned.apk`.
- Локально подписанный обычный release для установки: `build/profiling/remove-intermediate-ram-datastructures/app-release.apk`, SHA-256 `869751172932fd60cb7b6d971627527986192a6581a95c678174d877a3c63e09` (существующий локальный ключ, как у диагностических установок).
- Исходный основной APK телефона восстановлен через install -r без удаления данных. Повторная выгрузка phone-restored.apk совпала с phone-original.apk: `18ace914cfdece58bae1114a0dafbb4fffeb028682848d2afce9a9e5e0b5711b`.
- Восстановлен исходный выбор **Українська / Легка**, подтверждён UI-иерархией и снимком restored-ui/001-restored-menu.*. Диагностический APK в основном пакете не оставлен. Системные настройки, рекорды и данные пользователя не изменялись; выходы сценария выполнялись с пустым именем. Git-команды не выполнялись.

## Воспроизводимость

Все артефакты — `build/profiling/remove-intermediate-ram-datastructures/`: baseline.json, before/after results.json и phases.log, исходные скрипты run.py, UI-снимки, raw meminfo/memory samples, on-demand-*.json (каждый запрос/результат), android-*.txt, build-*.log, summary.json и summarize.py. XML 79 core и 21 coordinator-теста скопированы в jvm-results. Промежуточные результаты и первоначальные ошибки сохранены, не выдаются за финальные.

Использованы Gradle 9.4.1 и JAVA_HOME `C:/Program Files/Android/Android Studio/jbr`. Основные команды/аргументы (подробный вывод в логах):

```text
:game-core:test --tests '*StoredCatalogNameTest' --tests '*CityGameplayDataTest' --tests '*InMemoryAICitiesStoreTest' --tests '*AIMovePlannerTest' --tests '*CityNameResolverTest' --tests '*PlayerMoveValidatorTest' --tests '*Engine*Test'
:console-game:compileKotlin :app:compileBenchmarkKotlin -Pstage7Benchmark=true
:app:assembleBenchmark :app:assembleBenchmarkAndroidTest -Pstage7Benchmark=true
:app:testDebugUnitTest --tests com.example.citygame.session.GameCoordinatorTest
:app:compileDebugAndroidTestKotlin :console-game:compileTestKotlin
:app:assembleRelease -PprofileSessionStart=true
:app:assembleRelease :app:verifyCatalogAsset -PprofileSessionStart=false
adb -s RZCY1034EGR shell am instrument -w -r -e class <адресный список из android-*.txt> com.example.citygame.benchmark.test/androidx.test.runner.AndroidJUnitRunner
python -X utf8 build/profiling/remove-intermediate-ram-datastructures/before/run.py
python -X utf8 build/profiling/remove-intermediate-ram-datastructures/after/run.py
python -X utf8 build/profiling/remove-intermediate-ram-datastructures/summarize.py
```

Итог: 100 различных JVM-тестов и 35 различных Android-тестов прошли. Дополнительные запуски были адресными повторами после конкретных исправлений, а не расширением полной матрицы приёмки.
