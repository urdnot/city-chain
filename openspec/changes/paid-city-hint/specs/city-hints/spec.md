# Spec Delta

## Purpose

Let a player request an eligible city during their turn, see its cost in points and confirm or edit the suggestion before playing.

## ADDED Requirements

### Requirement: Game-only hint control
The game SHALL offer a compact rectangular icon-only bulb immediately left of the theme palette. It SHALL use the existing bulb artwork, a localized accessible action name including the configured cost, and a distinct touch target of at least 48 × 48 dp. Eligibility SHALL depend on an actionable player turn and be independent of score.

#### Scenario: Available during input
- **WHEN** a player can enter a city, including with the keyboard open or a zero balance
- **THEN** the bulb is reachable, the title stays centered, and the theme toggle remains the trailing action.

#### Scenario: Other routes and inactive turns
- **WHEN** the menu, scores or About route is displayed
- **THEN** its header has no hint action.
- **WHEN** it is the AI's turn or a completion dialog is open
- **THEN** the player cannot request a hint.

### Requirement: Candidate selection and exhaustion
The game SHALL use the AI's candidate selection rules, current catalog, required letter and played city IDs. It SHALL start one level above the effective playing difficulty, capped at Expert, then try each higher level in order until the first success or Expert exhaustion.

#### Scenario: Eligible city on a later level
- **WHEN** a player on Easy requests a hint and the first eligible city is available on Hard
- **THEN** the game tries Medium then Hard, places the selected canonical name into the editable field and leaves the turn and history intact.

#### Scenario: No match through Expert
- **WHEN** all attempted levels return empty, including Expert (the only attempt for an Expert game)
- **THEN** the message component shows “Города на букву 'Р' исчерпаны” for Russian and the letter Р, substituting the current letter and localizing the message for English and Ukrainian.
- **AND** score, draft, history and turn are preserved; the player can still enter a city or leave the session.

#### Scenario: Catalog read fails
- **WHEN** the search encounters a technical failure
- **THEN** it preserves the draft and balance and reports a recoverable error distinct from exhaustion.

### Requirement: One purchase per player turn
On first successful delivery, the game SHALL debit the lesser of the current balance and the developer-configured cost (default 50 points). It SHALL display the actual positive debit as a red negative number using the existing gain animation's motion and timing. A zero debit SHALL produce no animation.

#### Scenario: Full, partial and zero balance
- **WHEN** a hint costing 50 is delivered at balances of 80, 30 and 0 respectively
- **THEN** the resulting balances are 30, 0 and 0, with animations “−50”, “−30” and none respectively.

#### Scenario: Restoring the current hint
- **WHEN** the player taps again during the same turn, including after clearing the field, rejected input or screen rotation
- **THEN** the same city is restored without another purchase or penalty animation. Rapid taps while searching result in at most one purchase.

### Requirement: Normal validation and identity-based reward
The game SHALL validate the submitted draft through the ordinary input and disambiguation flow. On acceptance it SHALL compare the resolved city ID to this turn's suggestion. A matching city earns zero points; any other accepted city earns its normal reward. Both count as correct moves and enter history exactly once.

#### Scenario: Same city entered differently
- **WHEN** the player confirms the suggested city, retypes it or submits an accepted alias resolving to the same ID
- **THEN** play passes to the AI with no reward or gain animation, even if the hint was free at zero balance.

#### Scenario: Player supplies a different city
- **WHEN** normal validation accepts another city ID, including one selected among ambiguous matches
- **THEN** the player receives the ordinary points and gain animation; the earlier hint debit stands.

#### Scenario: Victory threshold and record
- **WHEN** a correct move is evaluated for level victory or the player finishes the session
- **THEN** ordinary correct-move counting includes accepted hinted moves, and all score comparisons, final displays and saved records use the balance after hint debits and earned rewards.
