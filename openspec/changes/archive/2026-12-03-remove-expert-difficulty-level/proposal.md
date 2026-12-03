# Proposal

## Why

Игроку нужны три сложности. Сложный режим должен охватывать весь каталог каждого языка. Сейчас часть городов доступна ИИ только на четвёртом уровне, а движок использует этот уровень также при продолжении партии.

## What Changes

- **BREAKING** Убрать Expert из Android, консоли и игрового контракта. В старых настройках читать expert как Hard.
- В импорте RU, EN и UK объединить классы 3 и 4. Сохранить состав первых двух классов, все имена, ранги и правила начисления очков.
- Выпустить и подключить новую пару SQLite и манифеста. Проверить замену каталога при обновлении без очистки данных.
- Сохранить пороги победы. После победы продолжать на Hard без повторной сдачи. Ограничить поиск подсказок уровнем Hard.

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

- Классификация, пакет и чтение каталога — `published-catalog-compatibility`, `catalog-ranking`, `offline-city-catalog`, `catalog-name-loading`, `android-city-catalog`, `english-city-catalog`, `ukrainian-city-catalog`, `english-catalog-population-eligibility`.
- Пределы выбора, подсказки и неизменный расчёт очков — `ai-city-selection`, `city-hints`, `game-engine`, `city-scoring`, `game-session-contract`, `game-language-profiles`, `english-language-rules`.
- Победа и продолжение на Hard — `ai-surrender-policy`, `post-victory-play`, `game-completion-flow`, `completion-dialog-presentation`, `game-score-submission`, `english-game-presentation`.
- Три режима, границы выбора и настройки — `last-game-settings`, `menu-and-scores-interaction`, `main-menu-presentation`, `console-city-game`.
- Матрицы проверки трёх режимов — `catalog-performance-measurement`, `russian-version-acceptance`, `three-language-release-acceptance`.

## Impact

Затронуты catalog-tool, game-core, console-game, Android, проверки выпуска и актуальная документация. Исходные данные GeoNames, языковые правила, рекорды и экономика игры сохраняются. Исторические отчёты остаются описанием прежних выпусков.
