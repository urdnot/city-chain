## Purpose

Keep the city hint action and its configured point cost visible beside the city editor throughout play.

## ADDED Requirements

### Requirement: Inline city hint with a fixed cost label

The game SHALL provide exactly one hint action immediately left of the city editor, with confirmation on the right. This placement and visible label supersede the earlier icon-only header design. The top bar SHALL retain its centered title, navigation and trailing theme control. Other screens SHALL have no hint action.

#### Scenario: Input row adapts to the display
- **WHEN** the game is shown in portrait or landscape, including with the keyboard open or adaptive scaling active
- **THEN** the hint has square corners, a visible outline, the editor surface without a solid accent fill, and top and bottom edges aligned with the editor frame excluding its floating caption
- **AND** the existing bulb is centered above a single-line penalty, with compact horizontal padding and a distinct touch target of at least 48 × 48 dp
- **AND** the field takes the remaining width, with no overlap, clipped controls or inaccessible text in any supported theme or catalog

#### Scenario: Balance differs from the displayed cost
- **WHEN** the configured cost is 50 and the balance is 100, 20 or 0
- **THEN** the label remains “−50” before and after use, including when the same hint is available again
- **AND** a successful first purchase deducts 50, 20 or 0 respectively, animating only a positive deduction with its actual negative amount
- **AND** a repeated hint on the same turn or unsuccessful lookup causes no additional charge or penalty animation

#### Scenario: Configuration and accessibility
- **WHEN** a session uses a different configured cost such as 75
- **THEN** the label reads “−75” and the single accessible button announces the localized hint action and configured cost without duplicate icon or label announcements
- **AND** the button remains eligible on an actionable player turn even at zero balance

#### Scenario: Interaction and turn changes
- **WHEN** the player requests a hint
- **THEN** the existing search, editable insertion, explicit confirmation, validation, focus and keyboard behavior are preserved
- **WHEN** an operation temporarily blocks actions during the player turn, including corrected-name insertion
- **THEN** the affected controls remain unavailable to input and accessibility actions while retaining their normal colors
- **WHEN** the application takes its turn
- **THEN** the hint frame, bulb and cost dim with the editor and confirmation, returning to normal together when the turn ends
