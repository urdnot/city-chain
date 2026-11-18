# Design

## Context

См. proposal.md о мотивации. Активная поставка english-feature-codes-v1: EN31717 города/97444 имени/65727 алиасов, RU33401/34428/1027; обе выборки имеют 244 country_names. DB SHA256 31542829191c5418c3432cbd2ffb9bb626244e50d755593100e25b077a157dab. Format2 хранит независимые языковые descriptors; города общие, ranking расположен в city_names.

EnglishImporter уже принимает профиль, создаёт стабильные nameId (main=10^12+cityId, alternate=2*10^12+alternateNameId), пишет provenance и дедуплицирует по ключу. MultilanguageCatalogTool.build поддерживает EN-only build, но не замену выборки в существующей базе. CLI выбирает current profiles. После предыдущего change оба current-профиля v2; обычный ru,en build затронул бы RU, а repack не восстанавливает отброшенные имена.

## Goals / Non-Goals

**Goals:** сохранить RU поблочно на уровне значений таблиц, выполнить один полный проход EN по тем же источникам, проверить изменения до активации, оставить воспроизводимый путь повторения.

**Non-Goals:** общий механизм слияния произвольных несовместимых каталогов; повторное вычисление баланса; повторный RU-импорт; изменение parser/runtime, уже реализованных предыдущим change.

## Decisions

### 1. EN build и узкая операция замены языка

Добавить в catalog-tool команду `replace-english --input <baseline> --english-input <en-only-package-db> --catalog-version <new-id> --output-dir <new-dir>`. Команда проверяет оба входа, разрешает только baseline ru,en format2 и EN-only format2 с текущим EN-профилем. Модель/центры, исходные SHA и даты должны соответствовать baseline; несовместимости отклоняются, а не исправляются молча. CLI и композиция получают маленькие fixture-тесты.

EN-only пакет строится существующим build --languages en --profile-config catalog-tool/language-profiles.properties из трёх неизменённых локальных GeoNames. Использовать отдельную промежуточную версию `english-apostrophe-en-source-v2`, итоговую `english-apostrophe-v2`, новые output-dir. Повторный запуск не перезаписывает опубликованные каталоги.

Альтернативы: SQL UPDATE ключей не восстанавливает source aliases; ru,en current build меняет RU; специальный выбор legacyRU для полного build повторно обрабатывает неизменную выборку и требует нового управления профилями. Отдельный EN build использует существующую импортную логику и даёт проверяемую границу замены.

### 2. Транзакционная композиция копии baseline

Создать рабочую копию baseline. В транзакции заменить только EN city_names и EN country_names на EN-пакет, добавить отсутствующие cities, сравнить все колонки общих cities; конфликт завершает операцию ошибкой. Удалять старые EN-only cities только если после замены на них не осталось имён ни одного языка. Сохранять остальные RU данные и RU descriptor как есть, включая russian-stage2-v1. EN descriptor брать из проверенного нового пакета (english-apostrophe-v2); не присваивать RU current-версию.

Повторно сформировать counts, общий union, package identity/manifest через существующие helpers, сохранить schema2/format2 и filename cities-ru.sqlite. Metadata фиксирует непосредственного baseline parent/hash и отдельную идентичность EN-input, не затирая исходный provenance RU. EN country_names сравниваются с baseline: при прежних источниках и тех же целевых странах они должны совпадать; отличия из-за нового состава cityIds показываются явно. Индексы и ограничения сохраняются, валидация проверяет каждое имя по объявленному storage-профилю. Публикация только после полного успеха, входы остаются read-only.

### 3. Сравнение и причины изменений

До запуска сохранить baseline DB/manifest/unsigned APK и hashes source/config. После EN build выполнить двустороннее сравнение всех RU строк и колонок, включая cities RU IDs и language.ru metadata: ноль различий. Для EN показать added/removed/changed names с source kind/ID/line, canonical/alias переходами, old/new keys и причиной. Восстановление ранее merged имён допустимо; потеря имени не считается автоматически допустимой — причина должна следовать из новой нормализации/дедупликации. Не менять источник, порядок предпочтений или фильтры для достижения прежних counts.

Для общих EN cityIds все географические атрибуты, familiarityRank и difficulty неизменны; у всех имён одного города показатели согласованы. Отдельно показать cityIds, столицы/easy, сложности, имена/алиасы, страны, union и размеры. Импорт не обещает включения каждого названия с апострофом: прежние фильтры остаются обязательными.

### 4. Ограниченная проверка

Producer: один небольшой тест замены с общим/RU-only/EN-only городом, восстановлением apostrophe alias, старым RU descriptor; отрицательные варианты conflicting city/nameId, unknown profile, mismatch source/config, existing output и rollback. Повторно использовать текущий ApostropheCatalogTest и EnglishImport/Population/Feature tests без расширения матрицы.

Consumers: адресные real-asset console и benchmark loader tests; обновлять только ожидания реально затронутой поставки, committed fixtures не переписывать. Android: один EN/RU smoke на одном доступном устройстве, install -r без очистки данных и смены системных настроек. Проверить current EN storage/runtime, legacyRU storage/currentRU runtime, один реальный restored alias (если найден), все три glyph-варианта, engine Start/close и освобождение ownership/cache. Не требовать отсутствия exact без апострофа, если отдельное имя действительно импортировано. Если restored aliases отсутствуют, зафиксировать нулевой diff; fixture остаётся доказательством корректного восстановления.

Сгруппировать verifyCatalogAsset/assembleRelease/lintRelease и необходимые test APK tasks. Root и standalone benchmark Gradle выполнять последовательно. Не запускать 80 измерений поиска, полный UI/IME/TalkBack, memory campaign и device matrix. Устаревшие тесты вне выбранного пакета не чинить попутно; связанные release pins актуализировать по фактическому результату.

## Risks / Trade-offs

- Изменение дедупликации может менять nameId-победителя/canonical или количество алиасов → стабильный source алгоритм, полный diff с причинами, без жёстко выдуманного EN count.
- Общие города нельзя безусловно upsert → сравнение всех полей и отказ при конфликте.
- Metadata разных языков имеет разные версии → независимые descriptors; прежний dispatch legacy/current сохраняется.
- Пересборка дорогая → один полный EN import, подготовка/проверка остального на малых fixtures.
- Время debug smoke на эмуляторе не описывает скорость release на телефоне → фиксировать контекст, не обещать performance-улучшения.

## Migration Plan

1. Сохранить baseline и hashes; собрать/test producer; выполнить один EN-only source build и replace-english в новых каталогах.
2. Проверить полную композицию и сравнение. При необъяснённом diff не активировать поставку.
3. Совместно заменить app/src/main/assets/catalog/cities-ru.sqlite и catalog-manifest.json, затем обновить связанные version/SHA/count pins и README с реальными командами.
4. Собрать release/lint, выполнить ограниченные consumer и Android проверки; в implementation-report.md приложить evidence и размеры DB/APK до/после. Подтвердить неизменность источников/конфигов и RU.
5. Откат: вернуть сохранённую согласованную DB/manifest пару и её pins, пересобрать приложение с сохранёнными v2 parser и legacy compatibility. Настройки/TOP10 не удалять. Архивация change — отдельное действие.
