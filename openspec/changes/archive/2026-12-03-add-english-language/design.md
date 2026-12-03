# Design

## Context

Основание: proposal.md, этап22 общего плана, codex-artifacts/en_import_rules.md и последние ответы пользователя. Они заменяют прежний вариант upper-case/explicit-en-only и ссылку на более ранний last_game_letter_en.md, которого теперь нет в проекте. Согласованы asciiname как основная отображаемая запись, пригодные латинские альтернативы разных языков, lower-case с сохранением пробелов/дефисов, EN-проверка периодов для всех городов. Порядок22 →23 →21 сохраняется; uk/es не являются зависимостями. Общий план и входной документ пользователя этим изменением не редактируются.

Наблюдаемые точки расширения этапа20: GameLanguage.English уже имеет code=en; GameLanguageProfiles/GamePresentationProfiles.production содержат только ru; CityNameNormalizer/CityLetterRules и engine принимают профиль; language views/metadata format2 уже реализованы. GameStrings использует scoped locale, поэтому нужны values-en, а не новая система перевода. SettingsPreferences учитывает runtime availability. verifyCatalogAsset пока допускает только ru — его декларацию надо согласованно расширить до ru,en.

Importer пока фильтрует только код профиля, не сохраняет name/asciiname в SourceCity и использует общий preferred/short/ID порядок. Для EN нужны явно отдельные admission/canonical/ID policies, без изменения RU ветки. Глобальный nameId — PRIMARY KEY, поэтому основной source record и копирование альтернатив в разные игровые языки требуют отдельных ID. CountryImport уже принимает язык. Общий union country codes сейчас передаётся обоим импортам стран; его надо заменить языковыми target sets для сохранения RU countries.

Текущая поставка multilanguage-foundation-ru-v1, SHA533ec948352a0bfe4b1e090341a556bfdbe5bbd104102123d75f10276469d9f0: RU33401 cities/34428 names/1027 aliases/244 countries. Подробнее — source-coverage.md в зеркале stage_22.

## Goals / Non-Goals

**Goals:** реальные en-правила/данные/UI; совпадение ключей импорта и runtime; неизменная RU-выборка; один согласованный release; ограниченная доказательная проверка.

**Non-Goals:** прямой name вместо asciiname, авто-транслитерация других письменностей, включение служебных ссылок/кодов как игровых имён, подключение uk/es, настройка баланса по партиям, изменение общих score/AI/IME/выхода, новая архитектура хранения или полная повторная приёмка. Generated nameId — только техническая идентичность реального source record, не выдуманное название.

## Decisions

### 1. Английская нормализация и отображаемые диапазоны

Ввести один English profile, normalization/letter rules version `english-stage22-v1`. Для asciiname, альтернатив и пользовательского ввода используется одна функция: Locale.ROOT lower-case; каноническое разложение латинских букв/удаление их combining marks; ł→l, ø→o, æ→ae, œ→oe, ß→ss, ð→d, þ→th с регистровыми вариантами. Сканировать исходные сегменты с UTF-16 origin map. Отдельной общей transliteration library не требуется.

Разрешённые пробелы сводить к ASCII space, последовательности схлопывать, края обрезать. Дефисы/Unicode dash punctuation сводить к '-', пробелы вокруг дефиса убирать. Остальную пунктуацию удалять, включая straight/curly/modifier apostrophes и ASCII grave accent, используемый в GeoNames как апостроф. Ключ содержит только a–z, space и '-': New York→new york, New-York→new-york, Aix-en-Provence→aix-en-provence, St. John's→st johns. Пробел и дефис не эквивалентны: new york/new-york/newyork — разные exact keys, существующий fuzzy работает без новой логики. Нельзя нормализовать основной вариант иначе, чем ввод/алиас.

Цифры, emoji, непредусмотренные controls/formatting, orphan combining marks, другие письменности и не сводимые этими правилами латинские буквы отклонять, не удалять молча. По read-only проверке все70015 asciiname непусты и имеют ASCII letters, но встречаются Al Qusais 1, 28 May и другие цифры. Поэтому «включить минимум asciiname» — обязательная попытка для каждого source city, а не разрешение нарушать алфавит. Непригодные строки/города фиксируются отдельно; строгая гарантия70015 допущенных городов не заявляется.

