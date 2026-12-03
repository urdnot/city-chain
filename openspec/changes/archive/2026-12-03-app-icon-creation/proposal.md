# Proposal

## Why

Пользователь разработал концепцию City Chain — силуэт города над двумя переплетёнными буквами C. Нужен единый векторный исходник и подготовленные производные для Android launcher и Google Play с разными правилами масштаба.

## What Changes

- Создать `assets/branding/app-icon.svg`: чёрная композиция по приложенному образцу на прозрачном фоне, без растровых вставок и шрифтов.
- Из того же SVG подготовить отдельные foreground/background и monochrome, Android VectorDrawable XML и adaptive-icon XML в `assets/branding/android/`.
- Создать `assets/branding/google-play-icon.png`: 512×512, RGBA 32-bit, sRGB, белый непрозрачный фон, полный квадрат без внешней тени/скругления.
- Применить правила `codex-artifacts/adaptive_icon_gpc_icon_recommendations.md`: adaptive — значимые элементы внутри центрального круга 66 dp на холсте 108 dp; Play — ширина композиции 65–70%.
- Сохранить previews, проверку малых размеров и масок, инструкции по повторному получению производных.
- По явному решению пользователя только создать файлы в assets/branding. Не менять app/src, manifest, установленные launcher-иконки или публиковать в Google Play.

## Capabilities

### New Capabilities

- `application-branding-assets`: единый SVG логотипа и согласованные автономные adaptive/Play-производные с проверяемыми размерами и безопасными областями.

### Modified Capabilities

Нет опубликованных основных specs. Предыдущая палитра top app bar — отдельный UI-значок, здесь не используется.

## Impact

Новая папка assets/branding с исходником, Android-пакетом, PNG и README/генерацией. Проверочные материалы в build/design-previews/app-icon-creation. Приложение и его зависимости не меняются; APK, тесты игровой логики и переимпорт каталога не требуются. Подключение и legacy-иконки API 24–25 отложены до отдельной задачи интеграции.
