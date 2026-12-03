# Tasks

## 1. Воспроизводимая замена английской выборки

- [x] 1.1 Реализовать узкую команду replace-english по design.md: два read-only входа, EN-only current-profile package + baseline ru,en format2, проверка source/model/centers/date/policy совместимости, транзакционная композиция в новой копии, сохранение RU и конфликтный отказ для общих cities/nameId, удаление только осиротевших cities, честная metadata/counts/manifest/provenance и публикация после validation. Дополнить CLI help и catalog-tool README командами build EN → replace. Проверка: маленькие fixtures RU-only/shared/EN-only и restored apostrophe alias, RU legacy descriptor; отрицательные cases corruption/unknown version/conflict/source-config mismatch/existing output/rollback; прежние входы неизменны. Выполнить связанные ApostropheCatalogTest и EnglishImport/Population/Feature tests без полного project test.

## 2. Повторный импорт и проверка данных

- [x] 2.1 Сохранить baseline DB/manifest/unsigned release APK и hashes source/config. Один раз выполнить существующий EN-only build по новым апострофным правилам из локальных GeoNames с неизменным language-profiles.properties в новом output english-apostrophe-en-source-v2, затем replace-english для english-apostrophe-v2. Проверка: validate обоих выходов; полное двустороннее сравнение RU city_names/country_names/cities RU IDs/descriptor metadata даёт ноль отличий; EN common cityIds сохраняют атрибуты/rank/difficulty; все added/removed/changed names и cityIds объяснены нормализацией/дедупликацией с provenance, отсутствуют необъяснённые потери. Сохранить TSV/JSON evidence и таблицу counts/сложностей/aliases/стран/столиц/easy/union в черновике implementation-report.md; источник, configs и baseline hashes неизменны.

## 3. Подключение и ограниченная интеграционная проверка

- [x] 3.1 После успешного сравнения совместно подключить новую DB/manifest пару в app assets, сохранить filename/schema2/format2; обновить только связанные version/hash/count pins Android/console/benchmark по фактическому результату. Документировать активную поставку, команды повторения и откат в README/report. Проверка: verifyCatalogAsset и адресный console real-asset loader test, затем standalone benchmark default-asset loader test последовательно с root Gradle; EN storage/current v2 и RU legacy storage/current v2 читаются, committed fixtures не изменены. Не запускать 80 поисковых замеров и не исправлять попутные устаревшие тесты вне выбранного пакета.
- [x] 3.2 Выполнить сгруппированные release build/lint и необходимые debug/test APK задачи, затем один EN/RU real-asset smoke на одном доступном Android устройстве с install -r без очистки данных или изменения системных настроек. Проверка: фактические counts/version/hash, exact трёх апострофов, реальный restored alias если найден (иначе честный нулевой результат + fixture из 1.1), RU контроль, engine Start/close и ownsPayload=false/cache0. Не предполагать отсутствие отдельного alias без апострофа; не повторять UI/IME/TalkBack/device/memory matrix. Сохранить вывод и JSON evidence, отметить ограничения debug-измерений.
- [x] 3.3 Завершить implementation-report.md: семантический diff EN, нулевая разница RU, source/config/baseline hashes, identity новой DB/manifest, counts по сложностям, размер DB и release APK до/после (включая compressed DB entry), команды, результаты, ограничения и rollback. Проверка: приложенные evidence согласованы с фактическими assets, git diff --check и openspec validate en-catalog-reimport-according-to-new-apostrophe-rules --strict проходят; изменены только файлы scope.

## Workflow follow-up

- После review результатов архивировать change отдельным действием.
