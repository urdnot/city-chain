## MODIFIED Requirements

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

### Requirement: Inline city hint with an accessible cost

The game SHALL provide exactly one hint action immediately left of the city editor, with confirmation on the right. The configured price is part of the accessible name. The top bar SHALL retain its centered title, navigation and trailing theme control. Other screens SHALL have no hint action.

#### Scenario: Input row adapts to the display
- **WHEN** the game is shown in portrait or landscape, including with the keyboard open or adaptive scaling active
- **THEN** the hint has square corners, a visible outline, the editor surface without a solid accent fill, and top and bottom edges aligned with the editor frame excluding its floating caption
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

The inline hint SHALL show only a centered yellow bulb with five rays. The bulb and base SHALL retain their original proportions, width and height at the same layout scale. The square-cornered frame SHALL match the editor surface and vertical edges. Its stroke SHALL always match the focused editor outline thickness.

#### Scenario: Restore the original silhouette
- **WHEN** the hint is displayed at the same density and layout scale as the uncompressed original
- **THEN** the bulb and base excluding the rays match the original width and height within pixel rounding, with all five rays visible and clear of the frame
- **AND** the frame, touch bounds and neighboring controls retain their positions and sizes from the compact button layout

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

## ADDED Requirements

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
