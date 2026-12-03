# Proposal

## Why

Готовый знак citychain-v3.svg нужно подготовить для Android adaptive icon и Google Play без новой перерисовки. Площадки требуют разных масштабов и структуры файлов; исходные пропорции и выровненные окна должны сохраниться.

## What Changes

- Из assets/branding/citychain-v3.svg создать автономный adaptive-пакет в assets/branding/android: foreground, белый background, monochrome, XML v26/v33 для обычного и round имени.
- Создать assets/branding/google-play-icon.png: 512×512, 32-bit RGBA/sRGB, белый непрозрачный квадрат, без внешней тени или запечённого скругления.
- По явному решению пользователя использовать для Play ширину композиции 60% (307.2px), примерно 458.5px по высоте и поля около 26.7px сверху/снизу. Это согласованное отступление от рекомендации 65–70% в документе.
- Подготовить воспроизводимую генерацию, README и проверки масок, прозрачных вырезов и читаемости 48×48.
- Сохранить исходные branding-файлы и не подключать новый пакет к приложению.

## Capabilities

### New Capabilities

- `application-branding-assets`: автономные adaptive/Play-производные из citychain-v3.svg. Путь переиспользует capability прежнего app-icon-creation, но основные specs ещё не опубликованы; новая попытка задаёт актуальный исходник и согласованный масштаб Play.

### Modified Capabilities

Нет опубликованных основных specs. Прежние изменения и исходники остаются историей отдельных итераций.

## Impact

Новые файлы в assets/branding, материалы проверки в build/design-previews/app-icon-adaptive-icon-google-play-icon. Код приложения, manifest и его ресурсы не меняются. Legacy API 24–25 и подключение launcher — отдельная задача. Не нужны тесты игры, установка APK, публикация или Git-команды.
