# Exact and fuzzy search benchmark

Текущий каталог по умолчанию — asset `multilanguage-foundation-ru-v1` (format2; parent `pplc-bonus-v1`), схема v2 с country_names.
Загрузчик поддерживает явно v1/v2, проверяет новую таблицу и provenance в v2;
допускает только algorithm_version fr-v3 и fr-v4-pplc-bonus.
поиск использует прежние города и алгоритмы. После замены asset обновите installDist.

Отдельная JVM-программа использует неизменённые CityNameResolver и
InMemoryPlayerCitiesLookup из game-core. SQLite — источник полного ru-каталога
с canonical/алиасами и сложностями. Загрузка выполняется один раз и показывается
отдельно: dbLoadMs (открытие/чтение/преобразование/закрытие), lookupBuildMs
(подготовка существующего поиска), их сумма preparationTotalMs.

Существующие файлы/настройки проекта и база не редактируются. Здесь собственная
Gradle-сборка, подключающая `../../game-core` как исходный проект зависимости.
Android SDK не нужен; JDK 21 и корневой Gradle Wrapper обязательны. Первый
запуск может получить уже используемые проектом зависимости. Время компиляции
Gradle не входит в результаты бенчмарка.

## Запуск из корня CityGame, PowerShell

```powershell
chcp 65001 > $null
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new()
$OutputEncoding = [Console]::OutputEncoding
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search test --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search run --console=plain --args='--seed 42 --warmup 5 --iterations 20'
```

По умолчанию читается
`app/src/main/assets/catalog/cities-ru.sqlite`.
Активный выпуск — `pplc-ppla-review-v1` (33 401 город, 34 428 имён).
Исторические отчёты старого выпуска не являются измерениями этой базы.
Короткий smoke-запуск и явный путь:

```powershell
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search run --console=plain --args='--warmup 0 --iterations 1'
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search run --console=plain --args='--db "C:/path/to/cities-ru.sqlite" --seed 123 --warmup 5 --iterations 20'
```

Пути --db разрешаются от корня CityGame, абсолютные сохраняются. --help показывает
параметры. Отсутствующий файл, неподходящие данные, неверные параметры или менее
20 городов какого-либо уровня дают код 1; база не создаётся автоматически.
Произвольного --count нет: всегда 20 городов для каждой сложности 1–4.

## Как выбираются запросы

По 20 случайных canonical ru-городов каждого уровня без повторов, всего 80.
Набор упорядочивается по числовым ID до seeded shuffle: одинаковые база/seed
дают те же ID даже при другом порядке прочитанных строк. Defaults: seed=42,
5 прогревочных проходов всех 160 запросов, 20 измерительных проходов каждой фазы.
Изменение warmup/iterations не меняет выборку или искажения.

Первый этап — исходные canonical-имена. Второй — те же города с одной/двумя
фактическими правками (по 10 каждого количества на уровень). Изменяются русские
буквы/вставляются новые. Существующие нормализатор и BoundedLevenshtein проверяют
допустимость и расстояние, findExact исключает случайное точное попадание в любой
город/алиас каталога. Неудачный fuzzy не является поводом менять город/искажение.
Генерация ограничена 200 попытками, её неудача даёт явную ошибку с ID/seed.

В памяти подготовлен весь каталог, не только выборка. Порог и алгоритм core
не меняются: <=3 символов — только exact, 4–7 — одна правка, >=8 — две.
Следовательно, некоторые запросы с двумя ошибками закономерно не найдут target.

## Что означает вывод

Каждый вызов resolve измеряется отдельно System.nanoTime; выборка, генерация,
чтение SQLite, подготовка, проверка результата, checksum и вывод исключены.
Внутри таймера — обычный существующий resolve с нормализацией/exact/fuzzy и
лимитом выдачи. Никаких игровых проверок фазы/буквы/повторов здесь нет.

160 строк: 80 Exact и 80 Typo, группы по сложности. Поля:

- cityId, canonicalName, input, edits — кто и что ищется;
- median_us, p95_us, min_us/max_us, n — времена одного вызова в микросекундах;
- status — фактический Exact/Fuzzy/NoMatch/Invalid;
- fuzzyExecuted — выполнялся ли нечёткий перебор; short-key означает быстрый
  отказ без fuzzy, а не успешный быстрый fuzzy;
- targetFound/targetRank — есть ли исходный ID среди результатов и его позиция;
- candidates — возвращённые ID/имена/расстояния без дополнительного скрытия.

Медиана — средний элемент или среднее двух средних, p95 — nearest-rank.
Сводки не заменяют строки; время запросов с реальным fuzzy отделено от ранних
отказов. При iterations=1 статистика состоит из одного наблюдения. Все результаты
потребляются после таймера, checksum печатается. В точной фазе отсутствие исходного
ID — ошибка; в Typo targetFound=false — результат диагностики текущего поиска,
не ошибка запуска. Успех завершает программу кодом 0.

Это диагностическое JVM-измерение на указанной машине, не SQL lookup на каждом
запросе, не Android/Room и не обещание времени на телефоне. JIT, GC, ОС и кэш
влияют на наблюдения. Загрузка измерена один раз за запуск и не обязательно
является холодным чтением диска. Не делайте вывод о всём каталоге по p95 одного
набора из 80 запросов. Никаких автоматических изменений поиска по результатам нет.
## Выбор языка каталога — этап20

Добавлена опция `--language ru` (default ru). Standalone-сборка по-прежнему не требует Android SDK. Loader понимает legacy RU и format2, проверяет выбранный профиль и готовит только его имена/показатели, включая пакетное чтение стран. Production доступен только ru; синтетический профиль подключается исключительно тестами. Колонки результатов и отдельное измерение подготовки сохранены. Контракт: [catalog-format.md](../../codex-artifacts/stage_20/catalog-format.md).

## Apostrophe profiles

Catalog loading validates legacy persisted keys/letters/ranges before returning the current
RU/EN working profile. Queries and the prepared lookup use that same profile. The SQLite
file is read-only; keys containing apostrophes are prepared from displayName in memory.
This does not add new catalog names or rerun the import.

Текущий asset после повторного EN импорта: english-apostrophe-v2. EN хранит текущие
апострофные ключи, RU storage остаётся v1; runtime lookup обоих языков использует v2.
Бенчмарк загружает этот же согласованный DB/manifest asset; полный прогон для переимпорта не требуется.

Separator profiles v3 очищают только рабочий key, сохраняя displayName и ranges.
V1/V2 keys проверяются их storage-профилями. Loader не строит второй legacy индекс;
полный benchmark не требуется для проверки переимпорта.

Последняя подключённая поставка: english-separators-v3. RU33401/34428 сохранён,
EN31717/97734. Default asset test проверяет новую version/SHA; source/config прежние.

Последняя поставка default asset: ru-feature-manual-names-v1, RU34831/35837,
EN31717/97734. EN rows/metadata сохранены; benchmark алгоритм не менялся.
