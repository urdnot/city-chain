## MODIFIED Requirements

### Requirement: Centered icon-only hint with a consistent outline

The inline hint SHALL show only a centered bulb at its original aspect ratio and full natural width, retaining its current height at the same layout scale. The square-cornered frame SHALL match the editor surface and vertical edges. Its stroke SHALL always match the focused editor outline thickness.

#### Scenario: Restore the original silhouette
- **WHEN** the hint is displayed at the same density and layout scale as the uncompressed original
- **THEN** the bulb matches the original width and height within pixel rounding, without clipping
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
