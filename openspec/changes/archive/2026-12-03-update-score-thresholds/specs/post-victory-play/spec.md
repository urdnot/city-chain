## MODIFIED Requirements

### Requirement: Voluntary surrender precedes candidate selection
На очередном AI-ходе до первой победы движок SHALL проверить политику этапа 5 по текущему счёту и числу принятых человеческих ходов. При выполнении обоих порогов MUST фиксироваться добровольная победа вместо чтения AI-кандидатов. Expert не сдаётся добровольно.

#### Scenario: Both thresholds reached
- **WHEN** очередной AI-ход начинается на Easy со score >=6600 и correctMoves >=17
- **THEN** фиксируется победа по добровольной сдаче, а источник кандидатов и RNG не вызываются

#### Scenario: Only one threshold reached
- **WHEN** достигнут только порог очков либо только порог ходов режима
- **THEN** добровольная победа не фиксируется и выполняется обычный выбор AI

#### Scenario: Expert ignores voluntary thresholds
- **WHEN** на Expert человек накопил большой счёт и число ходов
- **THEN** выполняется обычный выбор AI без добровольной сдачи
