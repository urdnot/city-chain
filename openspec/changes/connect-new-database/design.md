# Design

## Context

Мотивация — в proposal.md; контракт — в specs/catalog-distribution/spec.md.

Проверено в workspace:

- app читает assets/catalog/cities-ru.sqlite и catalog-manifest.json. Manifest.metadata сравнивается с SQLite целиком; новый файл нельзя подключить со старым JSON.
- CatalogInstaller создаёт noBackupFilesDir/catalog/cities-<sha>.sqlite, проверяет checksum/совместимость/снимок. Старые SHA-файлы не удаляются. Provider кэширует готовый immutable bundle до close; hot reload не реализован и не нужен.
- console-game DEFAULT_DATABASE уже равен app/src/main/assets/catalog/cities-ru.sqlite. Логика загрузки берёт версии из metadata и не закреплена на stage3-difficulty-v1; меняются данные и проверки полного asset.
- JVM-бенчмарк — самостоятельная Gradle-сборка, сейчас Options default/help указывают stage3-difficulty-v1 из catalog-tool/build. catalogSanityTest задаёт тот же старый путь в build.gradle.kts и в fallback тестового класса. Это отдельные defaults, которые нужно согласовать.
- App CatalogSnapshotTest и ConsoleCatalogTest содержат старые 33391/1012/595/2400/10000/20396. Малые фикстуры и тесты ошибок проверяют контракты, не требуют смены своих fixture-версий.
- Новый review подтверждён независимой сверкой, но не активирован. Его SHA/размер совпали с зафиксированными ниже. В report.metadata есть generator_version=catalog-tool-2 и import_policy_version; parent_catalog_version старого recalculate-выпуска в новом build отсутствует.
- В рабочей папке есть незакоммиченные результаты прежних этапов. Их нельзя откатывать или массово заменять поиском старых версий.

## Goals / Non-Goals

**Goals:** подключить точный выбранный binary, согласовать его идентичность/счётчики и все текущие defaults, проверить поставку и поиск новых данных без изменения бизнес-логики.

**Non-Goals:** повторный импорт/пересчёт, исправление 258 отсутствующих городов, новые алиасы вручную, новая схема/индексы, изменение алгоритмов/порогов, UI, публикация приложения в магазине и новое исследование производительности.

## Decisions

### 1. Один общий активный binary asset

Источник для продвижения — catalog-tool/build/catalog/pplc-ppla-review-v1/cities-ru.sqlite. На apply до замены проверить metadata, validate, database.sha256, SHA файла и данные review verification. Параметры выбранного выпуска:

| Поле | Значение |
|---|---|
| catalog_version | pplc-ppla-review-v1 |
| SHA-256 | 44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412 |
| bytes | 7946240 |
| cities / canonical | 33401 |
| names / aliases / homonym keys | 34428 / 1027 / 1718 |
| canonical difficulty 1/2/3/4 | 597 / 2406 / 10002 / 20396 |
| schema / algorithm / language rules | 1 / fr-v3 / russian-stage2-v1 |
| import policy | pplc-ppla-current-v1 |

Скопировать файл без изменений в существующий app asset. Его каталог/имя не меняются, новая база не становится runtime-зависимостью от ignored build. Не переименовывать catalog_version с review на production и не переписывать metadata: текущая идентичность связывает активированный binary с проверенным review. Отдельный импорт создавал бы другой артефакт и не нужен.

Сохранить доступную read-only старую базу/манифест для отката до замены (старый выпуск уже есть в catalog-tool/build/catalog/stage3-difficulty-v1; проверить SHA, перед apply дополнительно сохранить прежнюю пару в собственном ignored backup-каталоге). Не создавать вторую рабочую базу рядом с asset и не удалять исторические выпуски.

### 2. Полная замена содержимого манифеста

Сформировать тот же JSON-контракт file/language/sha256/size_bytes/metadata/counts/difficulty_canonical из нового quality-report и проверить с реальной SQLite. Metadata заменить полностью, не merge: старый parent_catalog_version должен исчезнуть, новые generator/import_policy — появиться. Сохранить provenance, лицензию и hashes конфигураций; не копировать source coverage в counts, который описывает фактические данные SQLite.

Перед сборкой проверить согласованность пары локально; затем сравнить bytes/hash asset и manifest внутри APK с рабочими файлами. Runtime validator не ослаблять. Ошибка проверки новой пары — блокер подключения, не причина обойти checksum или выдать старый файл как fallback.

### 3. Defaults приложений и инструментов

Android и console уже используют общий asset — их production path/code не менять. Обновить default Options и текст help в benchmarks/exact-and-fuzzy-search; default свойства catalogDb в catalog-tool/build.gradle.kts и fallback в CitiesDbHumanSanityCheckTest переключить на app/src/main/assets/catalog/cities-ru.sqlite. Сохранить --db и -PcatalogDb, root-relative/absolute paths, UTF-8 и существующие CLI-коды ошибок.

Не выносить путь в game-core и не вводить отдельный модуль конфигурации: benchmark имеет самостоятельную сборку, app нельзя делать JVM-зависимостью инструмента. Небольшие существующие строковые defaults синхронизируются проверками выбранного asset. Исторический источник не должен использоваться автоматически при отсутствии общего файла.

Не менять смысл catalog-tool build/recalculate/validate, их модель/настройки и источники. В README корректировать только текущий default sanity-тестов и явно текущие инструкции; описание исторической калибровки старых порогов остаётся историей.

