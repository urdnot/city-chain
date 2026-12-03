# geonames-source-download Specification

## Purpose

Позволяет вручную скачать четыре исходных набора GeoNames короткой самостоятельной командой, повторно получая текущие данные без специальной инфраструктуры тестирования.

## Requirements

### Requirement: JSON-driven download to geo-names
Скрипт SHALL читать соседний `sources.json` и сохранять файлы из `files` в родительскую для scripts папку `geo-names/`, независимо от текущей рабочей папки. Для text SHALL скачиваться TXT, для zip SHALL извлекаться только `archiveEntry`. Имена и URL четырёх штатных источников SHALL сохраняться.

#### Scenario: Run from another directory
- **WHEN** пользователь запускает скрипт из другой рабочей папки со штатным JSON
- **THEN** `alternateNamesV2.txt`, `cities5000.txt`, `countryInfo.txt`, `iso-languagecodes.txt` сохраняются в `geo-names/`, без промежуточной структуры data/raw

### Requirement: Unconditional refresh
Каждый запуск SHALL скачивать все перечисленные файлы заново и перезаписывать существующие выходы без параметра `-Force`. Атомарная публикация, резервная копия и сохранение прежнего TXT при сбое записи не входят в гарантии загрузчика.

#### Scenario: Outputs already exist
- **WHEN** TXT уже существуют и пользователь запускает скрипт без параметров
- **THEN** файлы скачиваются повторно и заменяются, а проверка существования не приводит к пропуску

### Requirement: Basic failures and archive cleanup
Скрипт SHALL прекращать обработку при ошибке скачивания, неизвестном type или отсутствии archiveEntry в ZIP. Открытый архив SHALL освобождаться, а временный ZIP SHALL удаляться в finally при штатном завершении и обрабатываемой ошибке. Успешный итог SHALL выводиться только после всего списка.

#### Scenario: Missing archive entry
- **WHEN** скачанный ZIP не содержит указанного элемента
- **THEN** скрипт сообщает об ошибке, закрывает архив, удаляет временный ZIP и не обрабатывает следующие записи

### Requirement: Simple console command
Скрипт SHALL оставаться самостоятельной командой Windows PowerShell 5.1 / PowerShell 7 без Java и сторонних модулей, выводящей Downloading, Saved и успешный итог. Специальные режимы запуска для тестов и возможность подмены загрузки SHALL отсутствовать. Скачивание SHALL не запускать импорт или замену SQLite-каталога.

#### Scenario: Successful execution
- **WHEN** все источники успешно получены
- **THEN** консоль показывает ход обработки и итоговый успех, а готовый SQLite приложения остаётся прежним
