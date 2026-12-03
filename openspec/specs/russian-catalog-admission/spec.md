# russian-catalog-admission Specification

## Purpose

Обеспечить воспроизводимый импорт русских игровых имён из GeoNames и ручного дополнения с первичным отбором типов населённых пунктов, согласованным поиском и сохранением английской выборки при подключении новой базы.

## Requirements

### Requirement: Filter Russian cities by feature code before admission

RU импорт MUST допускать только PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD. Фильтр MUST предшествовать семантической обработке имён и ranking и применяться к GeoNames и ручному источнику. Столица, ручное имя, население и difficulty MUST NOT обходить фильтр. Исключения MUST попадать в отчёт с featureCode и причиной.

#### Scenario: Exclude a district even if it has a Russian name
- **WHEN** исходный объект PPLX имеет пригодное русское имя
- **THEN** в новой RU-выборке отсутствуют все его имена
- **AND** объект остаётся в общей cities только если нужен другому языку

### Requirement: Import the supplemental Russian names by city identity

Импорт MUST читать geonameid,asciiname,russian_name из подтверждённого TSV и брать атрибуты города из cities5000 по geonameid. Ручной источник MUST проходить RU нормализацию и первичный фильтр типов, не требуя наличия записи ru в alternateNames. Импорт MUST сохранять russian_name как displayName и учитывать его provenance.

#### Scenario: Add a city without a usable GeoNames translation
- **WHEN** город из TSV имеет допустимый тип и пригодное russian_name, но не имеет пригодного RU имени GeoNames
- **THEN** он включается в RU с ручным именем как canonical
- **AND** его страна, население, координаты и featureCode берутся из исходной записи города

### Requirement: Prefer usable GeoNames names over supplemental names

При наличии пригодных GeoNames имён система MUST выбирать canonical по прежним preferred/short/ID правилам, добавляя ручное имя как alias. При их отсутствии ручное имя MUST стать canonical. Одинаковые normalizedKey внутри города MUST объединяться детерминированно с приоритетом GeoNames; разные города с одинаковым именем MUST сохраняться.

#### Scenario: A newer profile admits an existing GeoNames name
- **WHEN** новый RU профиль допускает GeoNames имя города из TSV
- **THEN** canonical выбирается из пригодных GeoNames имён, а russian_name становится alias при отличающемся ключе
- **AND** при одинаковом ключе остаётся одна запись с объяснением объединения в provenance

### Requirement: Skip name variants rejected by existing Russian character rules

В GeoNames и TSV вариант с символом вне допустимого набора текущего RU профиля MUST пропускаться целиком с причиной и источником в отчёте. Символы MUST NOT удаляться или заменяться для принятия варианта. Имя без допустимых букв или игровой буквы также MUST пропускаться. Город MUST включаться только при наличии хотя бы одного пригодного RU имени; пропуск варианта MUST NOT останавливать импорт.

#### Scenario: Skip a backtick variant without rewriting it
- **WHEN** russian_name для geonameid601417 равно «Олтинко`л»
- **THEN** вариант не записывается в RU city_names, TSV остаётся неизменным, отчёт содержит skipped и неподдерживаемый U+0060
- **AND** город не включается в RU, если другого пригодного RU имени нет; его EN-данные сохраняются

#### Scenario: Keep a valid alternative after rejecting another variant
- **WHEN** GeoNames или TSV содержит имя с латинской буквой, цифрой либо скобкой и другое пригодное RU имя того же cityId
- **THEN** неподходящий вариант пропускается с причиной, а пригодный участвует в выборе canonical/alias
- **AND** неподдерживаемый символ не удаляется ради получения нового ключа

### Requirement: Keep versioned compatibility and existing Russian source policies

Импорт MUST использовать реализованные russian-separators-v3 и english-separators-v3 без изменения нормализаторов. RU алфавит, принятые пробелы/дефисы/апострофы, очистка крайних/повторных разделителей и NFC/NFD MUST сохраняться; набор символов MUST NOT расширяться. V1/v2 storage semantics, GeoNames flags/date правила, модель/центры/пороги MUST сохраняться. Общий порог населения для RU MUST NOT добавляться.

#### Scenario: Read an older catalog after the profile update
- **WHEN** приложение открывает прежнюю RU v1 или v2 базу
- **THEN** persisted данные валидируются точным прежним профилем, а единственный рабочий lookup использует v3
- **AND** список языков не дублируется, EN остаётся english-separators-v3; displayName и исходные UTF-16 ranges принятых имён сохраняются

### Requirement: Make supplemental input errors explicit

Некорректный TSV, повторные/неизвестные geonameid, несовпадающий asciiname и коллизии IDs MUST вызывать ошибку с указанием строки и причины. Ручная запись запрещённого типа MUST NOT обходить whitelist. Все строки TSV MUST иметь решение canonical/alias/merged/skipped и причину пропуска; неподходящее содержимое имени MUST обрабатываться как content rejection, не как ошибка структуры. Пригодные кандидаты MUST NOT теряться без объяснения.

#### Scenario: A supplemental source no longer matches the city snapshot
- **WHEN** geonameid отсутствует в cities5000 или asciiname не совпадает с исходным
- **THEN** импорт завершается диагностической ошибкой до подключения новой базы
- **AND** исходный TSV и активная DB/manifest пара не меняются

### Requirement: Preserve the English view when replacing Russian data

При подключении новой RU-выборки система MUST сохранять все EN city_names/country_names, все атрибуты cities для EN cityIds и всю language.en metadata, включая counts/configs/versions. Общие города с несовместимыми атрибутами MUST вызывать отказ. Ненужные cities MUST удаляться только при отсутствии имён всех языков.

#### Scenario: Remove a Russian name without deleting English data
- **WHEN** RU пересобран, а общий город всё ещё присутствует в EN
- **THEN** его EN данные остаются прежними независимо от изменений RU
- **AND** EN содержит прежние31717 городов и97734 имени с неизменными ranking/difficulty

### Requirement: Publish and activate an auditable package

Система MUST выпустить новую проверенную schema2/format2 DB/manifest пару, подключить её к приложению и согласовать pins consumers. Отчёт MUST содержать hashes источников/TSV/configs, исключения типов, решения всех ручных строк, diff RU и нулевой diff EN, counts/difficulty и размеры DB/APK. Baseline MUST сохраняться для отката; настройки/TOP10 MUST не очищаться.

#### Scenario: Complete a validated Russian catalog refresh
- **WHEN** импорт, композиция и адресные проверки успешно завершены
- **THEN** приложение использует новую поставку с RU v3 и прежней EN-выборкой
- **AND** сохранён baseline, документация команд и evidence, engine Start/close работает для RU и EN
