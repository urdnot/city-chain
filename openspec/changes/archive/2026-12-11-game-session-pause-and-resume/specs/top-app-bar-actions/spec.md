## MODIFIED Requirements

### Requirement: Back navigation and game completion

During active play the game SHALL retain the existing Back and navigation-arrow behavior, including IME dismissal, completion confirmation, optional score saving and returning to the main menu. From the paused game, Back or the navigation arrow SHALL return directly to Menu retaining the checkpoint. System Back on the main menu SHALL be delegated to Android.

#### Scenario: Return from the game

- **WHEN** a player uses the game arrow and confirms the completion dialog
- **THEN** the game applies the selected save or skip action and returns to Menu in the current task.

#### Scenario: Navigate back from informational screens

- **WHEN** a player uses the arrow or system Back from Scores or About with the keyboard hidden and no modal dialog open
- **THEN** the app returns to Menu in the current task.

#### Scenario: Achievements action and modal Back
- **WHEN** any Achievements page is open
- **THEN** the clear action SHALL appear immediately left of the palette and only on this route
- **AND** Back during confirmation dismisses the prompt and keeps the selected page.
