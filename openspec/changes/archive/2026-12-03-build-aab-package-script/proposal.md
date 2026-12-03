# Proposal

## Why

Для внутреннего тестирования City Chain в Google Play нужен подписанный AAB. Сейчас версия задана в Gradle, параметры выпуска записаны в scripts/release.json, а существующий PowerShell-скрипт выпускает APK для устройства.

## What Changes

- Добавить команду PowerShell `scripts/build-aab.ps1`, которая читает настройки выпуска, собирает и подписывает release AAB и сообщает путь к готовому файлу.
- Передавать в сборку versionCode и versionName из JSON. Сохранять проверенный файл как `<build.outputDirectory>/<releaseName>/app-release.aab` относительно корня проекта.
- Оформить текущие настройки как стандартный JSON, сохранив значения полей.

## Capabilities

### New Capabilities

- `release-artifact-packaging` — локальная сборка по конфигурации и размещение готового файла в каталоге выпуска.

### Modified Capabilities

Нет.

## Impact

Затрагивает scripts/release.json, новый PowerShell-скрипт и передачу версии в модуль app. Для подписи используются существующие локальные файлы ключа и пароля. Загрузка в Play Console остаётся отдельным действием владельца.
