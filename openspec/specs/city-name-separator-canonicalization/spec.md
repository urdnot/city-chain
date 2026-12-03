# city-name-separator-canonicalization Specification

## Purpose

Согласовать поиск RU/EN при лишних дефисах и апострофах, сохранив исходные названия, совместимость старых баз и воспроизводимый импорт новой английской выборки.

## Requirements

### Requirement: Remove terminal separator sequences

Текущая нормализация RU/EN MUST удалять все крайние дефисы и апострофы из ключа после прежнего преобразования glyphs и пробелов. Последовательности могут быть смешанными. Проверка допустимости символов MUST выполняться до очистки; строка без допустимых букв MUST оставаться ошибкой.

#### Scenario: Clean both ends of a name
- **WHEN** RU получает « --’’Москва’-- », а EN получает « --’’London’-- »
- **THEN** ключи равны москва и london
- **AND** строка « --’’ » отвергается, а неподдерживаемые символы не удаляются ради принятия RU имени

### Requirement: Collapse repeated separators independently

Внутри RU/EN ключа каждая серия одинаковых дефисов или апострофов MUST схлопываться до одного символа. Разные виды MUST сохранять порядок и различаться с пробелом/отсутствием разделителя. Повторы MUST определяться после прежней унификации glyphs и обработки пробелов. Нормализация MUST быть идемпотентной.

#### Scenario: Retain mixed separator order
- **WHEN** нормализуются А--’’Б, А-'-Б и A - - ’ ʼ B
- **THEN** ключи равны а-'б, а-'-б и a-'b соответственно
- **AND** А-Б и А'Б сохраняют разные ключи

### Requirement: Preserve display names and original letter ranges

Очистка MUST изменять только normalizedKey. displayName и playedName MUST оставаться исходными, ranges MUST указывать на исходные UTF-16 позиции. Прежние правила игровых букв, допустимых glyphs, диакритики и остальной пунктуации MUST не изменяться.

#### Scenario: Accept a cleaned key while retaining the source spelling
- **WHEN** каталог содержит displayName «--Москва''», а ввод «Москва» находит его точно
- **THEN** сыгранное имя остаётся «--Москва''», последняя игровая буква равна а и её диапазон относится к исходной строке
- **AND** RU backtick по-прежнему отвергается; EN backtick сохраняет прежнюю семантику удаления

### Requirement: Keep exact versioned storage validation

Current RU/EN profiles MUST иметь новые версии russian-separators-v3/english-separators-v3. Известные v1/v2 MUST сохранять прежнюю семантику storage validation; неизвестные пары MUST отвергаться. Runtime lookup, ввод, engine/session и cache MUST использовать current профиль без построения второго полного индекса.

#### Scenario: Open an old catalog with a repeated separator
- **WHEN** legacy storage содержит корректный ключ с крайними или повторными разделителями
- **THEN** он валидируется прежним профилем, а рабочий ключ очищается по v3 из displayName
- **AND** исходная SQLite не переписывается при чтении и повреждённый stored key отвергается

### Requirement: Reimport English names using the new current profile

EN MUST быть повторно импортирован из прежних локальных GeoNames по новым separator rules. Feature/population/date/name-source policies, IDs algorithm, модель/центры/пороги MUST сохраняться. EN cityIds, их атрибуты, familiarityRank/difficulty и названия стран MUST совпадать с baseline; изменения имён MUST объясняться новыми ключами и дедупликацией.

#### Scenario: Merge names that now share a key
- **WHEN** два исходных EN имени одного города различаются только крайними или повторными разделителями
- **THEN** импорт объединяет их по новому ключу с прежним детерминированным выбором representative/canonical
- **AND** отчёт связывает оба исходных имени с сохранённой записью, не объединяя разные cityIds

### Requirement: Preserve the stored Russian view during English activation

Новая совместная поставка MUST сохранять все RU city_names/country_names, атрибуты cities для RU cityIds и всю language.ru metadata/counts. RU source reimport MUST NOT выполняться этим изменением. Русский runtime MUST применять новые separator rules поверх прежнего storage-профиля без потери исходных имён.

#### Scenario: Activate English without changing Russian storage
- **WHEN** новая EN-выборка заменяет прежнюю в копии baseline
- **THEN** двустороннее сравнение RU даёт ноль отличий и RU storage остаётся russian-stage2-v1
- **AND** RU runtime использует russian-separators-v3, сохраняя идентичности canonical/aliases при совпадении рабочих ключей

### Requirement: Publish and connect a verified catalog package

Система MUST выпустить и подключить новую согласованную DB/manifest пару с актуальными pins, сохранив baseline для отката. Отчёт MUST содержать source/config hashes, diff имён и причины объединений, counts/difficulty, нулевой diff RU и размеры DB/APK. Необъяснённые изменения данных MUST блокировать активацию; settings/TOP10 MUST не очищаться.

#### Scenario: Verify the activated catalog
- **WHEN** проверки нового EN source build и композиции успешно завершены
- **THEN** Android/console/benchmark читают новую поставку, RU/EN exact работают по v3, engine Start/close освобождает payload/cache
- **AND** установка поверх существующего приложения сохраняет пользовательские хранилища
