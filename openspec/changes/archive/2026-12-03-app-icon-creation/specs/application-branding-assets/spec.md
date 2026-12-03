# Spec Delta

## Purpose

Предоставляет единый векторный логотип City Chain и согласованные автономные файлы Android adaptive icon и Google Play icon, подготовленные по правилам соответствующих площадок.

## ADDED Requirements

### Requirement: Single vector artwork source
`assets/branding/app-icon.svg` SHALL содержать чёрный силуэт города над двумя переплетёнными C по концепции пользователя, на прозрачном фоне, без растров, внешних ресурсов или шрифтов. Все производные SHALL сохранять эту композицию и пропорции с допускаемым различием масштаба/позиционирования.

#### Scenario: Inspect vector source
- **WHEN** SVG открывается в малом и увеличенном размере
- **THEN** видны здания, окна, антенна и две переплетённые C; векторная геометрия не заменена встроенным растром

### Requirement: Adaptive icon package
В `assets/branding/android/` SHALL поставляться отдельные foreground и непрозрачный белый background на холсте 108×108, monochrome-слой и adaptive-icon XML с разрешимыми внутри пакета ссылками. Весь значимый рисунок foreground/monochrome SHALL находиться в центральном круге диаметром 66.

#### Scenario: Launcher masks
- **WHEN** adaptive icon отображается с круглой или скруглённой маской
- **THEN** здания, антенна и обе C не обрезаются, фон полностью покрывает маску

#### Scenario: Monochrome rendering
- **WHEN** monochrome-слой окрашен в системный цвет
- **THEN** окна и просветы остаются вырезами, композиция читается как тот же знак, а не как непрозрачный прямоугольник

### Requirement: Google Play export
`assets/branding/google-play-icon.png` SHALL иметь размер 512×512, формат RGBA PNG с 8 битами на канал, цветовое пространство sRGB, размер не более 1024 KiB и непрозрачный белый фон до краёв. Композиция SHALL занимать 65–70% ширины, полностью помещаться на холсте без искажения пропорций; внешняя тень и готовое скругление углов SHALL отсутствовать.

#### Scenario: Validate Play file
- **WHEN** проверяются размер, режим, размер файла и края PNG
- **THEN** файл отвечает контракту, не имеет прозрачных углов и содержит ту же композицию в отдельном масштабе для Play

### Requirement: Reproducible derivation and small-size review
Пакет SHALL включать инструкции и воспроизводимый способ получения Android/PNG-производных из единого SVG. Изображение SHALL проверяться в размере 48×48 и увеличенно, отдельно для adaptive-масок и Play; допустимая оптическая коррекция SHALL сохранять смысл концепции.

#### Scenario: Regenerate and compare
- **WHEN** производные повторно получены из текущего SVG с описанными параметрами
- **THEN** геометрия и целевые размеры совпадают, а в preview 48×48 распознаются город и переплетённые C

### Requirement: Delivery without application integration
Результат SHALL быть ограничен файлами в `assets/branding` и проверочными материалами в `build/design-previews/app-icon-creation`. Создание пакета SHALL NOT менять manifest, Android-ресурсы приложения, его тему, существующие launcher-иконки или публиковать материалы в Google Play.

#### Scenario: Existing application unchanged
- **WHEN** пакет иконок готов
- **THEN** текущая установленная и собираемая игра продолжает использовать прежние launcher-ресурсы до отдельной задачи подключения
