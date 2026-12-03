# english-feature-code-eligibility Specification

## Purpose

Определяет первичный отбор допустимых типов населённых пунктов для английской игры и воспроизводимую поставку каталога с неизменными русскими данными.

## Requirements

### Requirement: Feature code is the first English admission rule

EN импорт MUST допускать к дальнейшей обработке только featureCode из PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD. Проверка MUST предшествовать population admission, расчёту ранга и обработке имён. Любой другой код MUST исключать объект из EN независимо от населения, сложности и aliases.

#### Scenario: Excluded feature cannot bypass the filter
- **WHEN** объект PPLX имеет большое население, лёгкую сложность и пригодные имена
- **THEN** ни canonical, ни aliases этого cityId не входят в EN
- **AND** такое же правило применяется к PPLH, PPLQ и любому коду вне списка

#### Scenario: Allowed features still obey existing admission
- **WHEN** объект имеет один из восьми разрешённых кодов
- **THEN** он проходит прежние проверки населения и пригодности имён
- **AND** PPLCD сам по себе не получает нового исключения из порога населения

### Requirement: Document the rule before existing English rules

Документ codex-artifacts/en_import_rules.md MUST начинаться с нового правила отбора типов после заголовка и до прежних разделов. Ссылки на допуск MUST учитывать feature-фильтр вместе с прежним population/PPLC/easy правилом. Остальная семантика импорта MUST сохраняться.

#### Scenario: Read the English import procedure
- **WHEN** разработчик открывает обновлённые правила
- **THEN** первым правилом указан точный набор восьми кодов и порядок последующих проверок

### Requirement: Record and validate feature policy without breaking legacy catalogs

Новая поставка MUST явно хранить версию feature policy и разрешённый набор кодов. Валидация MUST отвергать неизвестную или неполную политику и запрещённые EN-объекты. Legacy без этих полей MUST читаться по прежним правилам. Repack и пересчёт MUST сохранять политику входа, не приписывая её legacy автоматически.

#### Scenario: Read legacy and detect a violated new policy
- **WHEN** проверяются старый каталог без feature metadata и новый с политикой, но с PPLX в EN
- **THEN** старый не отклоняется из-за отсутствия новой политики, а новый отклоняется
- **AND** PPLX, присутствующий только в RU, не нарушает EN-политику

### Requirement: Report feature exclusions independently of source naming coverage

Отчёт MUST содержать все исключённые по featureCode source cityIds с кодами и причинами. Feature-отказ MUST иметь приоритет над отказом по населению или имени. Исходные raw en presence/missing MUST считаться по прежнему source inventory до admission, а счётчики принятия MUST относиться к прошедшим feature-фильтр.

#### Scenario: A source city fails multiple conditions
- **WHEN** объект имеет запрещённый код, малое население и непригодное имя
- **THEN** причина исключения города — feature code, без повторного учёта его как population/name отказа
- **AND** существование сырой en-записи учитывается независимо

### Requirement: Retain complete Russian data and unchanged surviving English rows

Новая поставка MUST сохранить все RU city_names/country_names, атрибуты RU городов и RU metadata/config/counts. Оставшиеся EN имена, IDs, canonical flags, буквы, ranges, ranks и difficulty MUST совпадать со старым EN subset разрешённых кодов. Общие cities MUST равняться union фактически допущенных языковых IDs.

#### Scenario: A forbidden English object has Russian names
- **WHEN** PPLX исключается из EN, но присутствовал в RU
- **THEN** общая строка города и все русские имена сохраняются, EN имена полностью удаляются
- **AND** фильтр не применяется глобально к cities или к RU

### Requirement: Activate one qualified rebuilt release pair

Каталог MUST быть пересобран из прежних локальных источников и подключён как согласованная DB/manifest пара после нулевого полного RU diff и точного EN subset сравнения. Схема2/format2, языки ru,en и имя asset MUST сохраняться. Настройки, рекорды и исправленный lifecycle MUST сохраняться.

#### Scenario: Qualify and activate the current snapshot
- **WHEN** пересобирается baseline english-min15000-v1 с новым feature-фильтром
- **THEN** EN содержит31717 городов/97444 имени/65727 aliases,244 названия стран и сложности315/2435/13593/15374
- **AND** RU остаётся33401 город/34428 имён/1027 aliases/244 названия стран и375/2674/9956/20396 по сложностям; union содержит47424 города
- **AND** после подключения EN lookup/gameplay/AI не возвращают исключённые IDs, а RU остаётся работоспособным
