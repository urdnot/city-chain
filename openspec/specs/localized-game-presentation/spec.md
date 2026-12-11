# localized-game-presentation Specification

## Purpose

Задаёт единый язык интерфейса и новой игры, совместимость сохранённых настроек и проверяемую подготовку текстов и типографики без преждевременного включения переводов.

## Requirements

### Requirement: Interface and new game share one selection

Система MUST использовать один доступный язык для интерфейса и запуска новой партии. Селектор MUST показывать только полностью подключённые языки и останавливаться на краях. Результат этапа 20 MUST предлагать только русский, независимо от языка устройства.

#### Scenario: Russian-only production build
- **WHEN** приложение запущено на устройстве с английской или украинской системной локалью
- **THEN** меню и партия остаются русскими, обе стрелки единственного языка отключены
- **AND** наличие известных кодов uk/en/es не создаёт доступных пунктов

### Requirement: Selection is immediate and persistence is asynchronous

Выбор MUST немедленно обновлять состояние координатора и новую игру, пока DataStore сохраняется асинхронно. Быстрые переключения MUST записываться в корректном порядке; ошибка записи MUST сохранять актуальный RAM-выбор без сообщения на экране или возврата старого значения.

#### Scenario: Select and immediately start
- **WHEN** тестовая конфигурация имеет два подготовленных языка и игрок быстро переключает язык и нажимает Start до завершения записи
- **THEN** партия и её сообщения используют последний выбранный язык, а поздняя запись или emission не откатывают выбор
- **AND** production-поставка по-прежнему содержит только ru

#### Scenario: Write fails then menu is reopened
- **WHEN** запись языка завершилась ошибкой и пользователь вернулся в меню в том же владельце
- **THEN** используется текущий выбор координатора; новый процесс читает ранее успешно сохранённое значение

### Requirement: Saved language has a safe fallback

Значение ru и существующие ключи настроек MUST оставаться совместимыми. Отсутствующий, повреждённый, неизвестный или известный, но недоступный сохранённый язык MUST давать русский fallback интерфейса и новой игры. Само чтение MUST NOT запускать запись исправленного значения.

#### Scenario: Unavailable saved language
- **WHEN** в RU-only поставке сохранено uk, неизвестный код либо значение неверного типа
- **THEN** интерфейс и новая партия используют ru, настройки сложности и высоты читаются независимо, запись при декодировании не выполняется

### Requirement: User-facing text is localizable

Все production-тексты экранов, сообщений, диалогов, загрузки/ошибок и accessibility-описаний MUST разрешаться через локализуемые ресурсы с параметрами. Ядро MUST возвращать семантические результаты без Android-ресурсов; русские формулировки и роли доступности MUST сохраняться.

#### Scenario: Render a parameterized message
- **WHEN** выводятся требуемая буква, счёт, подсказка или причина отказа
- **THEN** параметры передаются целой локализуемой фразе без склейки русских фрагментов
- **AND** сообщение сохраняет нужные LiveRegion, heading, action label и disabled-семантику

#### Scenario: Resource refactoring of accepted screens
- **WHEN** те же состояния русских экранов и диалогов отображены после переноса текстов
- **THEN** тексты, ellipsis стран, геометрия, курсор, фокус и IME-поведение соответствуют принятому контракту

### Requirement: Font readiness is explicit

Перед объявлением языка доступным система MUST иметь проверенное покрытие его согласованного набора символов или согласованную типографику. Общая основа MUST позволять выбор семейства по языку, сохранять русский Russo One и фиксировать недостающие глифы без заявления о готовности языка.

#### Scenario: Audit the existing font
- **WHEN** проверяются украинские ґ/є/і/ї, латиница, испанские диакритические буквы и возможные апострофы
- **THEN** отчёт перечисляет проверенные code points и пропуски, включая U+02BC в текущем Russo One
- **AND** решение о его употреблении и шрифте принимается до включения соответствующего языка, без подмены русского оформления

### Requirement: Durable game contracts stay shared

Локализуемый интерфейс MUST сохранять единый TOP10, латинские имена рекордов до 12 символов, текущие настройки высоты и отсутствие сохранения сессии. Выбор языка MUST NOT создавать отдельные таблицы рекордов или восстанавливать партию новым владельцем.

#### Scenario: Update the application and restart
- **WHEN** пользователь обновил приложение с русской версии и запустил его заново
- **THEN** настройки и рекорды сохранены, показано меню без старой партии, правила имени рекорда прежние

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
