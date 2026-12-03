# russian-name-candidate-export Specification

## Purpose

Определяет TSV для ручной проверки крупных городов, имеющих английские, но не имеющих русских игровых названий, и предлагаемых русских вариантов без изменения каталога.

## Requirements

### Requirement: Select missing Russian cities by identity and strict population

Выгрузка MUST содержать ровно один экземпляр каждого подходящего geonameid: население строго больше 50000, есть имя EN и нет ни одного имени RU в активном каталоге. Дополнительно применяется фильтр цифр по asciiname. Совпадения текстов разных cityId MUST NOT объединяться.

#### Scenario: Population boundary and alias presence
- **WHEN** сравниваются города с населением 50000 и 50001, а RU может присутствовать как любое имя
- **THEN** первый не включается, второй включается только при EN presence, полном отсутствии RU и прохождении фильтра цифр
- **AND** несколько EN aliases не создают дополнительные строки

### Requirement: Preserve original source identities and asciiname

Колонки geonameid и asciiname MUST соответствовать cities5000.txt того же снимка, что активный каталог. Asciiname MUST NOT заменяться каноническим EN-именем или вычисляться из него. Несовпадение исходника или отсутствие уникальной связанной строки MUST останавливать публикацию результата.

#### Scenario: Canonical English display differs from asciiname
- **WHEN** каноническое EN-имя отличается от исходного asciiname того же geonameid
- **THEN** в TSV сохраняется asciiname из cities5000.txt без изменения написания

### Requirement: Exclude numeric names using the agreed lexical rule

Фильтр MUST проверять asciiname: исключать цифры, самостоятельные корректные римские числа в верхнем регистре и их порядковые формы XVe/XIIIe. Римские сочетания внутри обычных слов MUST NOT считаться числами. Точное правило и исключённые IDs MUST быть доступны в отчёте проверки.

#### Scenario: Arabic and Roman numbers versus ordinary words
- **WHEN** проверяются Sector 12, District IV, XVe, XIIIe, Liv и Liverpool
- **THEN** первые четыре имени исключаются, Liv и Liverpool проходят фильтр цифр
- **AND** английские aliases не меняют это решение по asciiname

### Requirement: Provide a nonempty Russian draft for every selected city

Каждая строка MUST содержать непустой russian_name: пригодный современный русский вариант GeoNames при наличии, иначе предложенный русский перевод/транскрипцию или транслитерацию. Источник и неопределённость MUST фиксироваться отдельно; черновые варианты MUST NOT объявляться официальными или автоматически допускаться в игру.

#### Scenario: No suitable Russian source name exists
- **WHEN** город соответствует выборке, но пригодного современного RU-имени в локальном источнике нет
- **THEN** он остаётся в TSV с заполненным черновым русским вариантом и отметкой происхождения для ручной проверки в отчёте

### Requirement: Deliver a readable and verifiable TSV

Файл MUST находиться в codex-artifacts/ru-catalog-correction-missed-populated-cities.tsv, иметь UTF-8 и заголовок geonameid, asciiname, russian_name с табуляцией. Данные MUST быть отсортированы по населению убывающе, затем geonameid по возрастанию. Встроенные табы и переносы MUST NOT разрушать три колонки.

#### Scenario: Verify the completed export
- **WHEN** TSV прочитан повторно
- **THEN** каждая строка имеет три непустые ячейки, ID уникальны, множество ID равно ожидаемой отфильтрованной выборке, исходные asciiname и сортировка совпадают

### Requirement: Preserve the installed catalog and record provenance

Выгрузка MUST оставить DB/manifest и исходники неизменными. Сопровождающий отчёт MUST содержать входные hashes/version, правила отбора, counts до/после фильтра и проверку результата. Применение русских вариантов к каталогу MUST требовать отдельного изменения.

#### Scenario: Finish candidate preparation
- **WHEN** готов TSV и отчёт проверки
- **THEN** SHA входных файлов до/после совпадают, приложение продолжает использовать прежний каталог, а результат доступен только как материал для ручного просмотра
