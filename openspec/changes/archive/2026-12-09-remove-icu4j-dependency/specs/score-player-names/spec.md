## ADDED Requirements

### Requirement: Platform Unicode support with readable legacy scores

The app SHALL use platform Unicode support from API 24 without shipping IBM ICU4J. New input SHALL follow the existing normalization, visibility, safety and error rules using the device Unicode version. Results for complex characters MAY differ across versions.

#### Scenario: New submissions
- **WHEN** a player confirms a nickname
- **THEN** the limits are 20 platform graphemes, 100 normalized code points and four decomposed combining marks per cluster
- **AND** valid subdivision flags remain usable while malformed tags and forbidden controls are rejected.

#### Scenario: Previously saved scores
- **WHEN** either leaderboard contains a previously valid nickname exceeding the local input limits
- **THEN** reading, ranking and subsequent saves preserve the existing text and apply ordinary ranking rules without rechecking input limits
- **AND** invalid identifiers, duplicate IDs, negative scores, empty or unsafe stored names still cause an integrity error.

#### Scenario: Release packaging
- **WHEN** a release is built with minSdk 24 and minification disabled
- **THEN** the bundle contains no IBM ICU4J code or data.
