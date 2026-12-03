# Design

## Context

См. proposal.md о мотивации. Текущие normalizers создают ключ, унифицируя glyphs и пробелы, но не очищают повторы/края. Парсеры валидируют всю строку и сохраняют ranges; игровые буквы определяются по исходным сегментам. Runtime storage/current уже разделены во всех consumers.

InMemoryPlayerCitiesLookup сохраняет разные display identities, даже если рабочие ключи совпадают. Android проверяет уникальность persisted keys до построения runtime lookup. EnglishImporter дедуплицирует source candidates по нормализованному ключу и имеет детерминированную схему nameIds. replaceEnglish уже сохраняет RU, проверяя атрибуты общих cities и совместимость входов.

Baseline english-apostrophe-v2, DB SHA256 3bfdbd6f5eb3fdb62b7a5cf51a7f91ef84e85ea4bbd3f8e7c019cfb79077d1cd: EN31717/97831, RU33401/34428; format2/schema2. RU stored profile v1, EN stored v2. План update-import-rules-for-ru-catalog с RU backtick/manual names пока не реализован.

## Goals / Non-Goals

**Goals:** одинаковая очистка ключей RU/EN, неизменный display и gameplay ranges, честные профили хранения, один EN source reimport и нулевой diff RU.

**Non-Goals:** расширение допустимого набора символов, перенос backtick-политики из pending RU change, изменение last-letter/AI/рейтинга, повторный RU импорт и общий рефакторинг поиска.

## Decisions

### 1. Очистка готового проверенного ключа

Добавить небольшую общую операцию cleanup, вызываемую только current normalizers после прежнего parsing/casefold/диакритики/glyph/space logic. Она удаляет все крайние символы из множества ASCII дефис/апостроф, затем за один проход схлопывает только соседние одинаковые разделители. Любая последовательность разных видов сохраняет порядок. Для legacy профилей cleanup отключён. Не чистить исходный ввод до проверки: это могло бы скрыть недопустимые символы и испортить ranges.

Примеры (EN аналогично латиницей):

| Ввод | Ключ |
|---|---|
| --Москва-- | москва |
| ''Москва'' | москва |
| --’’Москва’-- | москва |
| Ростов--на-Дону | ростов-на-дону |
| А’’ʼБ | а'б |
| А--’’Б | а-'б |
| А-'-Б | а-'-б |
| А - - ’ ʼ Б | а-'б |

Только separators по-прежнему дают InvalidName, а не Success с пустым ключом. Остальные буквы/диакритика/пробелы/неподдерживаемая пунктуация без изменения. Первая/последняя игровая буква и её range выбираются как раньше, исходное имя не обрезается. Повторная нормализация ключа даёт тот же результат.

Альтернатива — заменять смешанную серию одним дефисом — отклонена ответом пользователя. Схлопывание только одинаковых исходных glyphs тоже неверно: разные поддерживаемые апострофы сначала должны стать ASCII апострофом.

### 2. Новые профили и совместимость consumers

Ввести russian-separators-v3 и english-separators-v3 как current rules/normalization пары. Сохранить неизменными russian-stage2-v1, russian-apostrophe-v2, english-stage22-v1, english-apostrophe-v2 в exact version registry. Не переиспользовать идентичность russian-apostrophe-v3, зарезервированную pending RU планом для другой семантики. Letter algorithm не меняется; новая pair обозначает согласованный контракт подготовки имени и ключа.

Неизвестные/смешанные пары отвергаются. Language menu остаётся уникальным. Android/console/benchmark/offline validators выбирают disk profile точно по metadata; runtime lookup/session/cache используют current. isProductionEnglish и profile-dependent importer/validation dispatch должны распознавать v3 наряду с известными v1/v2, не захватывая synthetic profiles. Legacy unversioned RU-only build сохраняет прежний явный профиль.

При совпадении новых рабочих ключей у старых stored canonical/aliases не удалять исходные display identities и не объявлять persisted keys повреждёнными: проверка stored uniqueness относится к storage-профилю. Exact может вернуть несколько имён одного cityId как уже сейчас; существующая политика выбора/порядка сохраняется. Два полных lookup не строить, исправление освобождения payload не менять. Нормализация пользовательского ввода и catalog working names идентична.

