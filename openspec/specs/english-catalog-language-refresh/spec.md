# english-catalog-language-refresh Specification

## Purpose

Обеспечить воспроизводимое обновление английской выборки из GeoNames по текущим правилам имён, сохраняя русские данные и подключая проверенную согласованную поставку к приложению.

## Requirements

### Requirement: Reimport English names from original local sources

Система MUST повторно импортировать EN из локальных cities5000.txt, alternateNamesV2.txt и countryInfo.txt, используя english-apostrophe-v2 для сохранённых ключей, букв и диапазонов. Повторный импорт MUST заново рассматривать исходные имена, включая ранее объединённые варианты.

#### Scenario: Restore a previously collapsed alternative
- **WHEN** допустимые исходные имена одного города отличаются наличием апострофа и раньше имели общий ключ
- **THEN** повторный импорт сохраняет оба разных ключа, применяя прежний детерминированный выбор canonical и IDs
- **AND** одинаковые ключи трёх поддерживаемых glyph-вариантов объединяются по существующему правилу

### Requirement: Preserve apostrophe display and exact search semantics

EN MUST хранить U+0027/U+2019/U+02BC как ASCII апостроф в normalizedKey, сохранять исходный displayName и пропускать разделитель при выборе игровой буквы. Хранение и runtime MUST применять один текущий EN-профиль. Неявный exact fallback с удалением апострофа MUST NOT добавляться.

#### Scenario: Search an imported name
- **WHEN** сохранено исходное имя Ch’u с новым ключом ch'u
- **THEN** ввод Ch'u, Ch’u и Chʼu даёт точное совпадение с тем же именем и cityId
- **AND** chu совпадает точно только при наличии отдельного допустимого имени с таким ключом

### Requirement: Retain all other English admission and ranking policies

Импорт MUST сохранить текущие источники имён, правила дат/флагов/цифр, whitelist PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD и допуск population>=15000 OR PPLC OR EN difficulty=1. Конфиги модели, центров, дата 2026-11-12 и пороги MUST оставаться прежними. Ранги и difficulty общих cityIds MUST не измениться.

#### Scenario: An apostrophe does not override admission
- **WHEN** исходный город имеет неподдерживаемый featureCode или не проходит прежний допуск по населению
- **THEN** апостроф в имени не позволяет включить город
- **AND** допустимая малонаселённая столица по-прежнему сохраняется при наличии пригодного имени

### Requirement: Preserve the Russian view during English replacement

Новая совместная поставка MUST сохранять все RU city_names и country_names, все колонки cities для RU cityIds, RU descriptor/config/count metadata и прежние storage-версии. Она MUST содержать корректный union городов без висячих ссылок и конфликтов идентичности. Несовместимое обновление общего города MUST отклоняться.

#### Scenario: Replace English while retaining a Russian-only city
- **WHEN** новая EN-выборка объединяется с baseline
- **THEN** RU-only и общие RU cityIds сохраняют все значения, а RU имеет прежние 33401 города
- **AND** RU storage остаётся russian-stage2-v1; EN storage становится english-apostrophe-v2

### Requirement: Publish an auditable independent catalog package

Операция MUST создавать новый output с новой версией, DB и согласованным manifest, проверять целостность, профильные значения, counts и ranking. Baseline и source/config snapshots MUST оставаться неизменными. Отчёт MUST содержать hashes, EN изменения имён/cityIds с причинами, counts по сложностям и доказательство сохранности RU.

#### Scenario: Validation fails before activation
- **WHEN** обнаружен неверный ключ, несовместимые источники, потеря RU строки или конфликт ID
- **THEN** операция завершается ошибкой и активная DB/manifest пара не заменяется
- **AND** baseline остаётся доступным для повторного запуска и отката

### Requirement: Activate the validated package for existing consumers

После успешной проверки приложение MUST поставлять новую DB/manifest пару с корректными version/hash/count pins. Android, console и benchmark MUST читать новую поставку. Обновление MUST сохранять пользовательские настройки и TOP10 и не требовать очистки данных. Путь отката MUST быть документирован.

#### Scenario: Open the updated installed catalog
- **WHEN** приложение с новой поставкой установлено поверх существующего и открывает EN, затем RU
- **THEN** загрузчик использует новую идентичность каталога, EN exact работает по v2, RU проходит контроль
- **AND** engine Start/close работает, после закрытия payload и cache освобождены без изменения пользовательских хранилищ
