## Purpose

Keep city entry visually stable during validation and show when the application takes its turn.

## ADDED Requirements

### Requirement: Lock input without dimming during validation

From dispatch of a player submission until its resolution, the game SHALL block editing, clearing, confirmation and paid hints. It SHALL retain normal theme colors for the field, caption, outline, clear action and both buttons including backgrounds and icons. Ordinary press feedback is allowed.

#### Scenario: Validation is still running
- **WHEN** the player submits by button or keyboard and validation is pending
- **THEN** the controls retain their normal appearance even during slow validation
- **AND** touch, keyboard, paste and accessibility actions cannot change the draft, dispatch another move or purchase a hint
- **AND** accessibility services can determine that the actions are unavailable

#### Scenario: Rejected city
- **WHEN** validation rejects the city
- **THEN** the game shows the existing feedback and permits correction, submission and hints under normal turn rules
- **AND** no intermediate frame dims the input controls

#### Scenario: Multiple candidates
- **WHEN** resolving a submission requires cancellation of a previous choice, ranking or automatic confirmation
- **THEN** the lock and normal colors persist across internal steps
- **AND** if the player must respond to a suggested correction, normal player actions resume without dimming

### Requirement: Dim locked input during the application turn

The game SHALL dim the field and both buttons together while the accepted move awaits the application reply. The same input restrictions SHALL remain in force throughout the handoff, delay and computation.

#### Scenario: Accepted move
- **WHEN** the session enters the application turn, including after acceptance of a paid hint worth zero points
- **THEN** all three controls become visibly subdued in the current theme without any intervening unlock
- **AND** they remain subdued while the session awaits the reply, including retry of a failed reply

#### Scenario: Reply resolves
- **WHEN** the reply returns control to the player
- **THEN** normal appearance and permitted actions return together
- **AND** if a modal decision or completion intervenes its existing restrictions take precedence

### Requirement: Preserve editor continuity

Phase changes SHALL preserve the existing layout, focus, keyboard policy and required-letter behavior across game layouts and themes.

#### Scenario: Keyboard open on submission
- **WHEN** a focused editor with a visible keyboard passes through validation and the application turn
- **THEN** locking alone does not dismiss or reopen the keyboard, move the controls or replace the last player letter during the wait
- **AND** the next player turn displays its correct letter and accepts input
