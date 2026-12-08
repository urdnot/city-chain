# Этап 7: каталог Android и измеренная скорость

Измерено 7 ноября 2026 года. Три независимых процесса на Samsung Galaxy A25
SM-A256B, Android 16 / API 36, arm64-v8a, SQLite 3.44.5. Во всех трёх прогонах
p95 exact <=50 мс и fuzzy <=200 мс. Функциональные проверки отдельно прошли на
физическом API 36 и эмуляторе API 24. Эти результаты относятся к этому устройству
и корпусу; это не гарантия для всех моделей Android.

## Сборка и данные

- APK: `com.example.citygame.benchmark`, versionCode=1/versionName=1.0,
  debuggable=false, minify=false, debug signing. SHA-256 APK:
  `81e3e8fa426bde09900b289c2a56e5f86fc7e0daa05dae13fbbe5eefd233652e6`.
- Test APK SHA-256:
  `44d3b108e6f16dbdac5534021622ada84514553a5b15c19e04cfb52bd8f280b4`.
- AGP 9.2.1, Kotlin 2.4.21, JDK 21.0.10, Gradle 9.4.1; compileSdk 36.1,
  targetSdk 36, minSdk 24. Стек не обновлялся.
- Каталог `stage3-difficulty-v1`, schema=1, rules/normalization=russian-stage2-v1,
  algorithm=fr-v3. Asset и установленная база: по 7 823 360 байт, SHA-256
  `96ae16677e03906cb5052a2a8f0535464ec1a832624bc3c47e1c3d4a3df89211`.
- Источник, лицензия, mapping и API владельца: [app README](../README.md).
- Телефон подключён по USB и заряжался: перед измерениями 44%, температура батареи
  31,0 °C; после измерений/финальных тестов 47%, 33,5 °C, thermal status=0.
  Температура батареи не является температурой CPU. Частоты CPU, governor,
  фоновые процессы и файловый кэш ОС не фиксировались принудительно.

## Методика и сырые результаты

В [stage7-measurements](stage7-measurements/) сохранены `measured1`, `measured2`,
`measured3`: в каждом `corpus.json`, `raw.csv`, `report.json`. Рядом — вывод
AndroidJUnitRunner, итоги функциональных проверок и [verification.json](stage7-measurements/verification.json).
Сохранённый corpus одинаков побайтно во всех трёх процессах. Каждый содержит
20 canonical-городов каждого difficulty, выбранных Random(seed=7007) после
сортировки по числовому GeoNames ID. Реальные повреждённые входы также сохранены:
одна замена внутренней русской буквы с сохранением первой, с учётом существующего
ограничения поиска по длине имени. Это конкретный измерительный корпус, а не
обещание найти исходный город после любой опечатки.

Перед таймингом выдача exact/fuzzy сравнена с InMemoryPlayerCitiesLookup/
CityNameResolver того же снимка, SQL-наборы — с InMemoryAICitiesStore.
Исходный город присутствовал в 76 из 80 результатов для повреждённых имён во всех
процессах. Точные коллизии/NoMatch/fuzzy-кандидаты записаны без изменения алгоритма.

Каждая операция: 5 прогревочных и 30 измеряемых проходов. Таймер —
SystemClock.elapsedRealtimeNanos. Подготовка корпуса/used sets, проверки результата,
форматирование и запись исключены из таймера игрового вызова. Полный AI включает
Cursor, гидратацию из кэша, HashSet-фильтр и прежний взвешенный planner с Random;
изолированный HashSet contains измеряется отдельно на заранее подготовленных ID.

Четыре порога difficulty, буквы null/к/щ/ъ и used=0/50/95/100%. «ъ» — заведомо
пустой набор в этом каталоге. Null — первый ход без ограничения буквы. SQL не
сортирует кандидатов; порядок не требует одинакового выбранного ID с эталоном.
Каждый файл содержит 9 120 измерений: 2 400 exact, 2 400 fuzzy, 480 SQL,
1 920 HashSet и 1 920 полного AI. Первые пять проходов в raw не входят.

Перцентили — nearest-rank: отсортировать N значений, взять ceil(p*N), индексация
с единицы. Правило проверено golden-тестом; все общие и per-case значения отчётов
независимо пересчитаны из CSV. Ниже результаты каждого процесса, p95 не усредняется.
Агрегаты SQL/AI смешивают наборы разного размера; частные случаи находятся в JSON.

