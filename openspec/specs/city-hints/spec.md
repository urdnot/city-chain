# city-hints Specification

## Purpose

Let a player request an eligible city during their turn, see its cost in points and confirm or edit the suggestion before playing.

## Requirements

### Requirement: Game-only hint control
The game SHALL offer a compact rectangular icon-only bulb immediately left of the city editor. It SHALL use the themed yellow bulb with five rays, a localized accessible action name including the configured cost, and a distinct touch target of at least 48 × 48 dp. Eligibility SHALL depend on an actionable player turn and be independent of score.

#### Scenario: Available during input
- **WHEN** a player can enter a city, including with the keyboard open or a zero balance
- **THEN** the bulb is reachable, the title stays centered, and the theme toggle remains the trailing action.

#### Scenario: Other routes and inactive turns
- **WHEN** the menu, scores or About route is displayed
- **THEN** its header has no hint action.
- **WHEN** it is the AI's turn or a completion dialog is open
- **THEN** the player cannot request a hint.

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

### Requirement: Hint selection through Hard and exhaustion
The game SHALL request HINT mode at every search level, sharing AI eligibility filters for canonical candidates, the current catalog, required letter and played city IDs. Selection SHALL use familiarity alone without accessing letter weights or history or waiting for AI turn pacing. It SHALL start one level above the effective playing difficulty, capped at Hard, then try each higher level in order until the first success or Hard exhaustion.

#### Scenario: Eligible city on a later level
- **WHEN** a player on Easy requests a hint and the first eligible city is available on Hard
- **THEN** the game tries Medium then Hard, places the selected canonical name into the editable field and leaves the turn and history intact.

#### Scenario: No match through Hard
- **WHEN** all attempted levels return empty, including Hard (the only attempt for a Medium, Hard or continued game)
- **THEN** the message component shows “Города на букву 'Р' исчерпаны” for Russian and the letter Р, substituting the current letter and localizing the message for English and Ukrainian.
- **AND** score, draft, history and turn are preserved; the player can still enter a city or leave the session.

#### Scenario: Catalog read fails
- **WHEN** the search encounters a technical failure
- **THEN** it preserves the draft and balance and reports a recoverable error distinct from exhaustion.

#### Scenario: Highest available search
- **WHEN** the player requests a hint on Medium, Hard or after continuing a victory
- **THEN** the game searches Hard exactly once, including eligible cities formerly assigned to level 4

#### Scenario: Hint ignores letter distribution
- **WHEN** two eligible candidates have equal familiarity but different ending letter weights in APP_MOVE
- **THEN** they have equal selection probability in HINT
- **AND** neither requesting, reusing nor submitting a hint increments the app move letter counters.

### Requirement: Themed yellow hint bulb and five rays

The hint icon SHALL fill only the glass with solid yellow. The outline, base and exactly five short straight rays SHALL share the theme foreground color. The rays MUST have rounded ends and visible gaps from the glass. The surrounding background MUST remain transparent.

#### Scenario: Symmetric rays
- **WHEN** the hint is visible
- **THEN** one ray points up, two point diagonally up and two point horizontally outward, mirrored about the bulb's vertical axis

#### Scenario: Theme changes while playing
- **WHEN** the active theme changes
- **THEN** the glass and strokes update together, using #FFD54F and #000000 in Light, #FFE082 and #FFFFFF in Dark, and #FFDA66 and #173E68 in Notebook
- **AND** the button keeps one localized accessible action without separate announcements for the artwork

#### Scenario: Stable appearance during input
- **WHEN** input is temporarily locked for validation, correction or hint lookup
- **THEN** both colors remain at normal opacity
- **WHEN** the game awaits the app reply
- **THEN** the complete icon dims once to 38% opacity alongside the input controls and returns to normal when waiting ends