DisplayName основного варианта — сам asciiname, не исходный name; последний хранить в отчёте. DisplayName допустимого альтернативного имени сохраняется. Обе формы самостоятельно воспроизводят свой ключ той же runtime-функцией, проблема range между кириллицей name и латиницей asciiname устранена. Для æ→ae обе буквы ссылаются на исходную æ; NFD mark включён в range базовой буквы.

Первый игровой символ — первая a–z, включая x. Последний — последняя a–z, отличная от x: при обратном просмотре пропускать и конечные x, и разделители. Halifax→halifax/a, Bordeaux→bordeaux/u, Phoenix→phoenix/i, foo-x→foo-x/o. XXX нормализуется в xxx, но не имеет игровой буквы и полностью исключается с причиной. Ключ не теряет x; range вычисляется по реально отображаемому имени, не по готовому ключу.

### 2. Основной asciiname и латинские альтернативы

Для каждого source city сначала рассмотреть asciiname, затем связанные альтернативные имена в исходном порядке. Английская игровая выборка принимает пригодные латинские формы разных языков и непомеченные имена. В city_names.language ставится en как язык правил игры, а исходный isolanguage сохраняется в provenance; это не активирует uk/es интерфейсы. Служебные link/URL, почтовые/аэропортовые коды и другие неязыковые значения не импортируются как названия; список исключённых типов документируется. Другие письменности полностью исключать с причиной, отдельная транслитерация вне объёма.

Для EN historic исключён всегда, colloquial разрешён только PPLC/PPLA. На фиксированную EN name-as-of дату2026-11-12 проверять периоды у всех feature codes: exclude expired, future, invalid/reversed dates/flags. Год/месяц — inclusive boundaries, открытая граница допустима, пустые from/to означают отсутствие ограничения. Ас-of, policy version и исключения записываются. Это отдельная EN admission policy; RU по-прежнему игнорирует периоды PPLC/PPLA и отбрасывает датированные non-priority. Country policy не расширяется на все языки: переводы стран по-прежнему из явно en с существующим countryCode/«—» fallback.

Canonical выбирается среди уже пригодных альтернатив en с isPreferredName=1 по минимальной оригинальной source line; isShort и числовой ID не переупорядочивают кандидатов. Если такого кандидата нет, canonical — пригодный основной asciiname. При непригодном основном и отсутствии preferred-en, но наличии иных допустимых имён, первый из них по source line служит аварийным canonical с явной причиной в отчёте; только при отсутствии всех пригодных имён исключается город. Это граничное дополнение сохраняет имеющиеся допустимые имена вместо создания непригодного canonical.

Дедупликация — по normalizedKey внутри cityId/en после определения победившего canonical key. Если key совпадает с основной записью, сохраняется она и получает canonical flag; иначе сохраняется первая подходящая альтернативная запись по source line. Остальные source records отмечаются merged с ссылкой на retained ID; принадлежность preferred-en winner не теряется в отчёте. Совпадение key у другого cityId остаётся штатной неоднозначностью с rank-приоритетом.

ID policy (schema2 не меняется): B=1000000000000; EN main nameId=B+cityId, EN alternate nameId=2B+alternateNameId. Все source IDs предварительно проверяются как положительные <B; исходные RU IDs не меняются. Диапазоны не пересекаются и остаются ниже2^53; коллизия/выход за границы — ошибка до публикации, без перенумерации. Полный en-name-provenance.tsv связывает nameId, cityId, source kind/id/line/language/display, retained ID и решение. Таким образом одна альтернатива может участвовать в разных языках без нарушения глобального PK. Новая EN import policy version покрывает admission/canonical/ID правила; producer/validator/priority audit должны распознавать её, а не обходить проверку версии.

Streaming router должен учитывать admission policy, а не только равенство raw isolanguage коду view. EN получает связанные city records разных языков, RU — прежние ru records; country collector EN получает только en переводы countryInfo objects. Использовать множество source cityIds для ранней фильтрации, original source line и bounded temp streams; не загружать весь alternateNames dump в память и не сканировать его заново для каждого адаптера. Расширение routing/ID/policy проверяется общей маленькой fixture, не новым многократным импортом.

