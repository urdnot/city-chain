# Spec Delta

## MODIFIED Requirements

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
