# english-catalog-population-eligibility Specification

## Purpose

Определяет уменьшение английской игровой выборки по населению, воспроизводимость этого ограничения и безопасную поставку общего каталога с полностью сохранёнными русскими данными.

## Requirements

### Requirement: English admission includes the population boundary

Английская поставка MUST допускать пригодный город, если population>=15000 OR featureCode=PPLC OR английская difficulty=1. Решение MUST относиться к canonical и всем aliases cityId. Ровно15000 MUST проходить фильтр; прежний population fallback сохраняется. Статус PPLA сам по себе MUST NOT обходить порог.

#### Scenario: Boundary and administrative status
- **WHEN** пригодные не-PPLC города со сложностью2–3 имеют population14999,15000,15001
- **THEN** первый полностью отсутствует в EN, два остальных допущены
- **AND** это правило действует и для PPLA сложности2–3

#### Scenario: Capitals and easy cities are independent exceptions
- **WHEN** ниже порога есть столица PPLC со сложностью2, не-столица со сложностью1 и столица со сложностью1
- **THEN** все три города допущены вместе со всеми пригодными aliases
- **AND** пересечение исключений не дублирует город, а сложность берётся из EN-модели, не из RU

#### Scenario: Exceptions do not bypass valid names
- **WHEN** столица либо лёгкий город не имеет ни одного пригодного EN-имени
- **THEN** прежние проверки имён исключают его с причиной; новые имена ради исключения не создаются

#### Scenario: Missing source population
- **WHEN** существующее правило импорта заменяет отсутствующее или недопустимое население значением 5000
- **THEN** допуск EN определяется тем же правилом: PPLC или difficulty1 сохраняется при пригодном имени, иначе город исключён
- **AND** RU обрабатывает его по прежним правилам

### Requirement: Population policy is reproducible and auditable

Production-порог и версия политики EN с исключениями PPLC/easy MUST записываться в metadata/отчёт. Допуск MUST использовать difficulty по закреплённой EN-модели, вычисленную до фильтрации. Повторная сборка MUST воспроизводить правило. Неправильная политика MUST отклоняться до публикации; legacy-поставки MUST оставаться читаемыми.

#### Scenario: Future rebuild and legacy read
- **WHEN** production-каталог пересобирается из тех же исходников либо открывается старая совместимая поставка
- **THEN** новая сборка применяет EN15000 с исключениями PPLC/difficulty1, старый каталог валидируется по своей сохранённой либо legacy-политике
- **AND** конфиг не вводит фильтр населения для русского языка

### Requirement: Ranking changes do not silently lose new easy cities

Смена модели/центров EN для урезанного каталога MUST требовать полного rebuild из исходников. Адресный пересчёт без исходных исключённых городов MUST NOT выдавать результат как полную новую выборку с сохранением всех easy. Repack и пересчёт с неизменной EN-моделью MUST сохранять eligibility metadata.

#### Scenario: English model changes after reduction
- **WHEN** запрошен адресный пересчёт EN с другой моделью либо центрами на поставке с cutoff и исключением easy
- **THEN** публикация без полного rebuild отклонена с понятным требованием исходных данных
- **AND** исходный каталог не изменён, а пересчёт только RU не переопределяет EN-допуск

### Requirement: Removed cities cannot survive as English aliases


Исключённый cityId MUST отсутствовать в EN canonical, aliases, exact/fuzzy кандидатах, показателях и AI-выборке. Наличие другого допущенного одноимённого cityId MUST оставаться штатной неоднозначностью. Русские имена этого cityId MUST сохраняться, если они были в принятой RU-выборке.

#### Scenario: A shared city falls below the English boundary
- **WHEN** не-PPLC город с EN difficulty2–3 и RU/EN именами имеет population=10000
- **THEN** все его EN-имена и показатели исключены, а русские имена, aliases и показатели сохранены
- **AND** поиск и AI на EN не возвращают этот cityId даже через алиас

### Requirement: Retained names and ranking values do not change

Для оставшихся EN cityIds значения city/name IDs, отображаемых имён, ключей, canonical flags, букв/диапазонов, familiarityRank и difficulty MUST совпадать с принятой поставкой. Модель, культурные центры и пороги difficulty MUST сохраняться; новое распределение MUST получаться только удалением городов.

#### Scenario: Compare the retained English rows
- **WHEN** новая поставка сравнивается со старым EN subset по population>=15000 OR PPLC OR EN difficulty=1
- **THEN** полные наборы city_names совпадают в обе стороны
- **AND** алиасы не перенумерованы и не переклассифицированы, rank/difficulty не подогнаны под прежние counts

### Requirement: Russian semantic data is preserved completely

RU city_names, RU country_names и общие атрибуты cities для всех RU cityIds MUST совпадать по полным значениям с принятой поставкой. Русские конфиги, IDs, ranks/difficulty, counts и результаты игры MUST сохраняться. Ненулевой RU semantic diff MUST запрещать подключение кандидата.

#### Scenario: Preserve the Russian baseline
- **WHEN** квалифицируется новая общая поставка
- **THEN** RU остаётся 33401 cities/34428 names/1027 aliases/244 countries и 375/2674/9956/20396 по сложностям
- **AND** двустороннее сравнение всех русских строк и атрибутов городов не выявляет изменений

### Requirement: Shared rows and release counts match the remaining views

Общие cities MUST оставаться объединением допущенных языковых cityIds; город MUST удаляться физически только без имён во всех языках. EN country names MUST соответствовать странам оставшихся EN-городов по прежней политике перевода. Схема, индексы, metadata, counts, hash и manifest MUST быть согласованы.

#### Scenario: Shared low-population row and English-only orphan
- **WHEN** два исключённых EN-города отличаются наличием русского имени
- **THEN** общий city сохраняется для RU в первом случае и удаляется во втором
- **AND** пересчитанные counts не требуют равенства глобального union и размера EN

### Requirement: Population exclusions are reported independently of naming coverage

Отчёт MUST различать исключения по населению, отсутствие пригодных имён и допуск по PPLC/easy; пересечения MUST считаться без дублей. MUST публиковаться список удалений и сохранённых ниже порога cityIds с population/difficulty/причинами. Raw en presence MUST считаться до фильтра; PPLA coverage отражает новую политику.

#### Scenario: Qualify the current source snapshot
- **WHEN** применяется порог к принятой поставке english-stage22-v1 и тем же исходникам
- **THEN** остаются34211 EN cities/101800 names/67589 aliases; удалено35720 ранее допущенных EN cityIds
- **AND** EN сложности равны315/2479/14989/16428, сохранены все241 PPLC и весь прежний набор315 easy cityIds
- **AND**40 сохранённых ниже порога cityIds одновременно PPLC и easy и учитываются один раз; исключены1052 PPLA
- **AND** прежние 47637 cityIds без сырой en-записи не переименованы в число исключённых по населению

### Requirement: The qualified catalog replaces the active release pair

После проверки кандидат MUST подключаться совместно как SQLite asset и matching manifest с новой версией, сохраняя schema2/format2, имя файла и языки ru,en. Android, console и benchmark MUST читать обновлённые выборки. Обновление MUST NOT очищать настройки, TOP10 или возвращать закрытые snapshots в кэш.

#### Scenario: Upgrade the installed application
- **WHEN** пользователь устанавливает сборку с квалифицированной уменьшенной поставкой поверх предыдущей
- **THEN** новые EN-партии используют уменьшенную выборку, RU сохраняет прежние результаты, настройки и рекорды остаются
- **AND** прежний живой view соблюдает существующий lifetime, а новая версия открывается по согласованной идентичности поставки