В одном source pass считать raw en presence отдельно от принятого EN game view, принятого основного asciiname, preferred-en canonical, основного fallback и полностью исключённых городов. Исторические47637 «без en» остаются исходным фактом, но больше не означают отсутствие города в игре; старые47777/140 считались прежними flags/period filters и не являются targets новой политики. Full missing-en TSV и исключения сохранить с hashes/строками, не перечитывая весь источник для каждого adapter.

### 3. Начальная модель EN

Отдельные файлы en model/centers и, при необходимости, en overrides рядом с утилитой; пути в language-profiles.properties. RU-файлы/байты не менять. Копировать параметры fr-v4-pplc-bonus, bonus0.5 и пороги easy≥0.675, medium≥0.4585, hard≥0.288127, иначе4. Это явно согласованная стартовая настройка, без требования получить русское распределение городов или заново подбирать границы.

Начальные центры из локального cities5000 (редактируемый TSV):

| id | name | latitude | longitude |
|---|---|---:|---:|
|2643743|London|51.50853|-0.12574|
|5128581|New York|40.71427|-74.00597|
|5368361|Los Angeles|34.05223|-118.24368|
|6167865|Toronto|43.65333|-79.38389|
|2147714|Sydney|-33.86785|151.20732|

Каждая строка имеет language=en; snapshots/hash/algorithm version входят в descriptor. Country as-of зафиксировать2026-11-12, как у текущего локального снимка, без подстановки часов компьютера. Утилита пересчёта en должна сохранять RU; повторять отдельную большую кампанию перерасчёта без изменённой модели не требуется.

### 4. Один RU+EN каталог и атомарное подключение

Один full build выбранных ru,en во временную новую папку; города — union, имена/показатели — отдельные языки. Использовать текущие RU configs/as-of и тот же source snapshot. Country target codes и report coverage вычислять по допущенным городам соответствующего языка, чтобы EN-only страна не добавляла новые RU translations.

До подключения сравнить с текущим asset: все RU city_names, RU country_names и исходные cities для RU cityIds должны совпасть по полным значениям; сохранить33401/34428/1027/244 и375/2674/9956/20396. Глобальные cities/country codes могут увеличиться из-за EN-only данных; не проверять ошибочно равенство глобального union старому RU count. При ненулевом RU diff не подключать и не «обновлять baseline» автоматически.

Сохранить file=cities-ru.sqlite, schema2/format2; новый catalog_version, generator provenance, source/config hashes и descriptors. Зарегистрировать real English profile в общем registry для Android/producer/JDBC и согласовать build language guard, presentation registry и manifest с [ru,en]. Удалённые страны/города вручную ради красивого отчёта не восстанавливать. Неполное PPLC/PPLA покрытие допустимо только с явными причинами, не маскируется source fallback.

### 5. UI и настройки без нового дизайна

Подготовить полный values-en для текущих production string keys и accessibility/actions; сохранить форматные параметры, не переводить данные каталога и пользовательские рекорды ресурсами. Базовый glossary: Cities, Start, Scores, Easy/Medium/Hard/Expert, Russian/English, Enter name, Save and exit, Cancel, Continue, Retry, Exit. Подсказки/статусы/ошибки и все фазы completion также переводятся; игровые сообщения остаются semantic types.

Начальный язык нового владельца остаётся ru; ручной выбор en немедленно меняет язык интерфейса/новой партии и сохраняет существующий key language=en. Locale устройства не выбирает язык партии. Selector bounded ru↔en; uk/es не появляются. Живая сессия закрепляет язык при rotation/Continue Expert; TOP10 общий, имя по прежним Latin≤12 правилам, процесс не восстанавливает партию.

English presentation использует Russo One без изменения RU. Уже подтверждены printable ASCII/часть Latin; сделать один аудит реально используемых английских glyphs, включая диакритику и специальные буквы в display data. Для отсутствующих glyphs проверить штатный system fallback; нельзя объявлять готовность при tofu или молча заменить шрифт RU. Редизайн и матрица всех размеров не нужны. Обновление только en labels не должно менять геометрию IME; клавиатуру пользователь может переключить сам, настройки телефона автоматически не менять.

### 6. Бюджет проверок и порядок выполнения

План проверки состоит из четырёх пакетов, выполняемых по одному разу после завершения соответствующих изменений:

