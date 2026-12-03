# Design

## Context

См. proposal.md о мотивации и подтверждённых решениях. Активный catalog_version english-separators-v3: RU33401 города/34428 имени, EN31717/97734. RU storage пока russian-stage2-v1, runtime russian-separators-v3; EN storage/runtime english-separators-v3. Формат schema2/format2, страны локализованы отдельно. Baseline DB SHA256:749bd0c0419da36bf7b871576cdbab559fe08934b886d2d19900e02ab8c27d34.

Importer сейчас допускает все типы. Его overrides исправляют существующий alternateNameId и не добавляют отсутствующее имя: require(seenOverrides == overrides.keys) делает TSV с geonameid несовместимым с этим механизмом. Canonical выбирается preferred DESC, short ASC, ID ASC; нормализованные дубликаты объединяются внутри города. MultilanguageCatalogTool имеет EN-only build и replaceEnglish, но не симметричную замену RU. Общие city attributes и ranking разделены между cities и city_names.

Прямой scan текущих локальных источников: в ручном файле2760 уникальных IDs, все присутствуют в cities5000, asciiname совпадает, все типы разрешены. У22 IDs есть raw ru записи, у2738 нет. Одно имя содержит U+0060. Прежний отчёт выгрузки относится к более длинному списку до пользовательских фильтраций; его исторические counts не считать текущим источником истины. Ручные переводы ранее включали черновую транслитерацию, лингвистическая экспертиза не входит в изменение.

## Goals / Non-Goals

**Goals:** воспроизводимое применение обеих новых политик RU, полная отчётность по ручным строкам, независимая замена RU с нулевым diff EN, одинаковая нормализация ввода и импорта.

**Non-Goals:** исправление содержания russian_name, новые фильтры населения/Roman для всего RU, расширение EN-пунктуации, изменение модели или UI, универсальный editor базы.

## Decisions

### 1. Существующий RU-профиль и пропуск непригодных вариантов

Использовать реализованный russian-separators-v3, не вводить russian-apostrophe-v3 и не менять parser/normalizer/letter rules/registry. Разрешены русские буквы А–Я/а–я/Ё/ё, поддерживаемые существующим parser пробелы, дефисы U+002D/U+2010/U+2011 и апострофы U+0027/U+2019/U+02BC. Прежние NFC/NFD правила русских букв сохраняются; «кириллица» здесь не расширяется на украинский, сербский и другие алфавиты. Ввод и импорт используют один профиль. EN сохраняет english-separators-v3 и свою семантику.

В любом RU источнике неподдерживаемый символ исключает вариант целиком: backtick, цифра, латинская буква, скобка и прочая недопустимая пунктуация не удаляются и не исправляются автоматически. Использовать существующую нормализацию/parseName как проверку, а не новый расходящийся regexp. Нормализатор не меняется; importer записывает source/row/cityId/display, причину и при наличии код/позицию символа. Отсутствие букв или игровой буквы также исключает непригодный кандидат с отдельной причиной. Этот content rejection не останавливает импорт, независимо от того, пришло имя из GeoNames или TSV. Другие пригодные имена города рассматриваются; если их не осталось, RU город не включается с причиной no_usable_ru_names. EN того же cityId не затрагивается.

Для принятых имён сохраняются displayName и UTF-16 ranges. Текущая очистка ключа остаётся обязательной: удалить крайние дефисы/апострофы, схлопнуть соседние повторы каждого вида отдельно, сохранить порядок смешанных разделителей. RU v1/v2 storage-профили проверяют старые ключи без подмены семантики; текущий lookup единственный, synthetic profiles остаются явными. Никаких новых core тестов/реализации backtick не требуется; небольшие importer fixtures проверят использование готового профиля. Альтернатива автоматической замены плохих символов отклонена последним уточнением пользователя.

### 2. Первичный RU feature filter и версионирование политики

Сначала структурно прочитать ID/тип, затем применить whitelist до семантического допуска имён/модели. Писать причину cities.unsupported_ru_feature_code с source ID/line/featureCode. PPLC/PPLA привилегии дат/colloquial не распространяются автоматически на PPLA2–5 или PPLCD.

