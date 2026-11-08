# Android-приложение

## Каталог городов: происхождение и поставка

`src/main/assets/catalog/cities-ru.sqlite` — неизменённый выпуск
`pplc-ppla-review-v1`, проверенный после повторного импорта PPLC/PPLA. Приложение
поставляет этот файл вместе с `catalog-manifest.json`; сборка не использует
`catalog-tool/build` или исходные TSV и не запускает импорт/пересчёт.

Источники GeoNames: весь [cities5000](https://download.geonames.org/export/dump/cities5000.zip)
и русские имена из [alternateNamesV2](https://download.geonames.org/export/dump/alternateNamesV2.zip).
Атрибуция: [GeoNames](https://www.geonames.org/), лицензия
[Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/).
Обработка источников включает отбор пригодных русских имён, нормализацию,
назначение canonical/алиасов и вычисление игровых показателей средствами
catalog-tool. Дата снимка источников неизвестна (`source_snapshot_date=unknown`);
это не дата скачивания или выпуска приложения.

Выпуск содержит 33 401 город, 34 428 имён (1 027 алиасов). Число canonical-городов
по difficulty 1/2/3/4: 597/2 406/10 002/20 396. Размер базы — 7 946 240 байт;
SHA-256 — `44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
Схема — `1`, нормализация и правила букв — `russian-stage2-v1`, модель — `fr-v3`.
Манифест сохраняет metadata выпуска, включая hashes исходных TSV,
ручных исправлений, конфигурации модели и культурных центров.

### Проверка поставляемого файла

Из корня проекта в PowerShell:

```powershell
$asset = Get-Item 'app/src/main/assets/catalog/cities-ru.sqlite'
$manifest = Get-Content -Raw -Encoding UTF8 'app/src/main/assets/catalog/catalog-manifest.json' | ConvertFrom-Json
if ($asset.Length -ne $manifest.size_bytes) { throw 'Catalog size mismatch' }
if ((Get-FileHash -LiteralPath $asset.FullName -Algorithm SHA256).Hash.ToLowerInvariant() -ne $manifest.sha256) {
    throw 'Catalog SHA-256 mismatch'
}
```

Для нового, отдельно подготовленного выпуска сначала проверить его отчёт и
базу средствами catalog-tool. Затем заменить binary asset проверенными байтами
и обновить манифест из отчёта именно этого выпуска. Это отдельное действие
обновления данных; обычная Android-сборка манифест не генерирует.

Пример команды обновления из корня проекта; `$releaseDir` должен указывать
на согласованный выпуск, а не на произвольную базу:

```powershell
$releaseDir = 'catalog-tool/build/catalog/pplc-ppla-review-v1'
$report = Get-Content -Raw -Encoding UTF8 "$releaseDir/quality-report.json" | ConvertFrom-Json
$sourceDb = Get-Item "$releaseDir/cities-ru.sqlite"
$sourceHash = (Get-FileHash -LiteralPath $sourceDb.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
$recordedHash = ((Get-Content -Raw "$releaseDir/database.sha256").Trim() -split '\s+')[0].ToLowerInvariant()
if ($sourceHash -ne $recordedHash) { throw 'Release checksum mismatch' }
$manifest = [ordered]@{
    file = 'cities-ru.sqlite'
    language = 'ru'
    sha256 = $sourceHash
    size_bytes = $sourceDb.Length
    metadata = $report.metadata
    counts = $report.output
    difficulty_canonical = $report.difficulty_canonical
}
Copy-Item -LiteralPath $sourceDb.FullName -Destination 'app/src/main/assets/catalog/cities-ru.sqlite'
$manifestPath = Join-Path (Get-Location) 'app/src/main/assets/catalog/catalog-manifest.json'
[System.IO.File]::WriteAllText($manifestPath, (($manifest | ConvertTo-Json -Depth 10) + [Environment]::NewLine), [System.Text.UTF8Encoding]::new($false))
```

После обновления проверить манифест, metadata и содержимое APK, затем выполнить
Android-проверки совместимости. Не менять схему/индексы или показатели на устройстве.

## Контракт снимка

Поддерживается schema=1, algorithm=fr-v3, normalization/letter-rules=russian-stage2-v1.
Metadata должны совпадать с манифестом; проверяются SHA конфигураций,
полный DDL трёх таблиц/четырёх индексов (включая unique/partial WHERE),
integrity_check и foreign_key_check. Счётчики сверяются с текущим манифестом.
`PRAGMA user_version` не используется как версия формата каталога.

SQLite INTEGER ID преобразуется через Long в десятичную строку без потери
разрядов. City сохраняет countryCode, population и GeoPoint; region=null.
Русские canonical/алиасы входят в CityNames; одноимённые разные ID сохраняются.
CityGameplayData читает готовые difficulty/familiarityRank, одинаковые у canonical
и всех алиасов. featureCode остаётся в SQLite, поле в City не добавляется.
Нормализованные ключи, игровые буквы и UTF-16 диапазоны проверяются по
InMemoryPlayerCitiesLookup и правилам ядра; второго нормализатора нет.

CatalogSnapshotTest проверяет весь выпуск (счётчики приведены выше), а также
независимые малые примеры: ID `9000000000`, омонимы «Москва», алиас «Столица»
с другой первой буквой и диапазон последней буквы `[6,7)` относительно алиаса.
Некорректный снимок не публикуется. Ни ранги, ни difficulty не пересчитываются.

## Владение, чтение и движок

Application owner хранит один AndroidCatalogProvider, созданный с applicationContext.
Вызов getOrOpen выполняется на рабочем потоке и готовит снимок один раз.
Одновременные вызовы используют общий Ready; ошибки/отмена не кэшируются.
Подготовка копирует asset в собственный временный файл, проверяет его до rename,
затем открывает `noBackupFilesDir/catalog/cities-<sha>.sqlite` только для чтения.
Повреждённая копия восстанавливается, старые выпуски и посторонние файлы сохраняются.

Пример синхронной композиции на worker (импорты из domain.engine/model и data.catalog):

```kotlin
val provider = AndroidCatalogProvider(applicationContext) // хранить между партиями
val catalog = provider.getOrOpen(cancellationSignal)
val engine = catalog.newEngine()
val config = catalog.sessionConfig(Difficulty.Expert)
val result = catalog.execute(
    engine,
    EngineCommand.Start(CommandHeader("start-1", "session-1", 0), config),
    cancellationSignal,
)
// Повтор доставки: тот же commandId и та же команда; новую команду делать с текущей revision.
```

`playerLookup` делегирует подготовленному InMemoryPlayerCitiesLookup: exact/fuzzy
не выполняют SQL. `gameplayLookup` читает сохранённые показатели из карты.
`aiStore` открывает один Cursor на обход canonical, фильтрует язык/букву/порог,
а used IDs исключает AIMovePlanner. City берётся из того же кэша; N+1-запросов нет.
Для первого AI-хода используется отдельный SQL без firstLetter. Порядок строк
не фиксируется; равный seed с эталоном не обещает одинаковый выбранный ID.

`catalog.read(signal) { ... }` устанавливает сигнал на время синхронной области
в текущем потоке; вложенная область восстанавливает прежний сигнал в finally.
Главный поток запрещён. Native OperationCanceledException преобразуется в JVM
CancellationException до границы GameEngine. Отмена и ошибка источника не равны
пустой выдаче; внутри команды ядро сохраняет прежний snapshot. `execute` не
проверяет отмену после commit и не превращает уже полученный Applied в отмену.

`catalog.close()` вызывается владельцем на worker после завершения всех чтений,
не после каждого хода/партии. Активные чтения дают CatalogBusyException; после
закрытия порты дают CatalogClosedException. Provider затем может открыть новый
bundle. Геттеры версий — готовые значения без IO. Длительная блокировка catalog
вокруг engine.execute не удерживается; синхронная область не является будущим
асинхронным UI-координатором.

Примеры проверяются CatalogLifecycleTest/CatalogAdaptersTest: восстановление,
конкурентность, guard, отмена/освобождение Cursor, parity и партия с настоящим asset.
Игровые экраны, сохранение партий/рекордов и консольный JVM-launcher в этап 7 не входят.

Подключение выпуска, известные пропуски и откат описаны в [заметке активации](docs/catalog-activation-pplc-ppla-review-v1.md).
Измерения в docs/stage7-catalog-performance.md и stage7-measurements относятся к прежнему stage3-difficulty-v1 и не измеряют новый файл.
После обновления APK требуется новое открытие каталога/перезапуск приложения; уже открытый снимок не меняется посреди партии. Очищать данные приложения не нужно.