### 3. Повторный EN import и активация

Использовать прежние локальные GeoNames/configs. Один build --languages en --profile-config catalog-tool/language-profiles.properties в новой output-dir english-separators-en-source-v3; прежний EnglishImporter получает current profile. Политики feature codes, minPopulation15000/PPLC/easy, даты2026-11-12, historic/colloquial/source order/canonical и IDs не меняются. Модель/центры/пороги неизменны.

Затем существующий replace-english выпускает english-separators-v3 в новой output-dir из копии baseline. Никакого UPDATE ключей на готовой базе: нужен source-level dedup с исходными кандидатами. Существующие проверки совместимости входов сохраняются; правило ожидаемой current EN версии обновляется без отключения validation. RU строки/metadata/storage версии остаются побайтно по значениям прежними, хотя физическая DB меняется.

До активации двусторонне сравнить все RU city_names/country_names/cities для RU IDs и всю language.ru metadata; ноль отличий. EN cityIds, все city attributes, страны и rank/difficulty должны совпасть. Diff имён по nameId показывает old/new keys, representative/canonical transitions и source provenance/retained IDs для merged aliases. Names count заранее не фиксировать; никаких новых admission критериев ради прежнего count. Опубликовать после schema/index/FK/model/profile/count validation, входы read-only.

Сохранить baseline DB/manifest/unsigned APK и hashes GeoNames/configs/ручного TSV (он не участвует в EN импорте и не меняется). Подключить DB/manifest согласованно, обновить только связанные release pins и актуальные README. Схема и filename cities-ru.sqlite прежние.

### 4. Проверки и документация

Во время apply обновить codex-artifacts/apostrophe_normalization_rules.md, en_import_rules.md, README producer/consumers и связанные старые примеры только текущих правил; legacy ожидания не переписывать как v3. Исторические OpenSpec changes сохранять.

Core: RU/EN ends/repeats/mixed/glyphs/spaces/NFC/NFD/Locale/idempotence/invalid input и ranges в игре, legacy profile exact semantics, unknown pairs. Маленькие loader fixtures доказывают stored validation и current cleanup (включая canonical/alias с одинаковым working key), corruption rejection, identity и close/cache. Маленький EnglishImporter fixture доказывает source merge/canonical/provenance; existing replacement test с актуальным профилем проверяет RU preservation. Не расширять тестирование за пределы затронутого пути.

После единственного полного EN build — адресные console/benchmark real-asset loader tests и сгруппированные asset guard/release/lint/debug/test APK задачи. Root и standalone Gradle последовательно; не запускать80 поисковых замеров. Один Android EN/RU smoke на одном доступном устройстве с install -r: реальное EN имя с очищенным краем/повтором, glyph/input variants, исходный display/range, storage/current metadata и counts, RU контроль, engine Start/close/ownsPayload=false/cache0. В приёмке использовать реально выбранный source representative, а не жёстко предполагать, что старый alias пережил merge. Не менять системные настройки и не очищать settings/TOP10. Без широкой UI/IME/TalkBack/device/memory матрицы.

## Risks / Trade-offs

- Разные исходные имена могут получить один ключ → source dedup/provenance и сохранение разных cityIds, детерминированный representative.
- Старые базы имеют корректные неочищенные ключи → immutable legacy profiles и отдельный current projection.
- Pending RU план использует другую v3 семантику → этот change самостоятельный; перед будущим RU apply нужен update его planning artifacts с накоплением separator rules и отдельной identity. Его backtick/TSV/filter здесь не реализуются и его файлы здесь не меняются.
- Full import дорог → маленькие fixtures прежде полного прохода, один EN import, повторять только при реальном дефекте данных/кода.

## Migration Plan

1. Baseline/hashes, current/legacy profile и адресные fixture tests, документация текущих правил.
2. Один EN source build → replace-english → validation/full semantic diff/evidence. Необъяснённый diff блокирует подключение.
3. Замена app assets пары и pins, release/lint/consumer tests и один Android smoke, implementation-report.md с counts/сложностями/hash/размерами DB/APK/compressed entry/командами/ограничениями.
4. Откат: восстановить baseline пару и связанные pins, пересобрать с поддержкой прежних storage profiles, не очищая пользовательские данные. Архивация — отдельное действие.
