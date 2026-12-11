## ADDED Requirements

### Requirement: Stable input placement after rotation

The game SHALL place the input row directly at the position for the destination orientation once its viewport, insets and content geometry are established. Rotation alone SHALL NOT initiate a subsequent animated relocation or a visible delayed automatic scroll.

#### Scenario: Rotate with keyboard hidden
- **WHEN** a player rotates between portrait and landscape with the keyboard hidden, including a return to a portrait window with a matching saved baseline
- **THEN** the field, hint and confirmation controls appear together at the destination position without sliding from an intermediate position after the window settles

#### Scenario: Rotate with keyboard visible
- **WHEN** a player rotates with the input focused and the keyboard remains visible in a destination viewport requiring scrolling
- **THEN** the row is revealed at the intended initial scroll position without a second jump after layout settles, and manual scrolling remains available

#### Scenario: Keyboard is opened after rotation
- **WHEN** the player opens or closes the keyboard after rotation has finished
- **THEN** the normal keyboard placement and scrolling rules still apply
