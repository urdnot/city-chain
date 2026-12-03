# Проверка загрузки имён без повторной нормализации

Дата:2026-11-21. Изменение improve-performance-for-game-sessiont-start-remove-redundant-normalization-and-checks выполнено.

## Реализация

В CatalogSnapshot.prepare удалены только import/вызов validateStoredName из цикла city_names; добавлен поясняющий комментарий. Чтение всех полей,порядок,nameId/cityId,язык,canonical0/1,rank non-NULL/finite/[0,1],difficulty1–4,Name/группировка и отмена сохранены. Никакой другой runtime-helper пересчёта не добавлен.

Следующая фаза InMemoryPlayerCitiesLookup не изменена и продолжает вычислять собственные ключи/буквы. Хэш её исходника до/после совпадает:1ea6e7360c30e82a0fcddb9747d02881f9c0ac8aa59a2186dc3b4af596276657. Создание городов,правила нормализации ввода,AI,очки,installer/размер/SHA/compatibility/recovery не менялись. SQLite/manifest остались прежними и подтверждены verifyCatalogAsset и сравнением байтов внутри APK.

В androidTest CatalogQualification добавлена отдельная validateStoredNames. Она использует существующий validateStoredName и профили RU/EN/UK,проверяет все сохранённые производные реального bundled asset в обязательном realAssetAndManifest. README обновлён. Этот путь не вызывается из runtime.

## Адресные тесты и сборки

API24/Standard:14/14 Android-тестов Passed за100.938с:

- StoredNameQualificationTest:неверные normalizedKey,firstLetter,lastLetter,lastStart отклоняются квалификацией.
- CatalogCompatibilityTest#realAssetAndManifest:hash,полный SQL-аудит и семантическая квалификация всех RU/EN/UK-имён настоящего asset.
- CatalogSnapshotTest:7 проверок,включая mapping/country/canonical/alias/LetterRange goldens,реальный каталог,отмену,доверие сохранённым производным на фазе чтения,отдельный отказ расходящемуся рангу алиаса и6 мутаций простых скаляров.
- PublishedCatalogRuntimeTest:2 проверки опубликованных RU/EN/UK-runtime и отказа старому/неполному контракту.
- CatalogMemoryReleaseTest:3 проверки освобождения payload,задержанного close и отказа неудачного reopen.

Тесты обходят production hash-гейт только в собственных изменённых fixtures,чтобы проверять новую границу доверия; это не разрешение использовать повреждённый пользовательский каталог. Старые отрицательные проверки не удалены:семантические сравнения перенесены в квалификацию,проверка рангов сохранена в runtime.

Команда фильтра instrumentation:-e class com.example.citygame.data.catalog.StoredNameQualificationTest,com.example.citygame.data.catalog.CatalogCompatibilityTest#realAssetAndManifest,com.example.citygame.data.catalog.CatalogSnapshotTest,com.example.citygame.data.catalog.PublishedCatalogRuntimeTest,com.example.citygame.data.catalog.CatalogMemoryReleaseTest. Полный лог:build/profiling/name-row-loading/related-tests.txt.

Debug/test и обычный release/verifyCatalogAsset собраны успешно; PROFILE_SESSION_START=false по умолчанию. Обычный unsigned release SHA256:3fa71cdd6144d5de7000f29270a77d5718a8073a39331e645195c39328fb9982. Не выполнялись полный набор проекта,UI-матрица этапа24 и поиск/AI benchmark.

## Измеренный эффект

| Язык | Чтение до,мс | Чтение после,мс | Старт до,мс | Старт после,мс | Lookup до/после,мс |
|---|---:|---:|---:|---:|---:|
| RU | 1161.3 | 599.9 | 3090.2 | 2533.2 | 547.4/560.7 |
| UK | 1872.7 | 648.3 | 4307.6 | 3128.3 | 1193.1/1190.9 |
| EN | 6449.5 | 3752.7 | 10338.2 | 7584.7 | 2537.3/2441.2 |


Значения — средние по2 запуска,SM-A256B/API36,Easy,тот же каталог с исправным установленным файлом. Before переиспользован из завершённого предыдущего изменения,а не измерен заново:build/profiling/improve-performance-for-game-session-start/after/. Это сохранённый after прежней оптимизации,но before настоящей; его начальный выбор RU/Easy зафиксирован в initial-menu.json,сложность в том проходе не менялась.

Before APK SHA256:b1e2fd6ad6acafd7be67edda0807bef853b6b6da56c659e49db4ecba23a2df8c.
After APK SHA256:a7330e0bedfc2a4c5bd25fa336cc2725da145e1ab15794ceb5e93881d54510e0.

After — новый проход RU→UK→EN→RU→UK→EN,каждый запуск подтверждён как Easy. Обе сборки диагностические release/minify=false/profileSessionStart=true. Общая метрика:start_requested→game_editor_frame_ready внутри приложения; ожидание ADB не включено. Это кадровый callback-маркер,не точное измерение compositor presentation. Кэш ОС не сбрасывался. До/после имеют явное происхождение;2 наблюдения не дают p95 или уверенной оценки разброса.

Ускорилась фаза чтения. Lookup-код не менялся:различия его замеров отражают условия исполнения,не новую оптимизацию. Оставшееся время чтения включает SQLite/Cursor,простые проверки,создание Name/списков/группировку; стоимость каждой из этих частей отдельно не измерялась. Нельзя утверждать,что вся оставшаяся задержка — диск или что весь пересчёт имён при старте устранён.

## Исправления измерительного сценария и сохранность

Первый запуск сценария не начал измерения из-за блокировки телефона,свидетельства сохранены в first-attempt/. Следующий проход использовал сохранённую Medium вместо предусмотренной Easy. Это ошибка сценария,не продукта; его6 результатов сохранены в attempt-medium/ и исключены из таблицы. Исправленный run-easy.py явно выбирает/проверяет Easy перед запуском,затем восстанавливает исходную сложность. Таблица использует только корректный новый after/results.json с difficulty=Easy.

После измерений восстановлены исходные English/Medium и прежний APK телефона через install-r без очистки данных. Совпадение APK проверено выгрузкой:SHA256 f53a98768b706806bc73e06d94376e82dcf285e93b1b3e900d6fadabc6b58326. Новые рекорды не записывались,системные настройки телефона не менялись. Оптимизация остаётся в проекте; диагностический APK не оставлен вместо пользовательского.

Собственный Standard AVD восстановлен из stage24_standard_original,font1.0/rotation0 подтверждены,эмулятор остановлен. DB SHA25679d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71;manifest SHA256f5764e613690f4b76c22b4740404f9f8837eda529ecf65fdb5e6fc01a5e463a1. Git-команды и переимпорт не выполнялись.

Raw/сводка:build/profiling/name-row-loading/after/results.json,phases.log,comparison.json. Изображения в after/ui включают оставшиеся файлы исключённого прохода; актуальные кадры указаны точными evidence-тегами в новом results.json. Исходные данные/отказы не перезаписаны без сохранения истории.
