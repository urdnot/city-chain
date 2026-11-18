# Tasks

Подтверждённый scope — RU и EN, только правила/код. Каталог и manifest не менять и не пересоздавать. Нужная совместимость legacy storage/current runtime входит в задачу. На этапе propose ничего из перечисленного не выполняется.

## 1. Новые правила и версии профилей

- [x] 1.1 Реализовать одинаковый разделитель Apostrophe для RU/EN: U+0027/U+2019/U+02BC→ASCII ', как Hyphen по пробелам/повторам/краям, исходный display и letter ranges неизменны. Обновить только связанные normalizer/parser/letter/invariant/search-engine tests и создать codex-artifacts/apostrophe_normalization_rules.md; согласовать en_import_rules.md с новым допустимым key. Проверка: три glyph варианта, смешанные separators, отсутствие букв, различие apostrophe/hyphen/space/empty exact keys, NFC/NFD, идемпотентность, Locale, точные ranges, RU/EN suffix rules и принятие имени в истории; остальные пунктуационные правила не изменены.
- [x] 1.2 Ввести текущие russian-apostrophe-v2/english-apostrophe-v2 профили и точный dispatch известных legacy v1 пар с их прежней семантикой. Default/current и storage-profile lookup разделить, сохранив unique availableLanguages и synthetic profiles. Проверка: current EN John's→john's, legacy EN→johns, legacy RU по-прежнему отвергает апостроф; unknown/mixed versions отвергаются, меню не получает дубликаты языков. Документировать обе идентичности и обновить только связанные тесты версий.

## 2. Совместимость неизменного каталога

- [x] 2.1 Адаптировать Android snapshot/provider/runtime, console и benchmark loaders: проверить persisted keys/letters/ranges точным storage profile, затем построить единственный current lookup из сохранённых displayName. Передавать текущий профиль в resolver/queries/engine/session и cache identity; не строить два тяжёлых индекса, не отключать валидацию. Проверка: маленькие loader fixtures с legacy EN апострофами, current RU/EN, повреждённым stored key и aliases доказывают exact совпадение трёх вариантов, разделение Johns/John's, сохранность display/IDs/ranks/counts, отклонение corruption и корректный close/cache. Документировать совместимость в README consumers; committed fixtures и asset не переписывать.
- [x] 2.2 Сделать offline validation/профильный dispatch catalog-tool согласованными с legacy/current: metadata определяет storage rules, настоящая EN family распознаётся для v1/v2 без влияния на synthetic profile. Старый unversioned RU-only build использует явный legacy профиль, новые format2 fixtures пишут честные v2 версии; policies имён/населения/типов не меняются. Проверка: адресные маленькие JVM fixtures validation и build, legacy/current metadata без ложного присвоения версии, существующий EN import/population/feature test pack. Production build/repack/recalculate не запускать; README поясняет versioned путь будущего импорта.

## 3. Ограниченная сквозная проверка и неизменность данных

- [x] 3.1 Зафиксировать hashes DB/manifest/source/config snapshots и выполнить связанные core/loader tests, сгруппированные release build/lint и benchmark loader test без80 замеров; root и standalone Gradle последовательно. Выполнить один адресный EN/RU real-asset Android smoke на одном устройстве: существующее EN имя с апострофом exact для трёх glyph вариантов, old stored key и current key различаются корректно, RU контроль,31717 EN/33401 RU cityIds, engine Start/close, payload/cache освобождены. Проверка: hashes всех исходных файлов до/после совпадают, установки поверх без очистки хранилищ/изменения системных настроек; implementation-report.md с командами, результатами, версиями и ограничениями; openspec validate apostrophe-in-normalization-ru-rules --strict проходит. Не запускать full import/repack/recalculate, полную memory/UI/IME/TalkBack/device matrix и не обновлять pins каталога на выдуманную новую поставку.

## Workflow follow-up

- Новые ранее исключённые RU-города и восстановление отброшенных EN aliases требуют отдельного импорта по будущему запросу пользователя.
- После просмотра результатов архивировать change отдельным действием.
