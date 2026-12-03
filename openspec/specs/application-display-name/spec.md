# application-display-name Specification

## Purpose

Задаёт единое отображаемое название Android-приложения City Chain во всех поддерживаемых локалях, сохраняя его техническую идентичность и отдельные игровые заголовки.

## Requirements

### Requirement: City Chain application label

Отображаемое название Android-приложения и его launcher activity SHALL быть City Chain в default, английской и украинской локалях. Название SHALL сохранять точное написание, регистр и один пробел между словами.

#### Scenario: Resolve label for supported locales
- **WHEN** Android разрешает label приложения или MainActivity для default, en либо uk
- **THEN** результат равен City Chain, без прежнего CityGame или перевода бренда

### Requirement: Preserve installed app identity

Переименование SHALL NOT менять applicationId, namespace, версию приложения, подпись, имена хранилищ или launcher-ресурсы. Оно SHALL изменять отображаемую метку существующего приложения, а не создавать другую идентичность установки.

#### Scenario: Inspect application identity
- **WHEN** сравниваются конфигурация и manifest до и после переименования
- **THEN** технические идентификаторы и ссылки на иконки прежние, а метка разрешается в City Chain

### Requirement: Separate brand and game screen titles

Существующие локализованные game_title и остальные строки игрового интерфейса SHALL сохраняться. Изменение SHALL NOT выполнять массовую замену технических имён CityGame или редактировать Google Play listing.

#### Scenario: Resolve screen title
- **WHEN** приложение загружает заголовок игрового экрана на русском, украинском или английском
- **THEN** используется прежний локализованный game_title, независимо от новой Android-метки приложения
