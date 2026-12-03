## MODIFIED Requirements

### Requirement: JVM launch with an existing catalog
Консольная игра SHALL запускаться без Android runtime/устройства. По умолчанию MUST использоваться app/src/main/assets/catalog/cities-ru.sqlite из корня проекта; --db задаёт другой файл, --difficulty принимает easy/medium/hard с default hard. --help выводит справку без начала партии.

#### Scenario: Default launch
- **WHEN** пользователь запускает игру из корня проекта без параметров
- **THEN** загружается готовый каталог и начинается русская партия Hard без импорта GeoNames

#### Scenario: Bad argument
- **WHEN** передан неизвестный параметр, отсутствует его значение или неверна сложность (включая удалённый аргумент expert)
- **THEN** выводится понятная ошибка и процесс завершается с кодом 2 до начала партии
