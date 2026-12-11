## Why

Java 25 предупреждает о вызове System.loadLibrary из Conscrypt при подписи и проверке APK. Явное разрешение доступа к нативным библиотекам для двух запусков apksigner устранит предупреждение и сохранит диагностику реальных ошибок.

## What Changes

- Запускать apksigner.jar напрямую через Java из Android Studio с параметром `--enable-native-access=ALL-UNNAMED` для sign и verify.
- Проверять наличие JAR до сборки. Сохранить ключ, передачу пароля, проверку кодов возврата и установку через USB.

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

- `physical-device-release-deployment` ограничивает разрешение нативного доступа процессами подписи и проверки APK.

## Impact

Меняется только scripts/build-and-deploy.ps1. Команда запуска, настройки Java на компьютере, приложение, схемы подписи и сборка AAB остаются прежними.
