# Tasks

## 1. Нормализация и совместимость

- [x] 1.1 Реализовать cleanup проверенного normalizedKey RU/EN: удалить все крайние дефисы/апострофы, внутренние соседние повторы каждого вида схлопнуть отдельно после прежнего glyph/space преобразования. Не менять display/playedName/ranges, игровые буквы или набор допустимых символов. Ввести current russian-separators-v3/english-separators-v3 и immutable storage v1/v2 profiles, уникальный список языков и exact version dispatch. Обновить apostrophe_normalization_rules.md и en_import_rules.md. Проверка: связанные core/profile/search-engine tests ends/repeats/mixed/glyphs/spaces/NFC/NFD/Locale/idempotence, пустых/invalid строк, исходных ranges/истории; legacy семантика неизменна, unknown пары отвергаются, backtick-поведение не расширено.
- [x] 1.2 Согласовать EN-family recognition, offline validation/importer и replace-english с current v3; проверить Android/console/benchmark storage/current projection, session/cache identity и один рабочий индекс. Документировать совместимость в README producer/consumers. Проверка: маленькие loader fixtures с legacy keys, current cleanup и совпавшими working canonical/alias keys сохраняют display identities и counts, corruption отвергается; маленький EN source fixture подтверждает merge/representative/canonical/provenance и прежние feature/population/date/ranking policies; адресный EnglishReplacementTest доказывает сохранность RU. Legacy unversioned RU build и synthetic profiles не получают новых правил автоматически, committed fixtures не переписываются.

## 2. Повторный импорт и проверка состава

- [x] 2.1 Сохранить baseline DB/manifest/unsigned APK и hashes sources/configs/ручного TSV; один раз выполнить EN-only source build и replace-english в новых output-dir/version по design.md. Проверка до активации: обе поставки валидны; нулевой двусторонний diff всех RU строк/атрибутов/metadata; EN31717 cityIds, country_names, city attributes и rank/difficulty неизменны; полный nameId/key/canonical/alias diff объяснён очисткой и source dedup с provenance/retained IDs. Сохранить TSV/JSON evidence и черновик implementation-report.md с actual counts/difficulty; inputs/baseline hashes совпадают. Не выполнять RU reimport и не добиваться выдуманного числа EN имён.

## 3. Подключение и адресная приёмка

- [x] 3.1 После успешного сравнения подключить согласованную DB/manifest пару english-separators-v3 в app assets и обновить только связанные version/hash/count pins/README. Выполнить адресные console/benchmark real-asset loader tests последовательно с root Gradle, сгруппированные asset guard/assembleRelease/lintRelease/debug/test APK задачи и один EN/RU Android smoke на одном доступном устройстве с install -r. Проверка: реальное EN имя с очищенным краем/повтором и все согласованные варианты ввода находятся exact, исходный display/range сохранён, metadata/counts согласованы, RU контроль и engine Start/close/ownsPayload=false/cache0 проходят. Не очищать settings/TOP10, не менять системные настройки, не запускать80 замеров или широкую UI/IME/TalkBack/device/memory матрицу; сохранить evidence.
- [x] 3.2 Завершить implementation-report.md с diff имён/причинами merge, нулевым diff RU, hashes/actual counts/difficulty, DB/APK/compressed-entry размерами до/после, командами/результатами/ограничениями и откатом. Проверка: evidence соответствуют активным assets, sources/configs/ручной TSV неизменны, git diff --check и openspec validate repeated-or-terminal-hyphens-or-apostrophes --strict проходят. Не изменять pending RU change и не реализовывать его backtick/TSV/filter в этом scope.

## Workflow follow-up

- Перед будущим apply update-import-rules-for-ru-catalog согласовать его planning artifacts с накопленными separator rules и новой идентичностью совмещённого RU-профиля; не откатывать этот контракт.
- Архивировать этот change отдельным действием после review реализации.
