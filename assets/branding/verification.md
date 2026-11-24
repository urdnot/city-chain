# Проверка adaptive/Google Play export

Дата: 2026-11-24. Источник — citychain-v3.svg, SHA-256 `a10766094f30b43e6c2d5169331bdeb30d906aa5ddd9c8a4cae1f73d6e306446`. Прежние SVG и concepts.png проверены по хешам и не изменены. Файлы созданы автономно, без подключения к приложению.

## Экспорт

```powershell
python assets/branding/scripts/generate_icons.py --chrome "C:\Program Files\Google\Chrome\Application\chrome.exe"
```

Среда: Python 3.12.14, NumPy 2.3.5, Pillow 13.0.0, Chrome 158.0.8127.36. Повторная генерация выполнена: RGBA-пиксели Play PNG, хеши семи XML, bounds и adaptive-параметры совпали. PNG-метаданные не считаются гарантией побайтовой идентичности между запусками/движками. Исходные SVG не содержатся второй копией в скрипте; генератор читает их пути и учитывает translate центральных окон.

Машинный отчёт с актуальными хешами всех экспортов: [validation.json](../../build/design-previews/app-icon-adaptive-icon-google-play-icon/validation.json). Команда генерации проверяет характеристики PNG/alpha/XML и исходные хеши автоматически. README содержит структуру комплекта и будущие пути интеграции.

## Геометрия и вырезы

Фактические bounds: [19.4167660574, 20.6936753736, 180.4824385093, 261.0933661525]. Нормализация учитывает четыре translate окон. В исходнике окна белые; в экспортном evenOdd-контуре они прозрачны. Композит на белом фоне сравнен с исходным браузерным рендером 800×1120: IoU маски 99.9742%. Небольшие различия покрытия края возникают при объединении subpaths и сглаживании; повторной подгонки геометрии не было. Увеличенный просмотр подтвердил сохранность прямых граней, скруглений, двух рядов центральных окон и обеих C.

Все восемь центров окон имеют alpha=0 в foreground, точка фона также прозрачна. Foreground/monochrome XML идентичны, их маски одинаковы; monochrome tint просмотрен на контрастной подложке. Разрывы C сохраняются как прозрачные промежутки, белого непрозрачного квадрата в маске нет.

## Adaptive

- Холст слоёв: 108×108dp, viewport 108×108.
- Масштаб: 0.221171230609722.
- Перенос: (31.8940234640436, 22.8384066278934).
- Размер композиции: 35.6230929852×53.1694954478dp, центр (54,54).
- Диагональ bounds: 64dp < 66dp. Это консервативное доказательство нахождения всей композиции внутри безопасного круга r=33.
- Измеренный максимальный радиус непрозрачного/полупрозрачного контура: 28.6633040664dp при alpha-рендере 1080×1080.
- Три VectorDrawable и четыре adaptive XML; все ссылки разрешаются внутри android/.

Android XML проверен изолированным aapt2 compile/link (build-tools 36.1.0, platform android-36.1), оба завершились с кодом 0:

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$preview = 'build/design-previews/app-icon-adaptive-icon-google-play-icon'
& "$sdk/build-tools/36.1.0/aapt2.exe" compile --dir assets/branding/android -o "$preview/compiled.zip"
& "$sdk/build-tools/36.1.0/aapt2.exe" link --manifest "$preview/AndroidManifest.xml" -I "$sdk/platforms/android-36.1/android.jar" --min-sdk-version 24 --target-sdk-version 36 -o "$preview/branding-check.apk" "$preview/compiled.zip"
```

Тестовый manifest находится только в build: package com.example.citychainbranding, application icon=@mipmap/ic_launcher и roundIcon=@mipmap/ic_launcher_round. Этот проверочный ресурсный пакет не устанавливался. Он не заменяет отдельную будущую интеграцию и legacy launcher-ресурсы API 24–25.

## Google Play

- Файл google-play-icon.png: 512×512, RGBA 8 bit/channel; IHDR color type 6.
- Встроен профиль ICC sRGB, проверено его описание.
- Alpha min=max=255; белый фон до краёв, без запечённой маски/внешней тени.
- Размер около 31 КБ, точное актуальное значение в validation.json; существенно меньше 1 048 576 байт.
- Масштаб: 1.90729654136378; перенос (65.3664692543195, −12.7257248519867).
- Векторная ширина 307.2px = 60%, высота 458.5134987675px; вертикальные поля 26.7432506163px, горизонтальные 102.4px.

60% — явное решение пользователя вместо 65–70% в рекомендациях. Форма знака не деформировалась. Внутренний отрицательный translate Y допустим: он компенсирует исходные поля, фактическая антенна остаётся внутри PNG с указанным верхним отступом.

## Предпросмотр и комплект

В [папке previews](../../build/design-previews/app-icon-adaptive-icon-google-play-icon/) сохранены overview.png, source/normalized, foreground, circle, rounded, monochrome, play, варианты -48.png, foreground.svg, normalized.svg, safe-circle.png и validation.json. Просмотрены обзор, восьмиоконная композиция и маски. В 48×48 город и две C распознаются; мелкие окна и антенна закономерно уменьшаются. Геометрия ради читаемости не упрощалась. Реальные OEM-маски и системные цвета могут отличаться от иллюстрации.

В assets/branding присутствуют исходный SVG, семь Android XML, Play PNG, локальный генератор, README и этот отчёт. Manifest/app/src, установленные launcher-ресурсы, старые previews и скиллы не менялись. Git, Gradle и полные тесты игры не запускались. Установка на устройство и публикация не выполнялись. Визуальное утверждение пользователя не предполагается.

Проверка: `openspec validate app-icon-adaptive-icon-google-play-icon --strict`. Результат фиксируется при завершении checklist изменения.
