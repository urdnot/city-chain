# portrait-game-typography Specification

## Purpose

Использовать свободное место портретного игрового поля для повышения читаемости, сохраняя пропорции четырёх секций при работе с клавиатурой.

## Applicability

Use the rotation recovery rules with settled portrait measurements. Landscape measurements cannot replace the portrait baseline.

## Requirements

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

### Requirement: Restore valid sizing
The game SHALL persist the accepted enlargement and reuse it for compatible layout conditions, recalculating it when the base, usable width, language or text metrics change.

#### Scenario: Existing installation or changed configuration
- **WHEN** sizing is absent, invalid, or stale after reopening the game
- **THEN** the game derives a valid size from the current layout, preserving existing settings.

#### Scenario: Keyboard transition
- **WHEN** the IME animates or the game returns from C to its closed base
- **THEN** intermediate keyboard heights do not overwrite accepted sizing and the settled closed layout uses the scale for its effective base.

### Requirement: Восстановление видимых размеров после поворота
Игра SHALL восстанавливать исходную высоту отображаемого текста и размеры поля ввода с допуском 1 физический пиксель при возврате из альбома в ту же портретную область. Сравнение проводится в одной партии при одинаковом содержимом, каталоге, системном шрифте и состоянии клавиатуры.

#### Scenario: Первый запуск в портрете
- **WHEN** на планшете с пустым кешем игра увеличила масштаб выше 1× при закрытой клавиатуре и пользователь поворачивает планшет в альбом и обратно
- **THEN** после стабилизации портрета высота строки названия города, ширина и высота поля ввода совпадают с исходными в пределах допуска.

#### Scenario: Возврат после подтверждения базы клавиатурой
- **WHEN** в портрете клавиатура открылась в режиме A, пользователь закрыл её, зафиксировал увеличенные размеры и выполнил тот же цикл поворота
- **THEN** размеры восстанавливаются относительно замера после закрытия клавиатуры, в том числе при пересоздании Activity.

### Requirement: Применимость портретной базы
Игра SHALL пересчитывать предварительную базу при изменении размеров портретной области с закрытой клавиатурой и восстанавливать подтверждённую базу только при совпадении её геометрии и плотности.

#### Scenario: Переходные размеры и устаревшие данные
- **WHEN** первое портретное измерение меньше окончательного, а подтверждённой базы для окончательной геометрии нет либо сохранена запись старого формата
- **THEN** итоговые размеры соответствуют свежему расчёту для окончательной области; очистка пользовательских данных не требуется.

#### Scenario: Обычное взаимодействие с клавиатурой
- **WHEN** клавиатура открывается или закрывается в прежнем окне либо пользователь временно переходит в альбом
- **THEN** переходные измерения, альбомная компоновка и режим C сохраняют принятую портретную базу; новая база может быть подтверждена завершённым открытием в портретном режиме A.
