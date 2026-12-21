# player-move-validation Specification

## Purpose

Проверять, может ли найденный город стать следующим ходом человека, и безопасно подтверждать выбор в актуальном контексте, сохраняя неизменяемость партии.

## Requirements

### Requirement: Explicit non-mutating outcomes
Проверка MUST возвращать AcceptedCandidate, Suggestions, Ambiguous либо Rejected. Все результаты MUST сохранять историю, очки, статус и использованные ID сессии. AcceptedCandidate MUST означать только допустимого подготовленного кандидата, без создания/применения хода и начисления очков.

#### Scenario: Candidate is ready but not applied
- **WHEN** допустимый уникальный город разрешён без необходимости дополнительного выбора
- **THEN** возвращается AcceptedCandidate с найденным playedName, отдельным canonicalName, первой/последней игровой буквой и диапазоном относительно playedName
- **AND** сессия и её производные значения остаются прежними

### Requirement: Phase and catalog compatibility
Проверка MUST допускать ввод только в HumanTurn. Каталог MUST соответствовать catalogVersion и языку сессии, а набор правил — rulesVersion; несовместимость MUST возвращаться явно и не маскироваться отсутствием города.

#### Scenario: Wrong phase or version
- **WHEN** проверка вызвана в AppTurn/Finished или с другой версией каталога
- **THEN** возвращается Rejected с соответствующим кодом до поиска имени, без изменения состояния

### Requirement: Matched name letters and city repeats
Допустимость MUST проверяться по первой игровой букве найденного имени playedName и использованным cityId. Для точного алиаса playedName MUST быть этим алиасом, а не canonicalName. Одинаковые имена разных городов MUST NOT считаться повтором одного ID. Сложность сессии MUST NOT ограничивать поиск человека. При активном джокере снимается ограничение первой буквы, запрет повтора cityId сохраняется.

#### Scenario: Required letter after Moscow
- **WHEN** после принятого хода «Москва» требуется «а»
- **THEN** допустимые неиспользованные «Афины» проходят, а точный «Париж» возвращает WrongFirstLetter с expected/actual

#### Scenario: Alias of a used city
- **WHEN** используемый cityId найден по другому алиасу
- **THEN** возвращается CityAlreadyUsed; другой неиспользованный ID с тем же названием не отвергается только по совпадению текста

### Requirement: Exact aliases and explicit fuzzy choices
Несколько точных cityId MUST давать Ambiguous со всеми вариантами. Обычная отправка в Android SHALL использовать только точные совпадения. Нечёткие кандидаты возвращаются по отдельному запросу текстовой подсказки. Допустимое уникальное точное совпадение по алиасу MUST давать AcceptedCandidate с этим алиасом, без подтверждения замены на canonicalName.

#### Scenario: Single fuzzy suggestion
- **WHEN** отправляется «Носква», а затем запрашивается текстовая подсказка для того же ввода
- **THEN** отправка не находит точного совпадения, а подсказка может предложить «Москва» для подстановки и отдельной точной отправки

#### Scenario: Exact alias changes the ending
- **WHEN** точный алиас допустимого города даёт иную последнюю игровую букву, чем canonical-имя
- **THEN** возвращается AcceptedCandidate с алиасом и последней буквой/диапазоном этого алиаса
- **AND** canonicalName не подменяет playedName и отдельное подтверждение алиаса не требуется

#### Scenario: Exact alias changes the first letter
- **WHEN** найденный точный алиас начинается с требуемой буквы, а canonicalName — с другой
- **THEN** проверяется начало алиаса, кандидат может быть допустим, canonicalName остаётся только метаданными

### Requirement: Unavailable candidates remain explainable
Точный недопустимый город MUST возвращать причину нарушения без подмены нечётким совпадением. Для вариантов выбора MUST быть доступны причины блокировки; недопустимый выбранный город MUST NOT становиться AcceptedCandidate.

#### Scenario: Used or wrong-letter homonym
- **WHEN** среди точных омонимов есть использованный город и допустимый город
- **THEN** Ambiguous сохраняет оба ID с доступностью/причинами, а подтверждение использованного возвращает CityAlreadyUsed

### Requirement: Revision-bound confirmation
Предложение выбора MUST быть неизменяемо связано с sessionId, снимком партии, версиями каталога/правил, языком и ревизией запроса. Подтверждение MUST принимать только ID из выданного предложения, заново проверять контекст, текущую фазу, букву и повтор; устаревший или посторонний выбор MUST отклоняться.

#### Scenario: Stale selection
- **WHEN** после получения списка изменились ввод/ревизия, история, статус, sessionId или версия каталога/правил
- **THEN** прежний выбор возвращает StaleChoice и не принимается автоматически

#### Scenario: Unknown selected ID
- **WHEN** в подтверждение передан cityId, отсутствующий в исходном предложении
- **THEN** возвращается InvalidChoice без нового нечёткого поиска и без изменения партии

### Requirement: Existing session contracts remain intact
Контекст ревизии и ожидающий выбор MUST существовать отдельно от существующих GameSession/GameStatus/Move. Этап 4 MUST NOT реализовывать AwaitingChoice как новый статус партии, движок, переходы фаз, UI или хранение состояния.

#### Scenario: Future coordinator can consume a result
- **WHEN** получен список предложений либо подготовленный кандидат
- **THEN** вызывающий код получает все нужные данные и причины через доменные типы без Android-зависимостей и без изменения контрактов этапов 0–2
