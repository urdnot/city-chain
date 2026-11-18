# Tasks

Только update-import-rules-for-en-catalog. Фильтр действует на EN; RU, модели/центры и правила имён сохраняются. Пользователь подтвердил подключение новой поставки. Пока propose — код, en_import_rules.md и asset не меняются.

## 1. Первичный фильтр и воспроизводимая политика

- [x] 1.1 Добавить в настоящий EnglishImporter первый semantic admission по точному набору PPL/PPLA/PPLA2/PPLA3/PPLA4/PPLA5/PPLC/PPLCD, перед ranking/population/name обработкой, сохранив полный source inventory. Обновить начало codex-artifacts/en_import_rules.md, ссылки §2/§6/§7 и соответствующий README. Проверка: маленькая mixed fixture всех восьми разрешённых типов, forbidden PPLX/PPLH/PPLQ/прочих и неизвестного кода; большой population/easy не обходят feature filter, PPLCD не получает новых льгот; RU с запрещённым для EN кодом сохраняется, IDs/aliases/ranks оставшихся совпадают. Запустить связанные EN import/population tests без широкой матрицы.
- [x] 1.2 Добавить optional feature policy version/list metadata, language-scoped validation, полные feature exclusions с featureCode/причиной и корректные source/admission counters. Не вычислять и не подставлять фиктивную difficulty для rejected features, raw EN coverage сохранить до фильтров. Проверка: тот же небольшой JVM pack проверяет приоритет feature rejection, raw counts, country targets, malformed/unknown/half metadata, legacy без новой политики, repack/recalculate preservation без автоматического добавления legacy-политики и совместимость синтетического профиля. Обязательные descriptor fields и name/population policy versions не менять.

## 2. Одна новая поставка и подключение

- [x] 2.1 Сохранить baseline DB/manifest/SHA и один раз построить english-feature-codes-v1 из тех же локальных source/config snapshots в новой папке. Проверка: встроенная validation/recomputation; полный двусторонний RU diff имён/стран/атрибутов всех RU IDs/metadata=0; EN city_names по всем колонкам равен baseline subset разрешённых кодов; union/country targets совпадают. Подтвердить EN31717/97444/65727/244 и315/2435/13593/15374, RU33401/34428/1027/244 и375/2674/9956/20396, union47424; сохранить полный список2494 удалённых EN IDs с кодами, включая1510 EN-only и984 RU-retained. Все241 PPLC/315 easy сохранены. При расхождениях кандидат не подключать.
- [x] 2.2 После нулевых diff совместно подключить asset/manifest с новой version/hash, сохранив schema2/format2/readiness ru,en и filename. Обновить только связанные version/SHA/count pins Android/console/benchmark. Проверка: asset guard, адресные consumer tests и сгруппированные release build/lint проходят; standalone benchmark проверяет загрузку без80 поисковых замеров, root/standalone Gradle запускаются последовательно. Записать hashes, counts, source/config identity, размеры DB/APK до/после и порядок активации/отката в implementation-report.md рядом с change.

## 3. Ограниченная интеграционная проверка

- [x] 3.1 Выполнить один адресный Android smoke на одном доступном устройстве: EN counts/допущенный город/отсутствие выбранного forbidden ID в exact и identity lookup/gameplay/AI; сохранение RU имени общего исключённого из EN города; EN/RU engine Start/close и освобождение payload/cache. Проверка: install поверх без очистки DataStore/TOP10 и изменения системных настроек, результат записан в implementation-report.md, openspec validate update-import-rules-for-en-catalog --strict проходит. Не повторять UI/IME/screenshots/TalkBack/device matrix/full memory campaign; повторять только проверки, затронутые найденной ошибкой.

## Workflow follow-up

- Просмотреть результаты новой поставки; архивация change выполняется отдельным действием пользователя.
