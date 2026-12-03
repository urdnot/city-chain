# Proposal

## Why

Файл app-release.aab приходится открывать или искать в каталоге выпуска, чтобы определить его версию. Имя с versionName и versionCode позволит выбрать нужный подписанный пакет для загрузки в Google Play.

## What Changes

- **BREAKING** Конечный путь будет иметь вид `<outputDirectory>/<releaseName>/app-v<versionName>-<versionCode>.aab`. Оба значения берутся из scripts/release.json.
- После проверки подписи скрипт выведет полный путь к этому файлу. Сборки разных версий смогут храниться рядом в одном каталоге выпуска.

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

- `release-artifact-packaging` — уточняется требование Deliver a named artifact. Исходная спецификация находится в выполненном изменении build-aab-package-script. При синхронизации спецификаций сначала следует перенести в основной каталог исходное изменение.

## Impact

Изменение касается конечного пути в scripts/build-aab.ps1 и пользователей, которые обращаются к артефакту по фиксированному имени. Gradle продолжает предоставлять исходный AAB для подписи по своему штатному пути.
