# Proposal

## Why

В assets/branding подготовлена новая adaptive icon, но приложение всё ещё использует шаблонные launcher-ресурсы. Требуется подключить актуальный знак на поддерживаемых Android, сохранив fallback для API 24–25.

## What Changes

- Скопировать семь готовых XML из assets/branding/android в соответствующие папки app/src/main/res: три drawable и normal/round adaptive v26/v33.
- Подготовить из тех же adaptive-слоёв десять legacy PNG для mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi и заменить ими десять шаблонных WebP normal/round.
- Сохранить имена ic_launcher/ic_launcher_round: ссылки manifest уже правильные и остаются неизменными.
- Удалить два старых шаблонных drawable только после проверки отсутствия других ссылок.
- Обновить инструкцию branding и сохранить адресный отчёт проверки подключения.

## Capabilities

### New Capabilities

- `application-launcher-icon`: выбор актуального City Chain launcher-значка на API 24–25, adaptive на API 26+ и monochrome на API 33+.

### Modified Capabilities

Нет опубликованных main specs. Прежний автономный branding-пакет остаётся источником файлов.

## Impact

Изменяются только launcher-ресурсы, добавляется локальная генерация legacy PNG и документация. Код приложения, тема, языки, каталоги и поведение игры не меняются. google-play-icon.png и SVG не копируются в Android res. Нужны сборка ресурсов/APK и адресная проверка выбора иконок; полный набор тестов игры не требуется. Git-команды не выполняются.
