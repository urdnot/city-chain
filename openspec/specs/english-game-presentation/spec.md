# english-game-presentation Specification

## Purpose

Определяет доступный игроку английский интерфейс и выбор языка новой партии, сохраняя существующее поведение экранов, настроек, рекордов и ограниченный объём приёмки.

## Requirements

### Requirement: English is available without Ukrainian or Spanish

После подключения RU+EN поставки production-выбор MUST содержать только ru,en в стабильном порядке без циклического перехода. Первый запуск MUST сохранять русский язык и лёгкую сложность. uk/es MUST оставаться неподготовленными и недоступными.

#### Scenario: Run stage twenty two before stage twenty one
- **WHEN** игрок открывает меню новой установки
- **THEN** отображаются Russian/RU settings по умолчанию и доступен переход к English
- **AND** Ukrainian/Spanish не появляются, выполнение этапа21 не требуется

### Requirement: Selecting English immediately controls UI and new game

Выбор en MUST немедленно менять язык UI и новой партии, сохраняться асинхронно существующим ключом language=en и переживать новый процесс. Ошибка записи MUST сохранять текущий RAM-выбор без сообщения или блокировки селектора. Изменить язык уже запущенной партии нельзя.

#### Scenario: Start before persistence finishes
- **WHEN** игрок выбирает English и сразу нажимает Start при незавершённой записи
- **THEN** создаётся en-партия с английскими данными и UI, элементы меню не исчезают
- **AND** позднее событие записи/селектора не переводит живую партию на другой язык

#### Scenario: Reopen and no session restoration
- **WHEN** en успешно сохранён и приложение запускается новым процессом
- **THEN** меню использует English, а отдельное действие продолжения открывает сохранённую партию на её исходном языке

### Requirement: English text covers complete production presentation

Все тексты трёх экранов, feedback/hints/errors, completion/failure actions и accessibility descriptions MUST иметь English resources с корректными параметрами. Исходные имена каталога и пользовательские имена MUST NOT заменяться UI-переводом. Контекст ресурсов MUST соответствовать выбранному языку, а не системной локали.

#### Scenario: English screens and messages
- **WHEN** выбран en на устройстве с иной системной локалью
- **THEN** меню, Scores, игра и диалоги используют English, включая варианты Ready/Saving/SaveFailed/Finalizing/FinalizeFailed
- **AND** параметры города/буквы/счёта, heading/LiveRegion/disabled и полные accessible labels сохраняются

### Requirement: Typography and layout preserve approved behavior

English presentation MUST сохранять Russo One и утверждённые компоненты, обеспечивая читаемые glyphs/действия. Портретная и ландшафтная IME-политики, фокус, cursor-after-hint, Back и действия диалогов MUST сохраняться. Новый язык MUST NOT менять RU-типографику.

#### Scenario: Representative translated labels with IME
- **WHEN** показываются английские игра/диалог с открытой IME в портрете и ландшафте
- **THEN** ввод и действия доступны, длинная подсказка/имя/счёт не теряют предусмотренную доступность
- **AND** English diacritic display не содержит отсутствующих glyphs; подсветка соответствует исходному диапазону

### Requirement: High scores and completion semantics remain shared

TOP10 MUST оставаться общим для языков с прежним порядком и действующими правилами имён. Exit/LevelWin/FullWin, пустое имя, Retry/Exit failure и Continue Hard MUST сохранять действующее поведение. Смена языка MUST NOT очищать рекорды или height cache.

#### Scenario: English completion and switch back
- **WHEN** игрок завершает английскую партию, сохраняет допустимое имя и возвращается к русскому меню
- **THEN** запись остаётся в том же TOP10, настройки/height cache не очищены, а новая русская партия использует RU
- **AND** Continue после LevelWin продолжает прежнюю en-партию на Hard

### Requirement: Acceptance is bounded to affected English behavior

Реализация MUST подтверждаться адресными JVM/Android-проверками, одной data qualification и коротким release smoke. Полная матрица этапов19/20, дополнительные устройства/масштабы, длительный benchmark и новая screenshot infrastructure MUST NOT запускаться без обнаруженной связанной регрессии. Любое расширение проверки MUST иметь записанную причину.

#### Scenario: Complete the stage without redundant campaigns
- **WHEN** связанные пакеты и контрольная EN-партия проходят
- **THEN** достаточно сгруппированных сборок/lint, одного RU semantic comparison и representative portrait/landscape снимков
- **AND** не выполняются повторный импорт для каждого adapter, ручная партия каждой сложности или полная проверка всех размеров; после исправления повторяется затронутый пакет

### Requirement: English title in the menu and game

При выбранном английском языке верхняя панель главного меню и обычная верхняя панель игровой сессии MUST показывать полное название «City Chain» с указанным регистром и одним пробелом независимо от системной локали. Для русского и украинского языков SHALL сохраняться «Города» и «Міста» соответственно. Компактная сводка альбомной игры заменяет название согласно game-screen-presentation.

#### Scenario: Start an English game from the menu
- **WHEN** в главном меню выбран English
- **THEN** верхняя панель показывает «City Chain» целиком
- **WHEN** игрок начинает новую игру или возвращается к обычной верхней панели после закрытия IME
- **THEN** обычная верхняя панель игры также показывает «City Chain» целиком
