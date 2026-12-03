## MODIFIED Requirements

### Requirement: Retain existing simple row checks

Фаза чтения SHALL сохранять положительные nameId/cityId, соответствие языка, isCanonical из0/1, difficulty из1–3, непустой по NULL конечный familiarityRank в[0,1]. Отмена и ошибки чтения SHALL сохранять прежнее поведение. Семантические проверки названия MUST не возвращаться в эту фазу под видом простых проверок.

#### Scenario: Invalid scalar fields
- **WHEN** прочитанная строка нарушает одну из оставленных простых проверок
- **THEN** подготовка завершается ошибкой без публикации частичного runtime

#### Scenario: Cancellation during row reading
- **WHEN** чтение строк отменено
- **THEN** операция не публикует snapshot и освобождает свои ресурсы по прежним правилам
