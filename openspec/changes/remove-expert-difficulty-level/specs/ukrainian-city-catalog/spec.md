## MODIFIED Requirements

### Requirement: Ukrainian familiarity and difficulty
UK MUST рассчитывать familiarityRank формулой fr-v4-pplc-bonus с текущими весами и бонусом PPLC=0.5, единственным центром Киев и порогами difficulty 0.675 / 0.4585. Готовые RU/EN-ранги MUST NOT копироваться в UK.

#### Scenario: Difficulty boundaries
- **WHEN** UK-ранг равен 0.675, 0.4585, 0.288127 или меньше 0.288127
- **THEN** сложности равны 1, 2, 3 и 3 соответственно; параметры и список центров сохраняются для повторного расчёта.
