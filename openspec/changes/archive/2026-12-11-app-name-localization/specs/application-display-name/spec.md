## MODIFIED Requirements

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
