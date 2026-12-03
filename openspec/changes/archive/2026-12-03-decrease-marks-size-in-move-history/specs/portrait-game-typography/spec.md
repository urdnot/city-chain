# Spec Delta

## MODIFIED Requirements

### Requirement: Proportional portrait sizing
The game SHALL choose the largest fitting common enlargement for the full portrait layout, using the full annotated reference width, usable text width and effective base height. It SHALL preserve relative text styles and scale the city input control with them.

#### Scenario: Space available in both dimensions
- **WHEN** the closed portrait base or confirmed portrait A can accommodate larger text
- **THEN** history names and captions, score and gain, messages, hints, input text and label grow together, with matching input height and submit button, keeping all four sections and minimum gaps within the base.

#### Scenario: Reference width limits growth
- **WHEN** more vertical space is available than the width permits
- **THEN** the entire reference fits on one line at the selected enlargement, including the capital icon, the emphasized city name, the compact actual population of GeoNames 3041563, the population icon and all three gaps. The names remain RU «Андорра-ла-Велья», EN «Andorra la Vella» and UK «Андорра-да-Велья». The bundled population is currently 20,430, displayed as 20K.

#### Scenario: User font scale or constrained layout
- **WHEN** the regular text already exceeds either limit at the user's system font scale
- **THEN** the game uses regular accessible sizing and existing wrapping or scrolling; enlargement is disabled in portrait B/C and landscape.

#### Scenario: Saved scale fits only the bare name
- **WHEN** a stored scale fits the name but the complete reference exceeds the usable width
- **THEN** the game recalculates the largest valid enlargement using the same measurements as the rendered row and retains the existing height, input and cache rules

#### Scenario: A played city is wider than the reference
- **WHEN** a longer name or a wider population label exceeds the available width
- **THEN** only that row reflows and the reference remains independent of the current moves
