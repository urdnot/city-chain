# english-language-rules Specification

## Purpose

Определяет английские ключи поиска, игровые буквы и связь с исходным написанием, чтобы ввод, импорт и подсветка истории использовали одинаковые правила.

## Requirements

### Requirement: English keys preserve lowercase letters and separators

Система MUST получать ключ en из a–z, пробелов и дефисов одной функцией для основного имени, алиаса и ввода. MUST применяться lower-case, удаление диакритики, ł→l, ø→o, æ→ae, œ→oe, ß→ss, ð→d, þ→th. Пробелы MUST схлопываться/обрезаться; дефисы сохраняться в едином виде, прочая пунктуация удаляться.

#### Scenario: Agreed normalization examples
- **WHEN** нормализуются Kraków, Malmö, Łódź, New York, Mexico City и St. John's
- **THEN** получаются krakow, malmo, lodz, new york, mexico city и st johns
- **AND** регистровые/NFC/NFD варианты эквивалентны, Aix-en-Provence даёт aix-en-provence

#### Scenario: Separators have consistent meaning
- **WHEN** нормализуются основной вариант, алиас и ввод с написанием New York либо New-York
- **THEN** первое даёт new york, второе new-york независимо от происхождения
- **AND** разные разделители не объявляются одинаковыми exact keys; штатный fuzzy не меняется

#### Scenario: Expanded special letters
- **WHEN** нормализуются формы с Æ/æ, Œ/œ, Ø/ø, Ł/ł, ß/ẞ, Ð/ð, Þ/þ
- **THEN** результат содержит соответствующие ae, oe, o, l, ss, d, th без зависимости от системной локали

### Requirement: Final x is skipped only for the last game letter

Последняя игровая буква en MUST быть последней буквой a–z, отличной от x; при обратном просмотре MUST пропускаться конечные x и разделители. Остальные буквы, включая y/e/q/u/z, допустимы. Ключ MUST сохранять x и разделители; первая игровая буква MUST допускать x.

#### Scenario: Examples from the supplied rules
- **WHEN** определяются последние буквы Kraków, Malmö, Łódź, New York, Halifax, Bordeaux, Mexico City, Nice, Phoenix
- **THEN** получаются w, o, z, k, a, u, y, e, i соответственно
- **AND** exact key Halifax остаётся halifax, Bordeaux остаётся bordeaux

#### Scenario: Repeated X and an X initial
- **WHEN** проверяются ABXX, XXX, foo-x и Xian
- **THEN** ABXX заканчивается b, foo-x заканчивается o, Xian начинается x и заканчивается n
- **AND** XXX полностью исключается как непригодное имя с диагностируемой причиной, а не сохраняется с пустой буквой

### Requirement: Symbol ranges refer to the original name

Найденная буква MUST сопровождаться UTF-16 диапазоном реально отображаемого имени: основного asciiname либо сохранённого допустимого алиаса. Развёртывания, диакритика и разделители MUST NOT подменять его индексом ключа или индексом другого source name.

#### Scenario: Skipped suffix and transliteration expansion
- **WHEN** вычисляется последняя буква Halifax либо имени, оканчивающегося на æ
- **THEN** диапазон выделяет исходную a в Halifax либо исходную æ для выходной e
- **AND** базовая буква и её combining marks в NFD выделяются одним исходным диапазоном

### Requirement: Invalid input is not repaired into a different city

Пустой/неигровой ключ, цифры, emoji, неподдержанные письменности/буквы и непредусмотренные controls MUST отклоняться с причиной. Допустимые пробелы/дефисы нормализуются, прочая пунктуация удаляется; остальные символы MUST NOT исчезать молча. Отсутствие пригодного имени MUST отражаться в отчёте.

#### Scenario: Unsupported characters
- **WHEN** вводятся Paris123, кириллическое имя, emoji, orphan combining mark или только пунктуация
- **THEN** ввод отклонён без принятого хода, очков и изменения истории

#### Scenario: Digits are not stripped from an imported name
- **WHEN** основной asciiname либо алиас содержит цифру, включая не-ASCII цифровой символ
- **THEN** имя исключается целиком с причиной, а не превращается в другое написание удалением цифр

### Requirement: English rules compose with the existing game protocol

Точный/нечёткий поиск, алиасы, требуемая первая буква и запрет повторного cityId MUST использовать профиль en. English-правила MUST NOT применяться к RU. Язык партии MUST сохраняться при продолжении на Expert и пересоздании экрана.

#### Scenario: English chain and alias repeat
- **WHEN** после Halifax игрок вводит допустимое имя на a, затем алиас уже сыгранного cityId
- **THEN** допустимый новый город проверяется по английскому ключу, а повтор отклоняется независимо от написания
- **AND** fuzzy-кандидаты ограничены требуемой английской первой буквой

#### Scenario: Continue and Russian isolation
- **WHEN** английская партия продолжается на Expert либо выполняются прежние русские кейсы
- **THEN** английская партия остаётся en, а RU нормализация/конечные исключения сохраняют прежний результат
