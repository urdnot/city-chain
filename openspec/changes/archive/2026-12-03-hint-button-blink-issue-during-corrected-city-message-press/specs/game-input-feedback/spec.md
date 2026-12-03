## Purpose

Keep city entry colors stable while the player owns the turn, including when a suggested correction replaces the draft.

## ADDED Requirements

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
