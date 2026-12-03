# application-branding-assets Specification

## Purpose

Предоставляет согласованные автономные ресурсы Android adaptive icon и Google Play из актуального векторного знака City Chain с проверяемыми размерами, прозрачностью и размещением.

## Applicability

The isolated export scenarios describe asset generation. The generated artwork was subsequently integrated under application-launcher-icon.

## Requirements

### Requirement: Current SVG as sole artwork source

Все производные SHALL строиться из assets/branding/citychain-v3.svg с сохранением формы, пропорций, прямых граней, скруглений и выровненных окон. Исходные branding-файлы SHALL оставаться неизменными. Масштаб и перенос всей композиции могут различаться для adaptive и Play.

#### Scenario: Preserve aligned windows
- **WHEN** исходник конвертируется в производные
- **THEN** сохраняются два выровненных ряда центральных окон с учётом их исходных трансформаций, без повторной трассировки или независимой перерисовки

### Requirement: Standalone adaptive package

В assets/branding/android SHALL поставляться векторные foreground, белый непрозрачный background и monochrome на холсте 108×108dp. Значимый рисунок SHALL целиком находиться в круге с центром (54,54), радиусом 33dp. Adaptive XML SHALL включать normal/round имена v26 и v33 с разрешимыми ссылками внутри пакета.

#### Scenario: Preview launcher masks
- **WHEN** значок показан под круглой и скруглённой масками
- **THEN** здания, антенна и обе C не обрезаны, белый фон покрывает маску
- **AND** v26 использует foreground/background, v33 дополнительно предоставляет monochrome

### Requirement: Transparent icon cutouts

Foreground и monochrome SHALL иметь прозрачный фон, окна и просветы. Белые окна исходного SVG SHALL NOT превращаться в непрозрачные участки monochrome. Оба слоя SHALL сохранять одну и ту же маску знака.

#### Scenario: Apply monochrome tint
- **WHEN** monochrome окрашен одним цветом на контрастном фоне
- **THEN** восемь окон и просветы C остаются видимыми вырезами, фон не окрашивается как сплошной квадрат

### Requirement: Play PNG at agreed scale

assets/branding/google-play-icon.png SHALL быть PNG 512×512, RGBA 8 бит на канал, sRGB, не более 1 048 576 байт. Фон SHALL быть белым и непрозрачным до краёв. Знак SHALL сохранять пропорции, занимать 60% ширины по векторным bounds и центрироваться без обрезки, внешней тени и запечённого скругления.

#### Scenario: Validate Play composition
- **WHEN** проверяется PNG и преобразование исходника
- **THEN** ширина векторной композиции равна 307.2px, высота примерно 458.5px, вертикальные поля примерно 26.7px
- **AND** все пиксели имеют alpha=255, файл соответствует размеру и формату; растровые bounds могут отличаться на величину сглаживания

### Requirement: Reproducible export and review

Пакет SHALL содержать локальный генератор и README. Материалы проверки SHALL включать параметры размещения, проверку XML/PNG/прозрачности, adaptive-маски и previews 48×48. Повторная генерация SHALL сохранять геометрию и размеры без второй независимой копии рисунка.

#### Scenario: Regenerate deliverables
- **WHEN** генератор повторно запущен на том же исходнике
- **THEN** производные имеют ту же геометрию и размещение, а отчёт соответствует текущему хешу SVG

### Requirement: Assets without app integration

Результаты SHALL ограничиваться assets/branding и проверочной папкой build/design-previews/app-icon-adaptive-icon-google-play-icon. Manifest, ресурсы и код приложения SHALL NOT меняться; установка и публикация SHALL NOT выполняться.

#### Scenario: Deliver independent package
- **WHEN** файлы готовы
- **THEN** приложение продолжает использовать прежнюю launcher-иконку до отдельной задачи подключения
