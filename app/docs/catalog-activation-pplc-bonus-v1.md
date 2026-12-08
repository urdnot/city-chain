# Подключение pplc-bonus-v1

Дата: 17 ноября 2026. Пересчёт и активация выполнены по change familiarity-rank-recalculation и `codex-artifacts/familiarity_rank.md`.

## Выпуск

| Показатель | Значение |
| --- | --- |
| catalog_version | pplc-bonus-v1 |
| algorithm_version | fr-v4-pplc-bonus |
| generator_version | catalog-tool-4 |
| schema_version | 2, DDL/индексы прежние |
| SHA-256 | 80f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9 |
| Размер SQLite | 7 614 464 байта |
| Города / канонические имена | 33 401 / 33 401 |
| Все имена / алиасы | 34 428 / 1027 |
| Названия стран | 244, без изменения значений |
| Difficulty 1 / 2 / 3 / 4 | 375 / 2674 / 9956 / 20396 |
| PPLC на лёгком уровне | 238 из 238 имеющихся |
| Нестоличных на лёгком уровне | 137: 134 PPLA и 3 PPLA2 |

Подключены согласованные `app/src/main/assets/catalog/cities-ru.sqlite` и `catalog-manifest.json`. Android, консоль и поисковый бенчмарк используют этот общий asset по прежним default paths. Перед Android-сборкой `verifyCatalogAsset` проверяет фактические SHA/размер SQLite по manifest.

## Формула и происхождение

База `B=clamp(0.35S+0.20D+0.45P,0,1)` не менялась. Только PPLC получает `F=B+0.5*(1-B)`; `bonus.pplc=0.5` обязателен в конфигурации v4. Для прочих кодов F=B. Пороги итогового F без округления: 0.675 / 0.4585 / 0.288127. Минимальный PPLC-rank у Порт-Стэнли — 0.675038206648119, что выше выбранного порога.

Источник: country-names-v1, SHA `c1b2d2747f23084fb98874b75b9910a4e0aa66f4b415d81a45a5f139f9363efc`. Он записан как source_catalog_sha256, а версия — как parent_catalog_version. Исходные GeoNames hashes, политики импорта, дата выбора названий стран и правила букв/нормализации сохранены. Хэш нового model_config — `620aa5a447d96c151039d0c88ebe25fdb4916d828b8335ec2acec272639e3b6e`. Центры прежние: Москва, Краснодар, Владивосток.

Пересчитана копия существующей БД без переимпорта TSV. SQL EXCEPT в обе стороны подтвердил точное совпадение cities, country_names, всех колонок city_names кроме rank/difficulty и DDL/индексов. Rank нестоличных городов сравнивался в SQLite точно; расхождений нет. Все 34 428 имён совпали с независимой исследовательской выгрузкой: максимальная разница rank=0.0, difficulty совпал у всех. Алиасы одного города имеют одинаковые F/difficulty.

Названия «Халеб» и «Заир» и отсутствующие исходные PPLC не исправлялись. 238/238 относится к существующим записям PPLC, включая центры территорий; это не заявление о полном покрытии исходного GeoNames.

## Проверка

- RankingTest: 8 тестов, включая бонус/отсутствие бонуса, b=0/1, границы, неверные конфиги и версии.
- CatalogTest + CountriesTest: 24 теста, включая legacy v3→v4, неизменность данных, ошибку после частичного обновления, rollback и WAL snapshot.
- ConsoleCatalogTest: 7 тестов, включая обе версии, отклонение неизвестной, реальный asset и первый ход.
- BenchmarkTest отдельной сборки: 13 тестов, включая явные версии и загрузку нового default asset.
- Android API24, собственный emulator-5564: 27 адресных тестов CatalogCompatibilityTest, CatalogSnapshotTest, CatalogLifecycleTest, CatalogAdaptersTest, AndroidGameRuntimeTest. Проверены новый asset, старый v3 fixture/cache с живым snapshot, отдельный новый SHA-файл, повторное открытие/восстановление повреждения и первый ход. Файлы-сентинелы настроек/рекордов сохранены.
- assembleDebug и assembleDebugAndroidTest успешны. Общий `verifyCatalogAsset` выполнен в графе preBuild.
- Консольный default smoke с `--difficulty easy` загрузил каталог, первым ходом выбрал «Грютвикен» и штатно завершился по `/exit`.
- Benchmark smoke: seed=42, warmup=0, iterations=1, по 20 городов каждого difficulty; Exact 80/80, Typo 65/80, все 80 Typo вызвали fuzzy. Это проверка работоспособности, не полноценное измерение Android или требование 100% совпадений после опечаток.