Для новой RU поставки ввести import_policy_version ru-feature-manual-v2, optional проверяемые metadata language.ru.feature_policy_version=allowed-feature-codes-v1 и language.ru.allowed_feature_codes с точным списком. Новая политика обязана их записывать; валидатор проверяет пару и RU join. Прежние известные RU политики/каталоги читаются по прежнему контракту; новый whitelist нельзя ретроактивно навязать legacy с PPLX. Пересборка с текущим versioned RU профилем включает новую политику; legacy unversioned CLI и старые profile fixtures не получают ложную маркировку новой политики. EN dispatch/policies и synthetic profiles не менять. Repack/recalculate сохраняют действующие метаданные без автоматического повышения версии.

Во время apply создать codex-artifacts/ru_import_rules.md с whitelist первым правилом, текущими GeoNames правилами, допустимыми символами/причинами пропуска и ссылкой на уже актуальный apostrophe_normalization_rules.md (separator profiles v3 обоих языков). Обновить README импортера, не переписывать неизменные core правила или исторические OpenSpec changes.

### 3. TSV — дополнительный источник, не override alternateNameId

Добавить optional ru.supplementalNames в versioned profile config, production значение — codex-artifacts/ru-catalog-correction-missed-populated-cities.tsv. Существующие ru.overrides остаются отдельными. TSV читается строго UTF-8 (разрешён BOM перед header), header geonameid/asciiname/russian_name, без изменения russian_name. Ошибки структуры/кодировки, повторные или неизвестные IDs, несовпадающий asciiname, коллизии IDs — диагностический отказ до публикации. Запись запрещённого типа не может обойти whitelist и остаётся ошибкой согласованности ручного списка. Непригодное содержимое имени пропускается по правилу §1 с отчётным решением, не как структурная ошибка. Требуется отчёт по всем строкам, а покрытие RU именами — по всем допущенным непустым наборам кандидатов; не требовать включения заведомо пропущенного имени/города. Не пересоздавать список по текущему EN/RU diff и не фильтровать его повторно по населению.

Ручные строки — самостоятельные именованные кандидаты без GeoNames historic/date flags. Ограничения историчности/дат прежним образом применяются к реальным записям GeoNames; не превращать отброшенную historic запись в разрешённый alias. Порядок: допустимые GeoNames candidates по прежнему компаратору, затем manual candidate. При непустой первой группе canonical из неё, иначе manual. Дедупликация общего списка по key; при равенстве с GeoNames остаётся его representative, provenance фиксирует merged manual. Имя из TSV сохраняется буквально, если создаётся отдельная строка. Отдельный cityId не объединяется из-за одинакового имени.

