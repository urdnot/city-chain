# Design

## Context

См. proposal.md. app minSdk=24, targetSdk=36. Manifest уже содержит android:icon=@mipmap/ic_launcher и android:roundIcon=@mipmap/ic_launcher_round; activity не переопределяет иконку. В res сейчас два adaptive XML v26 с шаблонными drawable/ic_launcher_background и drawable/ic_launcher_foreground, и по два WebP в пяти density-папках. Готовый branding-пакет имеет семь XML и пока не содержит legacy-растров. Проверенный SVG-источник — citychain-v3.svg.

## Goals / Non-Goals

**Goals:** подключить подготовленные слои без перерисовки, обеспечить выбор ресурсов на API 24–25/26–32/33+, не оставлять шаблонную fallback-иконку.

**Non-Goals:** менять manifest, UI, название/package, темы или геометрию знака; копировать Play PNG в приложение; публиковать сборку. Новые зависимости приложения не нужны.

## Decisions

### 1. Точная карта копирования XML

Пути в таблице относительны корню проекта. Все семь файлов копировать побайтово, сохраняя имена и структуру:

| Из assets/branding/android/ | В app/src/main/res/ |
| --- | --- |
| drawable/citychain_background.xml | drawable/citychain_background.xml |
| drawable/citychain_foreground.xml | drawable/citychain_foreground.xml |
| drawable/citychain_monochrome.xml | drawable/citychain_monochrome.xml |
| mipmap-anydpi-v26/ic_launcher.xml | mipmap-anydpi-v26/ic_launcher.xml |
| mipmap-anydpi-v26/ic_launcher_round.xml | mipmap-anydpi-v26/ic_launcher_round.xml |
| mipmap-anydpi-v33/ic_launcher.xml | mipmap-anydpi-v33/ic_launcher.xml |
| mipmap-anydpi-v33/ic_launcher_round.xml | mipmap-anydpi-v33/ic_launcher_round.xml |

v26 заменяет существующие XML, v33 и три drawable добавляются. Manifest сохраняется: новые XML используют уже существующие resource names. Не переносить каталог branding целиком и не добавлять asset-папку в sourceSets. SVG, concepts.png, google-play-icon.png и генератор в APK не включать как Android-ресурсы.

### 2. Legacy для minSdk 24

Добавить локальный assets/branding/scripts/generate_legacy_icons.py, читающий готовые VectorDrawable foreground/background. Применить их масштаб и перенос, скомпозировать знак на белом фоне в центральной видимой области 72×72 из adaptive-холста 108×108; подготовить normal со скруглённой квадратной подложкой и round с круглой подложкой. Снаружи подложки — прозрачность. Это сохраняет визуальный масштаб adaptive-preview, в отличие от использования отдельного Play PNG с его масштабом 60%.

Производные сохранить под assets/branding/android, затем скопировать в app/src/main/res с теми же относительными путями:

| Папка | Размер каждого файла | Файлы |
| --- | --- | --- |
| mipmap-mdpi | 48×48px | ic_launcher.png, ic_launcher_round.png |
| mipmap-hdpi | 72×72px | ic_launcher.png, ic_launcher_round.png |
| mipmap-xhdpi | 96×96px | ic_launcher.png, ic_launcher_round.png |
| mipmap-xxhdpi | 144×144px | ic_launcher.png, ic_launcher_round.png |
| mipmap-xxxhdpi | 192×192px | ic_launcher.png, ic_launcher_round.png |

Normal rounded-square повторяет иллюстративную маску готового preview (радиус 170/720 стороны), round — окружность. Сохраняются окна, пропорции и полный знак. Скрипт не меняет SVG и текущий Play PNG, не хранит вторую независимую копию path и не использует файлы из build как обязательный исходник. Документировать инструменты и команду в assets/branding/README.md.

Итого при реализации — 7 готовых XML и 10 вновь полученных PNG копируются в res. После добавления PNG удалить десять одноимённых старых WebP: одновременно существовать как дубли одного ресурса они не должны.

### 3. Удаление шаблона и поддержка обновлений

После замены adaptive XML повторно найти ссылки на ic_launcher_background и ic_launcher_foreground во всех source sets. Если ссылок нет, удалить только app/src/main/res/drawable/ic_launcher_background.xml и ic_launcher_foreground.xml. При наличии других ссылок не удалять нужный ресурс автоматически, отразить это в отчёте. Другие drawable не затрагивать.

Копии res проверять по SHA-256 против branding-источников. Ресурсы копируются явно, без Gradle-генерации на каждой сборке: не вводится зависимость обычной Android-сборки от Python/Chrome. README описывает порядок обновления: экспорт adaptive → legacy → явная синхронизация файлов → проверка хешей.

### 4. Адресная проверка

Проверить соответствие всех 17 копий источникам, размер/alpha десяти PNG, разрешимость XML-ссылок и отсутствие дублей PNG/WebP. Проверить неизменность исходных SVG, Play PNG и manifest. Собрать debug и release существующими Gradle-задачами без изменения подписи/версии. Проанализировать manifest/resources собранного пакета: legacy для API 24–25, adaptive v26 для 26–32, adaptive v33 с monochrome для 33+.

В build/design-previews/adaptive-icon-connect-to-project сохранить обзор legacy-иконок, карту ресурсов и verification.md с командами/хешами/результатами сборки. По доступности эмулятора выполнить короткий launcher-smoke API 24 и современной версии, не меняя настройки физического телефона. Если эмулятор недоступен, явно указать ограничение визуального smoke; сборка и проверка квалификаторов обязательны, новый эмулятор ради этой задачи не создавать. Полные тесты игры и широкие UI-прогоны не нужны.

## Risks / Trade-offs

- [Только adaptive подключён, API24 остаётся с шаблоном] → десять legacy PNG включены в объём.
- [Дубли PNG/WebP ломают сборку] → убрать старые WebP в тех же пяти папках.
- [Разные масштабы Play/launcher] → legacy строится из adaptive-слоёв, не из Play PNG.
- [Launcher кэширует старую картинку после обновления] → при smoke отличать кэш launcher от фактического выбора ресурсов, не удалять данные игры ради проверки.
- [Ручные копии расходятся] → явная карта и сравнение хешей с источниками.

## Migration Plan

Обычное обновление ресурсов, без миграции данных и изменения manifest. Источники остаются в branding. Для отката вернуть прежние launcher-ресурсы; настройки и рекорды не затрагиваются. Git-команды не выполняются.