Логи, исходная пара для отката, независимый SQL-проверяющий скрипт и результаты находятся в `build/catalog-checks/pplc-bonus-v1/`. Каталог выпуска со снимками модели и quality-report — `catalog-tool/build/catalog/pplc-bonus-v1/`.

Технические ошибки ранних команд исправлены: Gradle catalog-tool:run использует рабочую папку модуля, поэтому для root-relative путей используется установленный launcher; фильтр benchmark тестов запускается как `:test`, чтобы не применить его к game-core:test. Итоговые журналы относятся к успешным адресным запускам. Системные настройки не менялись. Телефон и чужой emulator-5554 не использовались; собственный API24-эмулятор выключается после работы. Весь проект и полная UI/устройственная матрица не прогонялись.

## Команды

Из корня CityGame в PowerShell:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :catalog-tool:installDist
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat validate --input app/src/main/assets/catalog/cities-ru.sqlite
```

Для воспроизведения пересчёта использовать сохранённый источник, новую пустую выходную папку и новую версию:

```powershell
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat recalculate --input build/catalog-checks/pplc-bonus-v1/parent-cities-ru.sqlite --centers catalog-tool/cultural-centers.tsv --model catalog-tool/model.properties --catalog-version pplc-bonus-repeat --output-dir build/catalog-checks/pplc-bonus-repeat
```

Адресные проверки:

```powershell
.\gradlew.bat :catalog-tool:test --tests 'com.cosmicpickle.citychain.catalog.RankingTest' --tests 'com.cosmicpickle.citychain.catalog.CatalogTest' --tests 'com.cosmicpickle.citychain.catalog.CountriesTest'
.\gradlew.bat :console-game:test --tests 'com.cosmicpickle.citychain.console.ConsoleCatalogTest' :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :run --args='--seed 42 --warmup 0 --iterations 1'
$adb="$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5564 shell am instrument -w -r -e class 'com.cosmicpickle.citychain.data.catalog.CatalogCompatibilityTest,com.cosmicpickle.citychain.data.catalog.CatalogSnapshotTest,com.cosmicpickle.citychain.data.catalog.CatalogLifecycleTest,com.cosmicpickle.citychain.data.catalog.CatalogAdaptersTest,com.cosmicpickle.citychain.session.AndroidGameRuntimeTest' com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```

## Совместимость и откат

Генератор проверяет v3/v4 по соответствующей формуле и конфигурации; простая подмена algorithm_version не принимается. Runtime-загрузчики допускают обе известные версии и используют подготовленные значения, сохраняя проверки схемы/происхождения. Они не вычисляют familiarityRank во время партии.

Android продолжает устанавливать файл как `cities-<SHA>.sqlite`; предыдущий файл/живой snapshot не перезаписывается. Новая партия получает новый catalogVersion. Пользовательские рекорды не пересчитываются, настройки и IME-кэш не мигрируют. Для отката восстановить **обе** прежние app assets (SQLite/manifest) из предыдущей ревизии или сохранённой пары `parent-*` и пересобрать приложение. Код сохраняет поддержку fr-v3. Откат не требует очистки пользовательских хранилищ.
