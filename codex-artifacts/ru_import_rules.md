# Правила импорта русского каталога

## 0. Первый допуск: тип населённого пункта

До семантической обработки имён и ranking допускаются только
PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD. Другие типы исключаются вместе со всеми
RU именами; manual source, население, столица/easy не обходят этот фильтр.
Источник: локальные cities5000.txt, alternateNamesV2.txt, countryInfo.txt.

## 1. Атрибуты и имена GeoNames

ID/страна/координаты/тип должны быть пригодными. Население берётся из cities5000;
при отсутствующем/неположительном — fallback5000 с отчётом. Общего RU population cutoff нет.
Читаются только alternateNames с кодом ru. Historic исключаются всегда.
Colloquial и датированные имена допускаются только PPLC/PPLA, для которых даты
по-прежнему игнорируются. PPLA2–5/PPLCD новых льгот не получают.
Прежний файл overrides исправляет существующий alternateNameId и остаётся отдельным.

## 2. Допустимые символы и нормализация

Используется существующий russian-separators-v3: русский алфавит А–Я/а–я/Ё/ё,
принятые parser пробелы, дефисы U+002D/U+2010/U+2011 и апострофы U+0027/U+2019/U+02BC.
Прежние NFC/NFD правила сохраняются. [Подробная нормализация](apostrophe_normalization_rules.md).
Края ключа очищаются от разделителей, повторы каждого вида схлопываются отдельно.
Display и исходные UTF-16 ranges сохраняются, первая/последняя игровая буква — по готовому профилю.

Неподдерживаемый символ исключает вариант целиком: backtick, Latin, цифры, скобки
не удаляются и не заменяются. Имя без букв/игровой буквы также пропускается.
Причина/source/line/cityId/display и при наличии Unicode code point записываются в отчёт.
Импорт продолжается с другими именами; без пригодного RU имени город не включается в RU.
Другой язык того же cityId не затрагивается.

## 3. Ручное дополнение

ru.supplementalNames указывает на UTF-8 TSV (BOM разрешён перед header):
geonameid, asciiname, russian_name. Атрибуты берутся по geonameid из cities5000;
asciiname должен совпадать буквально. Структура/UTF8/повторные или неизвестные IDs,
несовпадение asciiname, запрещённый тип manual строки и ID collision — fatal errors.
Непригодное содержимое russian_name — обычный skipped, не остановка импорта.
Исходный TSV не исправляется и не отбирается заново по населению/наличию EN.

Сначала допустимые GeoNames имена: preferred DESC, short ASC, alternateNameId ASC;
затем manual candidate. Первое уникальное имя становится canonical. Одинаковые keys
внутри cityId объединяются с приоритетом GeoNames; разные cityIds не объединяются.
Manual nameId=3_000_000_000_000+geonameid, не зависит от сортировки файла.
Все source IDs проверяются на пересечения зарезервированных пространств.

## 4. Поставка и отчёты

RU import policy=ru-feature-manual-v2; RU feature policy=allowed-feature-codes-v1;
manual policy=ru-supplemental-geonameid-v1. Metadata хранит отдельный SHA supplemental TSV.
Legacy политики не получают новый filter автоматически. Repack/recalculate сохраняют policy.
ru-name-provenance.tsv содержит решения GeoNames/manual; supplemental-name-decisions.tsv
даёт ровно одно canonical/alias/merged/skipped решение для каждой строки TSV.
Есть отдельные списки excluded-ru-feature-cities.tsv и excluded-ru-no-name-cities.tsv.
Модель/центры/пороги не меняются; rank/difficulty вычисляются прежней RU-моделью.
RU-only build и replace-russian создают новый output с EN, полностью сохранённым из baseline.
Команды и rollback описаны в catalog-tool/README.md и отчёте OpenSpec change.
