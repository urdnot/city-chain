## Purpose

Present a compact, accessible bulb action beside the city editor while preserving paid hint behavior.

## ADDED Requirements

### Requirement: Centered icon-only hint with a consistent outline

The inline hint SHALL show only a centered bulb. This supersedes the former visible cost label. The bulb SHALL retain its original height and render at 80% of its previous width at the same layout scale. The square-cornered frame SHALL match the editor surface and vertical edges. Its stroke SHALL always match the focused editor outline thickness.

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
