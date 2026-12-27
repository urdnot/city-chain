# score-player-names Specification

## Purpose

Define how players edit optional Unicode names, confirm their intent and read local high scores in all supported interface languages.

## Requirements

### Requirement: Anonymous session ending

В приложении SHALL отсутствовать ввод имени игрока для рекордов, его подсказки, ошибки проверки, подтверждение и показ имён на таблицах. Игровые названия городов, ввод и Unicode-правила города MUST сохранять прежнее поведение.

#### Scenario: All completion types
- **WHEN** открыт любой из трёх диалогов на RU, EN или UK
- **THEN** поля ника, клавиатуры для ника и сообщения о сохранении именной записи нет; подтверждение не зависит от имени или очков
