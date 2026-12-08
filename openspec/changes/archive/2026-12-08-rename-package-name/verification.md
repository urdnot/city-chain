# Проверка переноса пакетов, 8 декабря 2026

## Границы изменения

Перенесены 365 файлов исходников и тестовых данных Kotlin/Java, включая общие test-fixtures. Для каждого файла сверены пакет, каталог и содержимое с исходным Git после подстановки нового корня и нормализации окончаний строк. Обе версии JSON схемы Room совпали с исходными. Изменены namespace, выборка stage7Benchmark, точки входа JVM, команды и ссылки в действующих инструкциях. Независимая проверка useAppContext ожидает фактический ID установки.

Старое имя сохранено в архиве OpenSpec, документах о прежнем ID, материалах прежних проверок и проектирования (включая stage7-measurements, старые снимки, патчи и разовые программы проверки в codex-artifacts, ui-design/approved). В предрелизном отчёте добавлена команда для повторного запуска. Деревья архива, app/src/main/assets и app/src/main/res не изменились. Старое имя в описании самого переноса обозначает исходное состояние.

## Сборка и тесты JVM

Использованы JBR Android Studio и Gradle Wrapper в режиме offline. После clean собраны assembleDebug, assembleDebugAndroidTest, assembleRelease, bundleRelease и отдельно assembleBenchmark с assembleBenchmarkAndroidTest при -Pstage7Benchmark=true. Самостоятельный проект поиска собирался через -p benchmarks/exact-and-fuzzy-search. Запущены все три installDist, проверены справка консоли, validate каталога и короткий запуск поиска из корня с --seed 42 --warmup 0 --iterations 1.

| Набор | Прошло | Всего |
| --- | ---: | ---: |
| game-core | 183 | 183 |
| catalog-tool | 63 | 63 |
| console-game | 23 | 24 |
| app testDebugUnitTest | 196 | 196 |
| exact-and-fuzzy-search | 15 | 16 |
| Отдельная задача catalogSanityTest | 3 | 3 |

Основные наборы дали прежние 480 из 482 без пропусков. ConsoleCatalogTest.realAssetComposition и BenchmarkTest.defaultAssetRelease ожидают ru-en-uk-three-levels-v1. В приложении используется ru-en-uk-no-districts-v1, который прошёл validate. Эти два отказа сохраняют ненулевой код Gradle. Ожидания версии каталога не менялись.

## Подписанные сборки

Проверочные файлы находятся в локальном build/package-check. Публикация не выполнялась. apksigner, jarsigner -verify -strict с хранилищем проекта и bundletool validate прошли. В APK и базовом манифесте AAB сохранён com.cosmicpickle.citychain, версия 1.0 (1). Точка запуска com.cosmicpickle.citychain.MainActivity. Отладочные Activity есть только в debug. Для внешних явных Intent нужно обновить имя класса. Старый закреплённый ярлык может потребоваться создать заново, псевдоним Activity не добавлен.

Контрольные суммы SHA-256

| Объект | Значение |
| --- | --- |
| Исходный APK | baaf5634c6eb2bf42e6b8abee5144956e04135ac81367233f068c586740cc09d |
| release.apk | 4ba77e2a0245b0ef1892f64a093b00bcc01eafe42b1c7dacf7e03274f05de205 |
| release.aab | abb33669f34594cf288a26989fd1fd2c12769716d15d10261099e05a12ebc5d4 |
| Сертификат обоих APK | 37d545ea35dbb19ae6ff2ca47e9a6eb6213d08419c0cc4da1197fef50c5ce9eb |
| Каталог в трёх сборках | 49284c020a92a4856b98e2b53149db7469f885e468f64891cfdd844490e5310a |

## Проверка на Android

Использованы изолированные экземпляры Standard API 24. Физические устройства и пользовательские данные не затронуты.

- В debug AndroidJUnitRunner нацелен на com.cosmicpickle.citychain. При перечислении через am instrument -e log true набор из 307 методов точно совпал с прежним после замены префикса. Выполнены два целевых теста. Ранее падавший ExampleInstrumentedTest#useAppContext и GameInputActivityTest#submitFillTracksTurnAndTheme с отладочным хостом прошли. Главная Activity запущена через CATEGORY_LAUNCHER.
- При stage7Benchmark=true runner нацелен на com.cosmicpickle.citychain.benchmark. Обнаружено 64 метода из основного набора, включая CatalogPerformanceTest#measurePreparedCatalog. Производительность не измерялась. Полная матрица Android-тестов не повторялась.
- На исходном APK сыграна партия и сохранён результат QARelease. Выбраны украинский язык, тема тетради и сложный уровень. После adb install -r новый launcher открыл игру. Для настроек, общих и личных рекордов и статистики попарно совпали дерево отображаемых элементов и снимки экрана. В новой партии принят ход, длина цепочки достигла трёх.
- Lint завершился без ошибок. В debug осталось 22 предупреждения, в release 24. При одновременной очистке game-core из отдельного проекта и анализе release возник конфликт доступа к JAR. Повторные последовательные сборки с очисткой только проекта поиска и отдельным lintRelease устранили конфликт. При подготовке старой установки UI Automator один раз не получил актуальное дерево. После повторной проверки с ожиданием экрана весь сценарий обновления прошёл.
- На отдельном чистом эмуляторе подписанный APK установлен и запущен через launcher. Проверено главное меню с английским языком по умолчанию.

git diff --check, проверка перемещений во временном индексе и openspec validate rename-package-name --strict прошли. Новых отказов в выполненных проверках нет.