Manual nameId = 3_000_000_000_000 + geonameid, стабилен при сортировке/перестановке TSV. Проверять положительные/bounded source IDs, уникальность итоговых IDs и отсутствие пересечения с настоящими alternateNameId и EN namespaces 10^12/2*10^12; при коллизии отказ, не перенумерация. Для legacy GeoNames nameIds сохраняется прежняя схема. Добавлять поля provenance sourceKind=manual_supplement, file hash, row, cityId, display/key, final retained nameId и decision canonical/alias/merged/skipped с причиной (для invalid имени key/retainedId пусты). Сумма решений должна равняться числу строк TSV; отсечённые GeoNames варианты также имеют причины. Записать в metadata manual_names_policy_version=ru-supplemental-geonameid-v1 и отдельный source_supplemental_names_sha256 под language.ru, не заменяя source_overrides_sha256. Сохранить копию TSV в build reports. Для Олтинко`л (601417) фиксируется skipped/unsupported character U+0060; форму не исправлять, RU запись появится только при другом пригодном кандидате.

### 4. RU-only build и replace-russian

Выполнить один полный RU-only build по новым правилам из прежних GeoNames и текущего TSV; версия промежуточного пакета ru-feature-manual-source-v1. Добавить узкую команду replace-russian --input baseline --russian-input ru-only-db --catalog-version ru-feature-manual-names-v1 --output-dir new-dir. Использовать существующий паттерн replaceEnglish/atomic publish; при небольшом общем helper сохранить совместимость команды replace-english и её тесты, не развивать общий merge API.

Проверить baseline ru,en format2 english-separators-v3 и RU-only russian-separators-v3 package; модели/центры, исходные GeoNames SHA и даты совпадают с baseline. RU import/manual/feature policy изменяются, а current profile уже реализован; RU disk переходит с v1 на separators-v3. EN31717/97734 сохраняется полностью из baseline, без повторного импорта. В копии baseline транзакционно заменить только RU city_names/country_names; общие cities проверить по всем колонкам, новые добавить, orphan cities удалить только без имён всех языков. Сохранить всю language.en metadata/counts/configs, обновить RU descriptor/optional policy metadata/counts, top-level primary RU provenance и manifest честно под новую RU-поставку. Зафиксировать parent baseline/hash и RU-input/hash. Шаблон EN replacement ранее сохранял top-level RU provenance: для замены RU его нельзя слепо копировать.

Валидировать schema/indexes/FK, профильные keys/letters/ranges, unique canonical/key per city, counts и model recomputation. Опубликовать новый output только после успеха; входы read-only. EN city_names/country_names/cities для всех EN IDs и вся EN metadata сравниваются двусторонне, нулевой diff обязателен. Для оставшихся RU cityIds rank/difficulty должны совпасть с baseline; новые города рассчитываются прежней RU-моделью без ручного назначения сложности. RU country_names пересобрать тем же алгоритмом/датой по новому целевому набору стран; изменения состава стран показать.

### 5. Адресная проверка и отчёт

Маленькие importer fixtures: все разрешённые/запрещённые типы, supplemental-only/GeoNames priority/merged, разные символы вне допустимого набора (backtick/Latin/цифры/скобки), пропуск одного варианта с другим пригодным и пропуск RU города без пригодных имён, source decisions/count reconciliation, stable IDs/snapshots. Раздельно проверить fatal structural input errors. Несколько примеров прежней separator cleanup и display/range подтверждают готовый профиль; полный core/profile/search-engine пакет повторно не нужен. Маленькая композиция проверяет EN preservation, RU-only additions/deletions, конфликт/rollback и legacy validation; прежний EN replacement test повторяется только если затронут helper.

Полный import один раз после fixture tests. Подробный diff объясняет отдельно whitelist removals, source reimport под уже реализованным v3, все2760 manual decisions (включая skipped) и дедупликацию/canonical; не обещает простой итог33401-1358+2760. Отчёт различает число пропущенных имён и число не включённых RU городов. Не изменять входные формы для достижения count. Языковые модели/центры остаются побайтно прежними; source/TSV hashes и baseline сохраняются.

Consumer tests — только связанные loaders/version pins; затем сгруппированные verifyCatalogAsset/assembleRelease/lintRelease/debug-test APK и один RU/EN smoke на одном доступном устройстве: Тольятти и пригодный supplemental city с display/key/range, отсутствие отклонённого Олтинко`л как RU имени, удалённый RU feature, EN контроль31717/97734 и actual RU counts, Start/close/ownsPayload=false/cache0. Проверять отсутствие именно пропущенного варианта, а не произвольно исключать cityId с другим пригодным именем. Установка поверх без очистки settings/TOP10 и без изменения системных настроек. Root и standalone benchmark Gradle последовательно; без80 измерений, широкой UI/IME/TalkBack/device/memory матрицы. Отчёт включает actual counts/сложности/страны, DB/APK bytes/compression, hashes, команды и ограничения. Устаревшие тесты вне пакета не чинить попутно.

## Risks / Trade-offs

- TSV содержит предложения транслитерации, а не только подтверждённые экзонимы → импортировать ровно подтверждённый пользователем источник, сохранять происхождение; экспертную проверку не имитировать.
- У22 городов raw ru есть; RU v3 может допустить часть → приоритет пригодных GeoNames и отчёт source decisions вместо предположения, что весь TSV станет canonical.
- Фильтрация меняет игровые цепочки/распределение → показать реальные counts без перенастройки формулы.
- Пропуск непригодного manual имени нельзя смешивать со структурной ошибкой файла → отдельные content rejection и fatal validation, полный учёт строк/причин без изменения нормализатора.
- Смена RU primary provenance при композиции → сверить descriptor и top-level поля с RU input, EN metadata с baseline.

## Migration Plan

1. Сохранить baseline DB/manifest/unsigned APK и hashes всех sources/configs/TSV; реализовать и проверить importer/composition на малых fixtures, используя текущие normalizers без изменения.
2. RU-only build и replace-russian в новых output-dir, полное сравнение и отчёт до активации. Любой необъяснённый diff EN, пропажа пригодного manual кандидата без решения или конфликт блокирует подключение; документированный skipped неподходящего имени допустим.
3. Совместно подключить новую app assets DB/manifest пару, обновить только связанные pins/README; выполнить ограниченный набор проверок.
4. Откат: вернуть сохранённую пару и pins, пересобрать; runtime v3 сохраняет поддержку прежних storage версий. Настройки/TOP10 не очищать. Архивация отдельно после review.
