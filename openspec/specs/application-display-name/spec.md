# application-display-name Specification

## Purpose

Задаёт единое отображаемое название Android-приложения City Chain во всех поддерживаемых локалях, сохраняя его техническую идентичность и отдельные игровые заголовки.

## Requirements

### Requirement: City Chain application label

Название приложения и его ярлыка SHALL совпадать и определяться локалью Android. Написание и регистр обязательны.

#### Scenario: Resolve label for supported locales
- **WHEN** Android выбирает русский, украинский или английский ресурс для приложения и MainActivity
- **THEN** обе метки равны соответственно «Города», «Міста» или «City Chain» с одним пробелом между английскими словами

#### Scenario: Fall back to the default label
- **WHEN** среди настроенных языков нет подходящего перевода
- **THEN** обе метки равны «City Chain»

#### Scenario: Change only the game language
- **WHEN** при русской локали Android пользователь выбирает украинский язык игры
- **THEN** ярлык сохраняет название «Города», а игровой заголовок показывает «Міста»

### Requirement: Preserve installed app identity

Локализация SHALL сохранять applicationId, namespace, версию, подпись, имена хранилищ и ресурсы значка существующего приложения.

#### Scenario: Inspect application identity
- **WHEN** сравниваются конфигурация и манифест до и после локализации
- **THEN** технические идентификаторы и ссылки на иконки прежние, а метка той же установки соответствует локали Android

### Requirement: Separate brand and game screen titles

Существующие локализованные game_title и остальные строки игрового интерфейса SHALL сохраняться. Изменение SHALL NOT выполнять массовую замену технических имён CityGame или редактировать Google Play listing.

#### Scenario: Resolve screen title
- **WHEN** приложение загружает заголовок игрового экрана на русском, украинском или английском
- **THEN** используется прежний локализованный game_title, независимо от новой Android-метки приложения
