# top-app-bar-actions Specification

## Purpose

Define which navigation and appearance controls players can reach from the shared City Chain top app bar.

## Applicability

These rules supersede earlier screen designs that included a close action. The theme palette occupies the trailing slot.

## Requirements

### Requirement: Theme toggle occupies the trailing action slot

On Menu, Game, Scores and About, the top app bar SHALL place the theme palette in the former close button's trailing position and expose no application-exit action. The palette SHALL retain a 48 dp touch target, the current theme state and localized next-theme action description.

#### Scenario: Change theme from any route

- **WHEN** a player activates the trailing action on any of the four screens
- **THEN** the app advances the current theme once, stays on the same screen and preserves the current game state.

#### Scenario: Header on a compact screen

- **WHEN** a localized screen title is displayed in a narrow window
- **THEN** the title remains centered and fits or ellipsizes within one line, and the theme action remains visible and independently accessible.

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
