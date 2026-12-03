## REMOVED Requirements

### Requirement: Voluntary surrender precedes candidate selection
**Reason**: Сценарии прежнего контракта ссылались на четвёртый режим. Проверки перенесены в требование для трёх режимов.
**Migration**: First voluntary surrender precedes candidate selection.

### Requirement: Exhaustion causes forced victory on every mode
**Reason**: Изменилось число режимов и поведение верхнего уровня.
**Migration**: Использовать Exhaustion follows the effective difficulty.

## ADDED Requirements

### Requirement: First voluntary surrender precedes candidate selection
На очередном AI-ходе до первой победы движок SHALL проверить политику этапа 5 по текущему счёту и числу принятых человеческих ходов. При выполнении обоих порогов MUST фиксироваться добровольная победа вместо чтения AI-кандидатов. После продолжения на Hard повторная сдача MUST быть отключена.

#### Scenario: Both thresholds reached
- **WHEN** очередной AI-ход начинается на Easy со score >=6600 и correctMoves >=17
- **THEN** фиксируется победа по добровольной сдаче, а источник кандидатов и RNG не вызываются

#### Scenario: Only one threshold reached
- **WHEN** достигнут только порог очков либо только порог ходов режима
- **THEN** добровольная победа не фиксируется и выполняется обычный выбор AI

#### Scenario: Continued play ignores voluntary thresholds
- **WHEN** после продолжения на Hard человек накопил большой счёт и число ходов
- **THEN** выполняется обычный выбор AI без добровольной сдачи

### Requirement: Exhaustion follows the effective difficulty
Успешное исчерпание допустимых AI-кандидатов в начатой партии SHALL завершать её с победой человека на Hard без предложения продолжения. На Easy и Medium исчерпание MUST предлагать продолжение на Hard. Ошибка источника не считается исчерпанием.

#### Scenario: Hard has no legal reply
- **WHEN** после человеческого хода на Hard источник успешно не нашёл ни одного неиспользованного города
- **THEN** партия становится Finished с причиной вынужденного отсутствия ходов AI и победой человека

#### Scenario: No reply while continuing an existing victory
- **WHEN** допустимых городов нет при продолжении либо позднее в продолженной партии
- **THEN** цепочка завершается, исходная победа сохраняется и отдельно доступна причина окончательного завершения из-за отсутствия ходов