| Операция | measured1 p50 / p95, мс | measured2 p50 / p95, мс | measured3 p50 / p95, мс |
|---|---:|---:|---:|
| RAM exact resolve | 0,008692 / 0,020231 | 0,010807 / 0,087654 | 0,009192 / 0,022038 |
| RAM fuzzy resolve | 3,216231 / 6,424923 | 3,238423 / 6,059461 | 3,237846 / 6,253884 |
| SQL canonical-кандидаты | 0,293846 / 125,226769 | 0,300885 / 125,859423 | 0,299269 / 126,349769 |
| HashSet contains, полный набор ID | 0,003616 / 1,034654 | 0,004192 / 1,164654 | 0,003923 / 1,134153 |
| Полный AI-выбор | 0,257731 / 129,105462 | 0,269308 / 130,342616 | 0,267654 / 129,402884 |

Для крупнейшего набора Expert/null в measured3: SQL p50/p95=127,421/163,050 мс;
полный AI при used=0/50/95/100%: p95=155,463/147,811/174,311/158,376 мс.
При 100% used возвращается null после одного обхода. Для Expert/к полный AI p95
13,379–15,859 мс; для Expert/щ 0,158–0,200 мс; пустой Expert/ъ 0,111–0,125 мс.
Для AI новый численный бюджет не назначался, оптимизации/индексы не добавлялись.

## Подготовка и память

Каждый процесс устанавливал каталог в новый собственный путь. «Холодный» здесь
означает отсутствие RAM-снимка/локальной копии для этого пути. Файловый кэш ОС
мог быть прогрет прежними запусками. Reopen выполнен в том же процессе после close.
Повторная подготовка не входит в таймер resolve или выбора AI.

| Фаза | measured1, мс | measured2, мс | measured3, мс |
|---|---:|---:|---:|
| Полная первая установка | 2624,014 | 2801,274 | 2633,947 |
| Копирование с fsync | 80,885 | 98,035 | 92,487 |
| SHA-256 временного файла | 12,922 | 16,805 | 17,635 |
| Проверка схемы/metadata/integrity | 383,002 | 375,224 | 383,799 |
| Подготовка/проверка RAM-снимка | 2135,454 | 2301,039 | 2126,956 |
| Открытие готового файла | 0,649 | 0,822 | 0,792 |
| Полное повторное открытие без RAM-кэша | 2293,964 | 2219,767 | 2243,702 |
| Cached getOrOpen p50 / p95 | 0,000539 / 0,001461 | 0,000539 / 0,003000 | 0,000576 / 0,001538 |

Мелкие фазы manifest/installed_hash и сырые 30 cached samples находятся в JSON.
Cached таймер содержит assertSame (его значение включает небольшую стоимость
проверки тождественности). Подготовка O(N), AI имеет O(1) дополнительное состояние
выбора поверх общего RAM-снимка.

Java used heap = totalMemory-freeMemory, PSS = Debug.getPss; опрос раз в 50 мс.
Сразу после первой подготовки: heap 46,5–69,3 MB, PSS 175,1–200,0 MB (десятичные MB).
До подготовки: heap около 7,1 MB, PSS 8,7–9,8 MB. GC принудительно не запускался:
used heap включает ещё не собранный мусор и не является точным retained size.
Общий наблюдаемый пик теста: heap 127,8–148,8 MB, PSS 239,0–391,9 MB.
Это пик всего harness, включая эталонный lookup, корпус, raw/report buffers и
повторное открытие; он не приписывается одному production-снимку. В JSON есть
отдельные точки before_prepare/prepared_first_install/prepared_with_reference_and_corpus/
after_ai_with_reference_and_corpus. Между опросами пик мог быть выше; поток
измерения памяти также создаёт нагрузку. Численный бюджет памяти не задавался.

## Фактические планы SQLite

Планы и параметры всех четырёх порогов/букв сохранены в каждом report.json.
На SQLite 3.44.5:

```text
AI с буквой:
SEARCH city_names USING INDEX idx_city_names_ai (language=? AND firstLetter=? AND difficulty<?)

AI без буквы:
SEARCH city_names USING INDEX idx_city_names_ai (language=?)

Диагностический SQL exact:
SEARCH city_names USING INDEX idx_city_names_lookup (language=? AND normalizedKey=?)
```

