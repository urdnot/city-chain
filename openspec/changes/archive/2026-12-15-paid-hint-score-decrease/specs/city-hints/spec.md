# Spec Delta

## MODIFIED Requirements

### Requirement: One purchase per player turn
On first successful delivery, the game SHALL debit the lesser of the balance and the configured cost (default 200), without multiplication. It SHALL independently subtract the configured reserve penalty (default 50), clamped at zero. For a positive debit, the game SHALL display the actual amount once as a red negative number rising above the input and fading according to score-gain-feedback. The score bar follows its normal balance transition.

#### Scenario: Full, partial and zero balance
- **WHEN** a hint costing 200 is delivered at balances of 800, 200, 120 and 0 respectively, with reserve 120
- **THEN** balances become 600, 0, 0 and 0, with animations −200, −200, −120 and none respectively
- **AND** reserve becomes 70 in every case, even during the search pause

#### Scenario: Restoring the current hint
- **WHEN** the player taps again during the same turn, including after clearing the field, rejected input or screen rotation
- **THEN** the same city is restored without another purchase, reserve deduction or penalty animation. Rapid taps while searching result in at most one purchase.

#### Scenario: No hint delivered
- **WHEN** search fails or no city is available
- **THEN** neither balance nor reserve incurs a penalty

#### Scenario: Restoring a party with a previous price
- **WHEN** a player resumes a saved Android party created with a previous hint price
- **THEN** the session uses the current configured price for future purchases and the accessible name, including when a saved opening still awaits its first city
- **AND** previous debits, current balance and any already purchased hint for the current turn are preserved. Restoring that hint entails no new debit or animation

### Requirement: Inline city hint with an accessible cost

The game SHALL provide exactly one hint action immediately left of the city editor, with confirmation on the right. The configured price is part of the accessible name. The top bar SHALL retain its centered title, navigation and trailing theme control. Other screens SHALL have no hint action.

#### Scenario: Input row adapts to the display
- **WHEN** the game is shown in portrait or landscape, including with the keyboard open or adaptive scaling active
- **THEN** the hint has the same corner shape as the editor and confirmation button, a visible outline, the editor surface without a solid accent fill, and top and bottom edges aligned with the editor frame excluding its floating caption
- **AND** the yellow bulb with five rays is centered without a visible price, with compact horizontal padding and a distinct touch target of at least 48 × 48 dp
- **AND** the field takes the remaining width, with no overlap, clipped controls or inaccessible text in any supported theme or catalog

#### Scenario: Balance differs from the configured cost
- **WHEN** the configured cost is 200 and the balance is 800, 20 or 0
- **THEN** the accessible name still identifies a cost of 200 before and after use, including when the same hint is available again
- **AND** a successful first purchase deducts 200, 20 or 0 respectively, animating only a positive deduction with its actual negative amount
- **AND** a repeated hint on the same turn or unsuccessful lookup causes no additional charge or penalty animation

#### Scenario: Configuration and accessibility
- **WHEN** a session uses a different configured cost such as 75
- **THEN** the single accessible button announces the localized hint action and configured cost without duplicate icon or label announcements
- **AND** the button remains eligible on an actionable player turn even at zero balance

#### Scenario: Interaction and turn changes
- **WHEN** the player requests a hint
- **THEN** the existing search, editable insertion, explicit confirmation, validation, focus and keyboard behavior are preserved
- **WHEN** an operation temporarily blocks actions during the player turn, including corrected-name insertion
- **THEN** the affected controls remain unavailable to input and accessibility actions while retaining their normal colors
- **WHEN** the application takes its turn
- **THEN** the hint frame and bulb dim with the editor and confirmation, returning to normal together when the turn ends
