# Proposal

## Why

Сейчас релиз City Chain устанавливается под тестовым идентификатором com.example.citygame. Для первой загрузки в Google Play игре нужен постоянный идентификатор и подписанный Android App Bundle.

## What Changes

- **BREAKING** Установленный под именем com.example.citygame экземпляр и его данные останутся отдельными от com.cosmicpickle.citychain.
- Установить публичный applicationId и проверять идентификатор, версию, запуск и подпись готового AAB.
- Зафиксировать сведения для владельца карточки Play Console перед первой загрузкой.

## Capabilities

### New Capabilities

- `play-release-bundle` — постоянная идентичность и проверяемый пакет выпуска City Chain.

### Modified Capabilities

Нет.

## Impact

Модуль app, команды запуска по имени пакета и подготовка релиза. Действующий сценарий установки APK на устройство должен продолжать работать. Публикация в Play Console остаётся отдельным действием владельца.
