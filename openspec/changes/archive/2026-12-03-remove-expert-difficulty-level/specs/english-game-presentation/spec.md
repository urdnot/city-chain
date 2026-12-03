## MODIFIED Requirements

### Requirement: High scores and completion semantics remain shared

TOP10 MUST оставаться общим для языков с прежним порядком и действующими правилами имён. Exit/LevelWin/FullWin, пустое имя, Retry/Exit failure и Continue Hard MUST сохранять действующее поведение. Смена языка MUST NOT очищать рекорды или height cache.

#### Scenario: English completion and switch back
- **WHEN** игрок завершает английскую партию, сохраняет допустимое имя и возвращается к русскому меню
- **THEN** запись остаётся в том же TOP10, настройки/height cache не очищены, а новая русская партия использует RU
- **AND** Continue после LevelWin продолжает прежнюю en-партию на Hard