SQLite печатает `difficulty<?` для исходного параметризованного условия `<=?`.
На старте используется только language-префикс индекса, что объясняет более
дорогой полный проход. Диагностический exact SQL не является production resolve:
человеческий поиск работает в RAM. Новый индекс или схема не создаются.

## Повтор запуска и извлечение файлов

PowerShell из корня проекта. Обычные проверки:

```powershell
chcp 65001 > $null
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
./gradlew.bat -PcoreOnly=true :game-core:test
./gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
./gradlew.bat :app:connectedDebugAndroidTest
```

Проверенный Gradle-запуск измерительного класса:

```powershell
./gradlew.bat -Pstage7Benchmark=true :app:connectedBenchmarkAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.cosmicpickle.citychain.data.catalog.CatalogPerformanceTest' '-Pandroid.testInstrumentationRunnerArguments.stage7Run=uniqueRunId'
```

Gradle/UTP в этом окружении удаляет тестовое приложение с его файлами после
прогона. Для сохранения raw использован следующий проверенный способ: собрать
APK, установить отдельно и выполнить AndroidJUnitRunner напрямую. При наличии
эмулятора обязательно выбрать serial физического телефона, а не запускать замеры
на обоих устройствах. `adb devices -l` показывает доступные serial.

```powershell
./gradlew.bat -Pstage7Benchmark=true :app:assembleBenchmark :app:assembleBenchmarkAndroidTest
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$phoneSerial = 'RZCY1034EGR' # заменить на свой физический телефон
& $adb -s $phoneSerial install -r app/build/outputs/apk/benchmark/app-benchmark.apk
& $adb -s $phoneSerial install -r -t app/build/outputs/apk/androidTest/benchmark/app-benchmark-androidTest.apk
New-Item -ItemType Directory -Path app/docs/stage7-measurements -Force | Out-Null
foreach ($run in @('measured1','measured2','measured3')) {
    & $adb -s $phoneSerial shell am force-stop com.cosmicpickle.citychain.benchmark
    & $adb -s $phoneSerial shell am instrument -w -r -e class com.cosmicpickle.citychain.data.catalog.CatalogPerformanceTest -e stage7Run $run com.cosmicpickle.citychain.benchmark.test/androidx.test.runner.AndroidJUnitRunner
    & $adb -s $phoneSerial pull "/sdcard/Android/data/com.cosmicpickle.citychain.benchmark/files/stage7-benchmarks/$run" app/docs/stage7-measurements
}
```

Использовать новые имена run, чтобы не смешивать результаты. После успешного
прогона его уникальный install-каталог удаляется; сохранённый output остаётся во
внешних файлах приложения до uninstall. В каждом сохранённом запуске — OK (2 tests).
Процентильный golden-тест не пропускается; измерительный тест в debug/эмуляторе
преднамеренно пропускается. Нельзя считать такой skip измерением скорости.

## Эмулятор и приёмка

Установлены официальные [Android Command Line Tools](https://developer.android.com/studio#command-line-tools-only)
и `system-images;android-24;google_apis;x86_64`. AVD — `CityGame_API_24`, образ Android
7.0, аппаратное ускорение AEHD 2.2. Функциональный запуск использовал 2 CPU,
2048 MB RAM и SwiftShader. Обычный запуск видимого окна из PowerShell:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd CityGame_API_24
```

Результаты проверки:

- `game-core:test`: 139 тестов, без ошибок.
- `app:testDebugUnitTest`, `assembleDebug`, `assembleBenchmark`,
  `assembleBenchmarkAndroidTest`: успешно.
- `lintDebug`: 0 ошибок, 17 предупреждений существующего стека/ресурсов;
  зависимости и SDK ради их устранения не обновлялись.
- `connectedDebugAndroidTest`: API 24 AVD и физический API 36, на каждом
  19 обнаруженных тестов, 18 успешных, 1 ожидаемый skip измерений, 0 failures/errors.
- Три приёмочных запуска на физическом телефоне: по 2 успешных теста,
  функциональное сравнение и бюджеты поиска пройдены; все 27 360 raw-измерений
  сохранены, корпус и перцентили сверены.

Проверка этапа не добавляет UI, запись рекордов/партий, консольный launcher,
новые индексы или изменения алгоритмов ядра.
