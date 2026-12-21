# Spec Delta

## MODIFIED Requirements

### Requirement: Proportional portrait sizing
The game SHALL choose the largest fitting common enlargement for the full portrait layout, using the larger of the two unwrapped reference widths, usable text width and effective base height. It SHALL preserve relative text styles and scale the city input control with them.

#### Scenario: Space available in both dimensions
- **WHEN** the closed portrait base or confirmed portrait A can accommodate larger text
- **THEN** history names and captions, score header, bar, multiplier and floating amounts, messages, hints, input text and label grow together, with matching input height and submit button, keeping the measured header, history, feedback row and input and minimum gaps within the base.

#### Scenario: Reference width limits growth
- **WHEN** more vertical space is available than the width permits
- **THEN** both reference lines fit independently without wrapping or shortening. Measure the crown and emphasized name on the first line. Measure the people icon, actual compact population of GeoNames 3041563 followed by a comma, globe and full localized country on the second. Include each line’s own gaps and rendered styles. The names remain RU «Андорра-ла-Велья», EN «Andorra la Vella» and UK «Андорра-да-Велья». The bundled population is currently 20,430, displayed as 20K.

#### Scenario: User font scale or constrained layout
- **WHEN** the regular portrait text already exceeds either limit at the user's system font scale
- **THEN** the game uses regular accessible sizing and existing wrapping or scrolling. Common enlargement is disabled in portrait C. Landscape history sizing follows game-screen-presentation.

#### Scenario: Saved scale fits only the bare name
- **WHEN** a stored scale fits the name but the complete reference exceeds the usable width
- **THEN** the game recalculates the largest valid enlargement using the same measurements as the rendered row and retains the existing height, input and cache rules

#### Scenario: A played city is wider than the reference
- **WHEN** a longer name or a wider population label exceeds the available width
- **THEN** the city may wrap and only the country may be shortened in the single caption line. The reference remains independent of the current moves

#### Scenario: Caption limits growth
- **WHEN** a candidate enlargement fits the crown and name but exceeds the usable width for the full reference caption
- **THEN** reject that candidate even if a shortened country would fit. Accept exact equality on either line when the other constraints also pass
