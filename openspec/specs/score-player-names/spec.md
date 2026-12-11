# score-player-names Specification

## Purpose

Define how players edit optional Unicode names, confirm their intent and read local high scores in all supported interface languages.

## Requirements

### Requirement: Primary action follows the raw draft

In the decision phase of Exit, LevelWin and FullWin the primary button SHALL immediately show the localized equivalent of «Выйти без сохранения» for a zero-length draft and «Сохранить и выйти» for every nonempty draft. An initially empty or completely cleared field SHALL allow exit without a score repository call.

#### Scenario: Type and clear

- **WHEN** a player opens any completion dialog, types a character and deletes it with Backspace or the clear action
- **THEN** the successive Russian labels are «Выйти без сохранения», «Сохранить и выйти», «Выйти без сохранения», and confirming the last action completes the existing exit flow without recording a score.

#### Scenario: Spaces express an attempt to save

- **WHEN** only spaces have been pasted
- **THEN** the save label is visible and confirmation reports an empty-looking name while leaving the dialog open.

### Requirement: Unicode name validation at confirmation

The game SHALL accept edits and pastes without applying the save-time name filter. On save it SHALL trim surrounding space separators, normalize to NFC, preserve case and allow visible characters of all scripts, digits, symbols, punctuation and emoji. Limits are 20 extended grapheme clusters, 100 Unicode code points after NFC and four combining diacritics per cluster counted after canonical decomposition.

#### Scenario: Multilingual names and emoji

- **WHEN** a qualifying result is confirmed with a valid name such as “  Анна 🌻  ”, “李明”, a Persian name with ZWNJ, or an emoji sequence with ZWJ and variation selectors
- **THEN** the full normalized name is stored once with meaningful joiners, selectors, internal spacing and case preserved, independently of the interface language.

#### Scenario: Unsafe or excessive input

- **WHEN** the name contains malformed surrogates, control characters, tabs, line breaks, bidi controls or problematic invisible characters, consists solely of invisible characters, or exceeds any limit
- **THEN** confirmation leaves the draft editable and creates no record. Joiners and variation selectors are excluded from the diacritic count.

### Requirement: Inline errors and retry

Name errors SHALL be localized in RU, EN and UK. The dialog SHALL reserve a static text area between the name/score block and the primary button. An invalid confirmation SHALL show red error text and a red field outline with accessible error semantics. Editing clears the error and the next confirmation validates the revised draft.

#### Scenario: Error categories

- **WHEN** the attempted name is visually empty, exceeds either length limit, exceeds the diacritic limit, or fails another name rule
- **THEN** the respective Russian messages are «Введите видимое имя», «Имя слишком длинное», «Слишком много диакритических знаков» and «Недопустимое имя». Showing or clearing the message preserves the button position under the same layout constraints.

#### Scenario: Correct the name in place

- **WHEN** a player edits an invalid draft and confirms a valid replacement
- **THEN** the error styling clears on edit and the normal qualification and completion flow runs on confirmation.

### Requirement: Width-bounded names

The editor SHALL be single-line with horizontal scrolling to the cursor. In both high-score layouts each name SHALL occupy one bounded line, clipped with an ellipsis on overflow, with the full stored text available to accessibility services.

#### Scenario: Wide glyphs on a narrow screen

- **WHEN** a valid wide name exceeds the available width
- **THEN** the player can edit its end and later see a single clipped name in the table while the rank and numeric score remain readable.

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
