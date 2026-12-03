# Portrait game typography

## Purpose

Использовать свободное место портретного игрового поля для повышения читаемости, сохраняя пропорции четырёх секций при работе с клавиатурой.

## ADDED Requirements

### Requirement: Proportional portrait sizing
The game SHALL choose the largest fitting common enlargement for the full portrait layout, using its usable text width and effective base height. It SHALL preserve relative text styles and scale the city input control with them.

#### Scenario: Space available in both dimensions
- **WHEN** the closed portrait base or confirmed portrait A can accommodate larger text
- **THEN** history names and captions, score and gain, messages, hints, input text and label grow together, with matching input height and submit button, keeping all four sections and minimum gaps within the base.

#### Scenario: Reference width limits growth
- **WHEN** more vertical space is available than the width permits
- **THEN** the active catalogue reference fits in one line in the history city style including emphasis: RU «Андорра-ла-Велья», EN «Andorra la Vella», UK «Андорра-да-Велья».

#### Scenario: User font scale or constrained layout
- **WHEN** the regular text already exceeds either limit at the user's system font scale
- **THEN** the game uses regular accessible sizing and existing wrapping or scrolling; enlargement is disabled in portrait B/C and landscape.

### Requirement: Restore valid sizing
The game SHALL persist the accepted enlargement and reuse it for compatible layout conditions, recalculating it when the base, usable width, language or text metrics change.

#### Scenario: Existing installation or changed configuration
- **WHEN** sizing is absent, invalid, or stale after reopening the game
- **THEN** the game derives a valid size from the current layout, preserving existing settings.

#### Scenario: Keyboard transition
- **WHEN** the IME animates or the game returns from B/C to its closed base
- **THEN** intermediate keyboard heights do not overwrite accepted sizing and the settled closed layout uses the scale for its effective base.