1. **JVM contract pack:** parameterized English normalization/ranges/x/separators + короткая chain fixture и existing RU regression. Одна mixed TSV fixture покрывает asciiname без en, латинский foreign alias и исключение non-Latin/link, file-order preferred выбор, main duplicate, ID namespaces, EN periods для PPLC/non-priority и country isolation. Не создавать отдельный suite для каждого языка/фильтра. Readiness expectations обновить до [ru,en]/uk, сохранив отрицательные cases.
2. **Одна data qualification:** один RU+EN full build, его встроенная integrity/validation/rank recomputation, отчёт source coverage и RU semantic comparison. Полный TSV импорт/пересчёт не запускать в каждом unit test и повторно для каждого adapter. По одной выбранной fixture достаточно для оставшихся границ Android/JDBC; существующие foundation cancellation/close/hash tests не дублировать.
3. **Один grouped Android run на доступном API24 эмуляторе:** actual EN view start/lookup/AI + language setting/reopen и resource/selector/dialog presentation. Проверить representative RU first-start и EN late/immediate Start без повтора всей матрицы settings failure/IME/cursor/history.
4. **Один контрольный release smoke:** English menu→game→Scores, exact move, one typo/hint with separate confirmation, countries, exit/save/return, restart retains en but no session; Continue Expert через маленькую deterministic fixture, если реальная короткая партия не доходит до сдачи. На том же AVD по одному portrait/landscape состоянию с IME и диалогом/long label; фиксировать только затронутые снимки, без screenshot framework/golden suite. Один быстрый RU start/switch-back контроль.

Сгруппировать final release build/lint и связанные module tests; не собирать APK после каждого текста. Standalone benchmark: tests/compile или --help, не полный замер80 городов. Не повторять stage19/20, physical-phone matrix, разные API/font scales/densities, all-difficulties manual games, stress loops и performance/heap кампанию без обнаруженной регрессии. Повторять только упавший/затронутый пакет после исправления; при новом реальном дефекте расширять проверку обоснованно и записывать причину.

## Risks / Trade-offs

- Основной asciiname расширяет покрытие, но не гарантирует допустимость цифр/всех исходников → проверка и отчёт исключений вместо удаления произвольных символов или выдумывания имён.
- Source languages и игровой en различаются → явная policy/provenance и блокировка link/служебных значений; остальные языки интерфейса не включаются.
- Пробелы/дефисы сохраняются → единый формат main/alias/input, без ошибочного обещания exact-равенства new york/new-york/newyork.
- Конечный x и разделители не являются последней буквой → один golden набор Halifax/Bordeaux/Phoenix/XXX/foo-x; ключ остаётся полным.
- Развёртывания ae/oe/ss/th и Unicode marks ломают индекс по ключу → origin map; основной display берётся из asciiname.
- File-order winner зависит от snapshot → hashes и original line; canonical определяется до дедупликации, provenance хранит merge.
- Список пяти центров не идеален → самостоятельные EN configs и существующий selective recalculate; баланс не «улучшать» в этом этапе.
- Полный union увеличивает глобальные counts/размер → проверять per-language descriptors, RU view equality и lazy loading, без заранее придуманного SLA.
- EN-only country codes меняют общий набор → scoped country targets и маленькая fixture; не менять RU страны ради расширенного union.

## Migration Plan

Сохранить принятую RU-пару и пользовательские данные; подготовить новые rules/configs/resources и отдельный candidate package. После built-in validation и нулевого RU diff совместно активировать manifest/asset, registries и build guard. Установка поверх существующего приложения без clear/uninstall. en сохраняется существующим ключом; старые RU views завершаются по действующему lifetime contract. Откат — согласованная предыдущая RU-only сборка/декларация с её каталогом, а не одиночная подмена DB при включённом selector en. Никаких пользовательских миграций или новых ключей партии.

## Open Questions

Блокирующих вопросов после ответов нет. Исправленный §6.5 входного файла согласован со спецификацией: a–z, пробелы и дефисы. По явному решению пользователя любое основное или альтернативное название с цифрами исключается целиком, без удаления цифр; город остаётся при наличии другого пригодного имени, иначе исключается из EN с причиной. «Последний символ» означает последнюю допустимую букву с пропуском разделителей/x; canonical unique относится к cityId/language. Инпут пользователя не исправляется на диске. Проверка цифровых имён включается в существующую маленькую fixture, без дополнительных полных импортов или тестовых прогонов.
