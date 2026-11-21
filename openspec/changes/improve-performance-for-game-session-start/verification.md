# Проверка improve-performance-for-game-session-start

Дата:2026-11-21. Все функциональные и измерительные gate пройдены. Полный аудит удалён из runtime,полная квалификация эталона сохранена в тестах. Каталог и manifest не изменены.

## Результат производительности

| Язык | До,мс | После,мс | Выигрыш,мс | Критерий |
|---|---:|---:|---:|---|
| RU | 5612.7 | 3090.2 | 2522.5 | Passed |
| UK | 6691.9 | 4307.6 | 2384.3 | Passed |
| EN | 12627.3 | 10338.2 | 2289.2 | Passed |

SM-A256B/API36,Easy,тот же каталог и исправная установленная копия. Выполнены12 реальных нажатий Start:RU→UK→EN→RU→UK→EN отдельно до/после. Каждый проход начинался с нового процесса; кэш ОС не сбрасывался. По2 наблюдения на язык,средние не являются p95 или универсальным SLA. Системные настройки телефона не менялись.

Метка начала:start_requested в координаторе;конца:game_editor_frame_ready после двух кадровых callback редактируемого поля. Накладные расходы UI-dump/ADB не включены. Это практический маркер готовности,не точное время compositor presentation.

Файловое копирование отсутствует в обоих измеренных проходах. В after нет install.validation/validation.*; сохранены manifest,installed_hash,open,compatibility и prepare. Замеренное снижение общего времени больше2000мс у каждого языка,не только снижение отдельной фазы. Подготовка snapshot/lookup не менялась; EN всё ещё занимает около10,3с и требует отдельной задачи для дальнейшего ускорения.

Before APK SHA256:ef2a88193f31bc96804610a675204aa3270c22d4f82345958540ba842962ae61.
After APK SHA256:b1e2fd6ad6acafd7be67edda0807bef853b6b6da56c659e49db4ecba23a2df8c.
Обе сборки release/minify=false/profileSessionStart=true,QA-подпись; asset bytes совпадают между сборками и рабочим деревом. Raw и фазы:build/profiling/improve-performance-for-game-session-start/before|after/results.json,phases.log,run.log; итог:comparison.json.

## Что изменено

- CatalogCompatibility оставляет read-only open/query и verifyRuntime:поддерживаемый PublishedCatalog-контракт и равенство небольшой metadata-таблицы manifest. Schema/format и профили не ослаблены.
- CatalogInstaller вызывает compatibility вместо full validation и в temp-ветви,и для существующего target. Размер/SHA проверяются как прежде,восстановление и prepare сохранены.
- Полный аудитор и DDL перенесены в CatalogQualification под androidTest/data/catalog. В обычном release DEX этого класса нет; в production source нет полного аудита/DDL/PRAGMA integrity/foreign_key_check/GROUP BY.
- Offline CatalogDatabase.validate не менялся. В catalog-tool/README.md описана обязательная полная квалификация поставки,которую не заменяет один verifyCatalogAsset.

## Связанные тесты

Первый прогон CatalogCompatibilityTest,ApostropheCatalogTest,CatalogSnapshotTest:13/14 Passed. Старый invalidCountryNamesAreRejected падал при подготовке fixture:пытался заменить язык на en,уже существующий в трёхъязычном country_names,получая UNIQUE constraint failed до аудитора. Исправлена только тестовая мутация:неподдерживаемый zz для одной RU-строки. Проверка отказа не удалена; исходный отказ сохранён в qualification-tests.txt.

Второй адресный прогон:16/16 Passed за63.627с — исправленный метод,2 CatalogRuntimeVerificationTest,2 PublishedCatalogRuntimeTest,8 CatalogLifecycleTest,3 CatalogMemoryReleaseTest. Итого29 уникальных успешных Android-проверок с учётом адресного повтора,не30 уникальных.

Проверены полная квалификация реального asset/схемы/связей/данных,отказ неподдерживаемым версиям/профилям при совпадающей идентичности файла,лёгкое сравнение metadata,установка/переоткрытие,отсутствие лишнего copy,усечённая и равная по размеру порча,одна попытка восстановления плохого asset,ошибка I/O,отмена и retry,temp/sentinel-сохранность,конкурентное открытие,read-only/worker guards,close/payload-release и RU/EN/UK runtime smoke.

Команда адресного квалификационного запуска:am instrument -w -r -e class com.example.citygame.data.catalog.CatalogCompatibilityTest,com.example.citygame.data.catalog.ApostropheCatalogTest,com.example.citygame.data.catalog.CatalogSnapshotTest com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner.
Второй фильтр:CatalogCompatibilityTest#invalidCountryNamesAreRejected,CatalogRuntimeVerificationTest,PublishedCatalogRuntimeTest,CatalogLifecycleTest,CatalogMemoryReleaseTest (в том же пакете).

Обычный release,debug/test APK и verifyCatalogAsset собраны успешно; PROFILE_SESSION_START=false по умолчанию подтверждён в сгенерированном BuildConfig. Обычный unsigned APK SHA256:cb146ba8aae826a085f20f40708fc18282c9872ad6afe90ddbce84dba8fd338a. Не запускались все тесты проекта,поисковый benchmark и полная приёмка этапа24.

## Сохранность и ограничения

Профилирование выполнялось на телефоне без clear/uninstall. Исходный APK сохранён до измерений и восстановлен после них,затем выгружен для проверки совпадения SHA:098db58252e8e9a7ee35dd8d1a34590b40ef00f6d6a838ec7ce90d8b11d205de. Исходный выбор RU/Easy восстановлен; рекорды не записывались,настройки телефона не менялись. Оптимизированный код находится в проекте; на телефон после диагностики возвращён исходный APK согласно плану.

API24-тесты выполнялись на собственном Standard AVD; исходный stage24_standard_original восстановлен,эмулятор остановлен. Лог:emulator-restoration.txt. Git-команды не выполнялись. Старые профилировочные/приёмочные результаты не заменены новыми именами; до/после имеют отдельные SHA и raw.
