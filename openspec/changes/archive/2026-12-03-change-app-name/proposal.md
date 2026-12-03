# Proposal

## Why

Отображаемое Android-название приложения остаётся шаблонным CityGame. Его нужно заменить на бренд City Chain одинаково для всех поддерживаемых локалей.

## What Changes

- Изменить app_name на City Chain в values/strings.xml, values-en/strings.xml и values-uk/strings.xml.
- Сохранить использование @string/app_name в application и MainActivity.
- Проверить итоговое название в собранных Android-ресурсах и APK.

## Capabilities

### New Capabilities

- `application-display-name`: единое отображаемое Android-название City Chain независимо от поддерживаемой локали.

### Modified Capabilities

Нет опубликованных основных specs.

## Impact

Три строковых ресурса. Идентификатор приложения, namespace, имена Kotlin-классов/тем, rootProject.name и пользовательские данные не переименовываются. Отдельные заголовки game_title («Города»/«Міста»/«Cities») сохраняются. Правка не включает Google Play listing, установку, запуск эмуляторов, Git-команды или полный набор тестов игры.
