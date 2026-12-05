## MODIFIED Requirements

### Requirement: One purchase per player turn
On first successful delivery, the game SHALL debit the lesser of the balance and the configured cost (default 50), without multiplication. It SHALL independently subtract the configured reserve penalty (default 50), clamped at zero. Only the actual positive balance debit SHALL animate as a red negative number falling from the score bar for one second. The visible debit segment SHALL detach and fade over the same interval.

#### Scenario: Full, partial and zero balance
- **WHEN** a hint costing 50 is delivered at balances of 80, 30 and 0 respectively, with reserve 120
- **THEN** balances become 30, 0 and 0, with animations −50, −30 and none respectively
- **AND** reserve becomes 70 in every case, even during the search pause

#### Scenario: Restoring the current hint
- **WHEN** the player taps again during the same turn, including after clearing the field, rejected input or screen rotation
- **THEN** the same city is restored without another purchase, reserve deduction or penalty animation. Rapid taps while searching result in at most one purchase.

#### Scenario: No hint delivered
- **WHEN** search fails or no city is available
- **THEN** neither balance nor reserve incurs a penalty
