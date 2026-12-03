## MODIFIED Requirements

### Requirement: English familiarity uses an independent editable configuration

EN MUST иметь отдельные model/centers snapshots и hashes, fr-v4-pplc-bonus, bonus0.5 и начальные границы 0.675 и 0.4585. Начальные центры MUST быть London, New York, Los Angeles, Toronto, Sydney. Изменение/пересчёт en MUST NOT менять RU-модель, показатели или имена.

#### Scenario: Initial ranking and later recalculation
- **WHEN** готовится EN-поставка или явно пересчитывается en после правки его конфига
- **THEN** rank/difficulty определяются английскими центрами и параметрами, используются три уровня 1–3
- **AND** русские строки и параметры сохраняются; совпадение EN counts с русскими целевыми counts не требуется
