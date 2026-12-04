## MODIFIED Requirements

### Requirement: Hint selection through Hard and exhaustion
The game SHALL request HINT mode at every search level, sharing AI eligibility filters for canonical candidates, the current catalog, required letter and played city IDs. Selection SHALL use familiarity alone without accessing letter weights or history or waiting for AI turn pacing. It SHALL start one level above the effective playing difficulty, capped at Hard, then try each higher level in order until the first success or Hard exhaustion.

#### Scenario: Eligible city on a later level
- **WHEN** a player on Easy requests a hint and the first eligible city is available on Hard
- **THEN** the game tries Medium then Hard, places the selected canonical name into the editable field and leaves the turn and history intact.

#### Scenario: No match through Hard
- **WHEN** all attempted levels return empty, including Hard (the only attempt for a Medium, Hard or continued game)
- **THEN** the message component shows “Города на букву 'Р' исчерпаны” for Russian and the letter Р, substituting the current letter and localizing the message for English and Ukrainian.
- **AND** score, draft, history and turn are preserved; the player can still enter a city or leave the session.

#### Scenario: Catalog read fails
- **WHEN** the search encounters a technical failure
- **THEN** it preserves the draft and balance and reports a recoverable error distinct from exhaustion.

#### Scenario: Highest available search
- **WHEN** the player requests a hint on Medium, Hard or after continuing a victory
- **THEN** the game searches Hard exactly once, including eligible cities formerly assigned to level 4

#### Scenario: Hint ignores letter distribution
- **WHEN** two eligible candidates have equal familiarity but different ending letter weights in APP_MOVE
- **THEN** they have equal selection probability in HINT
- **AND** neither requesting, reusing nor submitting a hint increments the app move letter counters.
