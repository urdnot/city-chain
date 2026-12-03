## MODIFIED Requirements

### Requirement: Stored rank and alias equivalence
Расчёт SHALL использовать сохранённый rank для cityId и языка без пересчёта по населению, координатам или featureCode. Все имена одного cityId/языка MUST давать одинаковую награду; режим, difficulty города, скорость ответа, серия и случайность не влияют на неё.

#### Scenario: Canonical name and alias
- **WHEN** каноническое имя и точный алиас относятся к одному cityId/языку с F=0.5
- **THEN** расчёт для обоих вариантов равен 50 во всех трёх режимах

#### Scenario: No catalog recomputation
- **WHEN** rank доступен, а население и координаты отсутствуют в доменной модели
- **THEN** награда вычисляется только из rank и не требует географических данных
