## MODIFIED Requirements

### Requirement: Inline city hint with an accessible cost

The game SHALL provide exactly one hint action immediately left of the city editor, with confirmation on the right. The configured price is part of the accessible name. The top bar SHALL retain its centered title, navigation and trailing theme control. Other screens SHALL have no hint action.

#### Scenario: Input row adapts to the display
- **WHEN** the game is shown in portrait or landscape, including with the keyboard open or adaptive scaling active
- **THEN** the hint has the same corner shape as the editor and confirmation button, a visible outline, the editor surface without a solid accent fill, and top and bottom edges aligned with the editor frame excluding its floating caption
- **AND** the yellow bulb with five rays is centered without a visible price, with compact horizontal padding and a distinct touch target of at least 48 × 48 dp
- **AND** the field takes the remaining width, with no overlap, clipped controls or inaccessible text in any supported theme or catalog

#### Scenario: Balance differs from the configured cost
- **WHEN** the configured cost is 50 and the balance is 100, 20 or 0
- **THEN** the accessible name still identifies a cost of 50 before and after use, including when the same hint is available again
- **AND** a successful first purchase deducts 50, 20 or 0 respectively, animating only a positive deduction with its actual negative amount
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

### Requirement: Centered icon-only hint with a consistent outline

The hint SHALL show only the centered yellow bulb with five rays at its original size and proportions for the current scale. The frame and its background SHALL match the editor surface, vertical alignment and themed corner shape. Both visible editor gaps SHALL match the scaled 8 dp confirmation gap within one pixel. Its stroke SHALL always match the focused editor outline thickness.

#### Scenario: Restore the original silhouette
- **WHEN** the hint is displayed at the same density and layout scale as the uncompressed original
- **THEN** the bulb and base excluding the rays match the original width and height within pixel rounding, with all five rays visible and clear of the frame
- **AND** both buttons and the hint touch bounds retain their compact layout positions and sizes at the same scale, with the recovered space available to the editor

#### Scenario: Focus and turn changes
- **WHEN** the editor gains or loses focus, validation runs, a correction is applied or a hint is requested
- **THEN** the outline thickness, icon geometry and alignment remain stable without transient dimming
- **WHEN** the application takes its turn
- **THEN** the frame and bulb dim with the input controls and retain their geometry until normal colors return

#### Scenario: Narrow frame and accessible action
- **WHEN** the row is displayed at the normal or adaptive scale in either orientation
- **THEN** the 40 dp visual frame is centered within a distinct target at least 48 × 48 dp, left of the editor, without overlapping neighboring actions
- **AND** assistive technology exposes one localized button with the configured cost and correct availability
- **AND** no price text or reserved label space appears inside the button for any balance or configured cost

#### Scenario: Paid hint behavior
- **WHEN** an eligible player taps the bulb or the accessible padding
- **THEN** the existing hint request runs once, retaining draft insertion, explicit confirmation, focus and keyboard behavior
- **AND** charging, repeat requests, unsuccessful searches and the separate actual deduction animation follow existing rules

#### Scenario: Switch themes during play
- **WHEN** the player selects Notebook
- **THEN** the hint border and its background use the same 3 dp rounded corners as the editor and confirmation button, with no square patches outside the outline
- **WHEN** Light or Dark is selected
- **THEN** the hint returns to square corners without changing the gaps or hit area

#### Scenario: Equal visible gaps
- **WHEN** the input row is shown in any theme, in either orientation, at normal or adaptive scale, with the keyboard open or closed
- **THEN** the distance from the right outer edge of the visible hint frame to the left editor outline equals the distance from the right editor outline to the left edge of the visible confirmation button within one physical pixel
- **AND** the editor width used to select the adaptive scale accounts for the same spacing as the rendered row
- **AND** the hint retains its centered 40 dp frame and independent touch area of at least 48 × 48 dp
