# Spec Delta

## Purpose

Обеспечивает отображение актуального знака City Chain как launcher-иконки приложения на всех поддерживаемых версиях Android, включая legacy и системную тематическую окраску.

## ADDED Requirements

### Requirement: Adaptive launcher integration

На API 26+ приложение SHALL использовать adaptive icon из актуального assets/branding/android через существующие имена ic_launcher и ic_launcher_round. Форма знака, прозрачные окна и safe-circle-размещение SHALL сохраняться.

#### Scenario: Resolve adaptive icon
- **WHEN** launcher загружает обычную или круглую иконку приложения на API 26+
- **THEN** выбран актуальный City Chain foreground с белым background вместо шаблонного Android-значка

### Requirement: Monochrome launcher support

На API 33+ ресурс adaptive icon SHALL предоставлять актуальный monochrome-слой. При поддержке тематических иконок launcher SHALL иметь возможность окрашивать маску знака с прозрачными окнами и просветами.

#### Scenario: Resolve themed icon
- **WHEN** launcher на API 33+ запрашивает monochrome
- **THEN** получает слой citychain_monochrome с сохранёнными восемью окнами и просветами C

### Requirement: Legacy launcher compatibility

На API 24–25 приложение SHALL предоставлять обычную и круглую растровые launcher-иконки нового знака для пяти основных плотностей. Они SHALL сохранять пропорции и читаемость знака и не отображать прежнюю шаблонную иконку.

#### Scenario: Load icon without adaptive support
- **WHEN** приложение установлено на API 24 или 25
- **THEN** launcher разрешает существующие имена иконок в новые legacy-ресурсы без ошибки загрузки

### Requirement: Icon-only change

Подключение SHALL сохранять существующие ссылки manifest, поведение приложения, исходные SVG и Google Play PNG. Изменения SHALL ограничиваться launcher-ресурсами, подготовкой legacy-производных и документацией проверки.

#### Scenario: Inspect integrated package
- **WHEN** проверяются ресурсы и manifest собранного приложения
- **THEN** icon/roundIcon по-прежнему ссылаются на прежние имена, новый знак включён в пакет, а SVG и Play PNG не добавлены в Android res