### 4. Версии и уже загруженные снимки

Новый SHA уже поддерживается installer: после установки нового APK/нового открытия получаем новый собственный файл. Production installer/provider переписывать не требуется. Живой bundle/движок и уже запущенная консоль остаются на прежнем снимке до завершения/перезапуска; не обещать подмену данных в середине партии.

Добавить инструментальную интеграционную проверку: установить старый малый совместимый fixture через отдельный provider в тестовый каталог, оставить его открытым, затем подготовить настоящий новый bundled asset другим provider в том же каталоге. Проверить разные SHA-пути, новую версию/счётчики, сохранность старого файла и работоспособность старого bundle до close. Использовать существующие test seams CatalogAssetSource/CatalogInstaller. Копировать старый full binary в androidTest assets ради теста не нужно. Тест не создаёт provider на каждый ход и не вводит runtime hot reload.

### 5. Регрессии данных и проверки потребителей

Обновить только full-current-asset expectations в App CatalogSnapshotTest и ConsoleCatalogTest. Проверять не только новый счётчик, но actual version/SHA, точные ID и алиас:

- Ереван 616052, Астана 1526273, Мурманск 524305;
- «Питер» относится к 498817 и сохраняет признак/буквы алиаса;
- Хельсинки 658225 и Вена 2761369 по-прежнему находятся;
- Эривань/Нур-Султан не возвращаются, а отсутствующий PM/Сен-Пьер 3424934 не появляется искусственно.

Для console regression использовать реальный default loader/lookup и прежний engine smoke. Не требовать принятия любого введённого города независимо от требуемой буквы: если игрок назвал Ереван на другом ходе, правильным ответом остаётся WrongFirstLetter, не NoMatch. Если нужно показать принятие нового города в smoke, выбрать воспроизводимый допустимый контекст через существующий RandomSource в тесте без изменения правил движка.

В benchmark тестах закрепить default path и загрузку нового catalog_version; сохранить тест явного другого SQLite. Проверить CLI с --warmup 0 --iterations 1 как функциональный smoke, а не новый приёмочный latency-отчёт. Sanity-тесты должны выводить новый активный файл/SHA и по 50 верхних/нижних городов прежних уровней; сами сортировка/критерии не меняются.

JVM-команды: core/console/catalog-tool tests, console installDist, catalogSanityTest; отдельно nested benchmark test/smoke. Android: assembleDebug/lintDebug и connectedDebugAndroidTest на доступном Android runtime, предпочтительно уже настроенном API 24 AVD. Проверить настоящий APK asset, Android compatibility/snapshot/adapters и новый upgrade-тест. Физическое устройство не является обязательным для изменения данных; новых приёмочных измерений скорости здесь нет. Недоступные инструментальные проверки не объявлять пройденными.

### 6. Текущая документация и свидетельство активации

Обновить активную версию/счётчики/SHA и примеры default path в app/README.md, console-game/README.md, benchmark README/help и разделе catalogSanityTest. Пример генерации нового manifest в app README указывает на pplc-ppla-review-v1; ручная замена всегда согласует binary+manifest.

Сохранить app/docs/stage7-catalog-performance.md и его raw CSV/JSON без переписывания результатов. В текущем README явно обозначить: это измерения stage3-difficulty-v1, они не измеряют новый binary. Аналогично review-v1 README/verification и предыдущие planning-файлы сохраняют статус на момент проверки — «не подключена» там является историческим свидетельством, не текущей инструкцией. Новая заметка активации ссылается на них.

Создать app/docs/catalog-activation-pplc-ppla-review-v1.md: фактическая дата/источник, старый/новый SHA, counts/версии, проверенные команды/APK/Android/console/defaults, остающиеся 258 missing и инструкции отката. Тестовые результаты писать по факту, не переносить автоматически старые числа успешных тестов/скорости. Обновление не добавляет игровой экран: MainActivity остаётся прежней.

## Risks / Trade-offs

- [Старый manifest вместе с новым SQLite] → полная замена metadata и сравнение с SQL/APK, старые поля не merge.
- [Инструмент проверяет старый build вместо активного каталога] → все defaults на один asset, тесты overrides и отсутствия fallback.
- [Кэш либо открытая партия остаётся на старых данных] → существующие SHA-пути, регрессия двух владельцев, документированный перезапуск.
- [Тесты продолжают проверять 33391 вместо 33401] → точечное обновление current-asset тестов и проверка конкретных ID/алиаса, не ослабление assertion.
- [Исторические скорости/coverage выдаются за новые] → отдельная активационная заметка и текущие ссылки; старые raw/review не переписываются.
- [В build нет исходного review-файла] → apply требует восстановить именно артефакт с указанным SHA; не запускает новый импорт и не подменяет другой выпуск.

## Migration Plan

При apply сохранить прежнюю пару asset/manifest и SHA, заменить только после проверки выбранного review, обновить defaults/tests/docs, выполнить проверки и записать активацию. Консоль перезапустить, Android-пользователю установить новый APK и открыть новый снимок; удалять все данные приложения не требуется.

Откат — восстановить прежние проверенные asset+manifest как одну пару, вернуть связанные default expectations/docs к их версии и пересобрать APK. Сам общий путь остаётся прежним, источник rollback не зависит от нового asset. Никаких миграций пользовательских данных, переписывания прошлых партий или удаления старых SHA-кэшей нет.
