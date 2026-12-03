# apostrophe-name-normalization Specification

## Purpose

Определяет одинаковое поведение апострофа в русском и английском вводе и поиске с сохранением исходных названий и работоспособности неизменного каталога.

## Requirements

### Requirement: Normalize supported apostrophes as distinct separators in both languages

Текущие RU и EN профили MUST принимать U+0027, U+2019, U+02BC и сохранять их в ключе как ASCII апостроф U+0027. Разделитель MUST оставаться отличным от дефиса, пробела и отсутствия разделителя. Остальные правила языка MUST сохраняться.

#### Scenario: Equivalent glyphs and distinct separators
- **WHEN** нормализуются А'Б/А’Б/АʼБ либо A'B/A’B/AʼB
- **THEN** варианты соответствующего языка дают один ключ с обычным апострофом
- **AND** ключ отличается от а-б/а б/аб либо a-b/a b/ab соответственно

### Requirement: Apostrophe follows existing hyphen spacing and repetition behavior

Пробелы вокруг апострофа MUST убираться из ключа как вокруг дефиса. Повторные и крайние апострофы MUST сохраняться при наличии допустимых букв. Строки без букв MUST давать явную ошибку соответствующего языка, не успешный пустой ключ.

#### Scenario: Spaces, repeated separators and punctuation-only input
- **WHEN** проверяются « А ’ Б », «А''Б», « ' А ' » и « ' - ’ » в RU, а также эквивалентные латинские строки EN
- **THEN** ключи первых трёх равны а'б, а''б, 'а' или их латинским аналогам
- **AND** последняя строка не принимается как имя города

### Requirement: Preserve display strings and game-letter ranges

Исходные имена MUST сохраняться без замены символов. Апостроф MUST пропускаться при выборе первой/последней игровой буквы; языковые правила пропуска букв MUST не меняться. Диапазоны MUST относиться к исходной строке, включая Unicode/NFD-последовательности.

#### Scenario: Last letters after apostrophes and ignored suffixes
- **WHEN** RU получает «Тверь’», а EN получает «Halifaxʼ»
- **THEN** игровые буквы равны р и a, а диапазоны указывают на соответствующие буквы в исходных строках
- **AND** варианты апострофа сохраняются при отображении

### Requirement: Use the new profile consistently for working search and sessions

Имя каталога и пользовательский ввод MUST нормализоваться одним текущим RU/EN профилем для exact/fuzzy поиска и хода. Варианты апострофа MUST находить одно сохранённое написание точным поиском. Система MUST NOT добавлять скрытый exact fallback с удалением апострофа.

#### Scenario: Find an existing English name with the new key
- **WHEN** каталог содержит John's, а игрок вводит John’s или Johnʼs
- **THEN** выполняется точное совпадение с ключом john's
- **AND** Johns не становится тем же exact ключом; существующий fuzzy поиск остаётся доступным по прежним правилам

### Requirement: Validate stored values under declared rules before adapting working keys

Старые сохранённые ключи, буквы и ranges MUST проверяться по объявленной версии каталога. Для рабочего поиска MUST готовиться новые ключи из displayName без изменения DB/manifest. Повреждение сохранённых значений и неизвестные версии MUST отклоняться; нельзя игнорировать несоответствия ради совместимости.

#### Scenario: Legacy English punctuation and corrupt data
- **WHEN** legacy EN хранит displayName John's с корректным ключом johns
- **THEN** запись проходит проверку прежних правил и получает рабочий ключ john's
- **AND** неверный сохранённый ключ для той же версии отклоняется до подготовки рабочего индекса

### Requirement: Distinguish current and legacy rule versions

Новые правила MUST иметь новые идентичности профилей RU/EN. Известные legacy версии MUST сохранять прежнюю семантику проверки данных. Версия рабочего профиля MUST согласовываться между поиском, engine/session и кэшем; provenance каталога MUST оставаться прежним. Список доступных языков MUST не дублироваться из-за поддержки нескольких версий.

#### Scenario: Open a legacy catalog using current rules
- **WHEN** неизменная поставка с прежними версиями открывается новым приложением
- **THEN** disk provenance остаётся прежним, сессия использует текущий рабочий профиль, обе версии различимы
- **AND** неизвестная комбинация rules/normalization versions не подменяется ближайшей известной

### Requirement: Keep catalog contents and existing gameplay data unchanged

В этом изменении SQLite, manifest, source/config snapshots и пользовательские хранилища MUST оставаться неизменными. Состав cityIds, сохранённых имён, canonical/aliases, ranks/difficulty MUST сохраняться. Новые RU имена и отброшенные при старом импорте EN aliases MUST NOT создаваться без отдельного импорта.

#### Scenario: Accept an input symbol without adding a missing city
- **WHEN** русское имя с апострофом отсутствует в текущем каталоге
- **THEN** новый ввод синтаксически допустим, но система не объявляет отсутствующее имя точным совпадением
- **AND** hashes/counts каталога до/после реализации совпадают
