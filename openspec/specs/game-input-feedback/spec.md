# game-input-feedback Specification

## Purpose

Keep city entry visually stable during validation and show when the application takes its turn.

## Applicability

Both validation and corrected-name insertion preserve normal colors while actions are locked. Dimming starts on the application turn.

## Requirements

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

### Requirement: Only the application turn dims city input

The game SHALL use subdued colors for the paid hint button, submit button and city editor only while awaiting the application move. At all other times these controls SHALL retain normal theme colors, including icon and container colors, field outline, caption, text and clear action when present. Ordinary press feedback MAY appear. Temporary action restrictions SHALL remain effective and accessible independently of colors.

#### Scenario: Player taps a suggested correction
- **WHEN** the player taps a corrected city name and the previous choice is being cancelled
- **THEN** the corrected name fills the editable field with the usual cursor, focus and keyboard behavior
- **AND** both buttons remain visibly unchanged throughout cancellation but cannot submit or buy a hint
- **AND** completion restores eligible actions without a dim frame, automatic submission or charge

#### Scenario: Manual edit or resubmission with a pending suggestion
- **WHEN** the player edits a suggested draft or submits again while a choice is pending
- **THEN** cancelling the previous choice preserves normal colors throughout
- **AND** manual editing remains possible during ordinary cancellation, while resubmission keeps input locked through validation

#### Scenario: Paid hint lookup or rejected submission
- **WHEN** a paid hint lookup or city check temporarily blocks input without handing over the turn
- **THEN** normal colors persist during processing and on return, including rejection or exhausted hints
- **AND** blocked actions remain unavailable to touch, keyboard and accessibility services, preventing duplicate moves or charges

#### Scenario: Turn changes
- **WHEN** an accepted move hands control to the application
- **THEN** the editor and both buttons dim together and remain locked throughout the reply delay, computation and any retry while the application owns the turn
- **AND** normal colors return when that turn ends, with existing modal and action restrictions preserved
