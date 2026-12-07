# Spec Delta

## MODIFIED Requirements

### Requirement: TSV integrity and variant errors

TSV MUST содержать geonameid, ru_name_id, ru_display_name, uk_display_name, review_status. Ошибка структуры MUST прерывать публикацию. Строки исключённых ID MUST пропускаться с отчётом до проверки RU-ссылок. Для остальных ID неверная ссылка MUST прерывать публикацию. Недопустимое UK-имя MUST пропускаться с причиной. При отсутствии пригодных имён MUST исключаться только UK-представление с отчётом.

#### Scenario: Invalid translation
- **WHEN** TSV содержит backtick в uk_display_name, но корректные ID и RU-текст
- **THEN** этот вариант пропускается с причиной, другие пригодные варианты того же города сохраняются.

#### Scenario: Stale source reference
- **WHEN** для города вне списка исключений ru_name_id не принадлежит geonameid или ru_display_name отличается от baseline
- **THEN** сборка завершается ошибкой до подключения каталога.

#### Scenario: Translation references an excluded city
- **WHEN** корректные строки переводов ссылаются на явно исключённый город, отсутствующий в русской базе
- **THEN** все такие строки отмечаются в отчёте и не создают город или имя
- **AND** исходный TSV сохраняется без изменений