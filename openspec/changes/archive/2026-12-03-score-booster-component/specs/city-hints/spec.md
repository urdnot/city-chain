## MODIFIED Requirements

### Requirement: One purchase per player turn
On first successful delivery, the game SHALL debit the lesser of the balance and the configured cost (default 50), without multiplication. It SHALL independently subtract the configured reserve penalty (default 50), clamped at zero. Only the actual positive balance debit SHALL animate as a red negative number with unchanged timing, position and motion.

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

### Requirement: Normal validation and identity-based reward
The game SHALL validate the draft normally and compare the resolved city ID to this turn's suggestion. A match SHALL earn zero points and no reserve bonus. Any other accepted city SHALL earn the multiplied reward followed by the independent move bonus. Both count as correct moves and enter history exactly once.

#### Scenario: Same city entered differently
- **WHEN** the player confirms the suggested city, retypes it or submits an accepted alias resolving to the same ID
- **THEN** play passes to the AI with no reward, gain animation or reserve bonus, even if the hint was free at zero balance

#### Scenario: Player supplies a different city
- **WHEN** normal validation accepts another city ID, including one selected among ambiguous matches
- **THEN** the player receives multiplied points, the matching animation and the reserve bonus. Both earlier deductions stand.

#### Scenario: Victory threshold and record
- **WHEN** a correct move is evaluated for victory or the player finishes the session
- **THEN** correct-move counting includes hinted moves. Comparisons, final displays and saved records use the balance after hint debits and actual rewards. Existing victory thresholds and starter records remain unchanged.
