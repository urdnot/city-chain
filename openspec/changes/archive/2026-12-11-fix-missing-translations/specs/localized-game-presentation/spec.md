## ADDED Requirements

### Requirement: English Android resource fallback

The app SHALL supply complete English interface text in unqualified Android resources and complete Russian and Ukrainian translations in their respective locale resources. The migration SHALL preserve existing wording, formatting arguments, accessibility strings, localized plural forms and game language selection. Android MissingTranslation checks SHALL remain enabled.

#### Scenario: Android falls back to unqualified resources
- **WHEN** Android resolves an application text resource without a matching localized override
- **THEN** the unqualified value is English and the default application label is City Chain.

#### Scenario: Game language differs from device language
- **WHEN** the player chooses English, Russian or Ukrainian independently of the Android locale
- **THEN** game strings and plural messages remain available offline in the selected language
- **AND** the launcher label follows Android localization with City Chain, Города and Міста respectively for English, Russian and Ukrainian.

#### Scenario: Complete translation coverage
- **WHEN** the app's translatable strings and plurals are checked across the three languages
- **THEN** each language provides all keys with compatible format arguments and its own required plural forms
- **AND** a fresh debug Lint report contains zero MissingTranslation findings without suppressions.
