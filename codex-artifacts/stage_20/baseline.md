# Исходная русская версия

Зафиксировано до изменения исходников этапа20. Данные: pplc-bonus-v1/schema2/fr-v4-pplc-bonus/catalog-tool-4; country_names_as_of=2026-11-12. SHA SQLite80f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9, размер7614464байта. Копия исходной БД и JSON строк лежат в build/stage_20/baseline; каталог-источник открыт read-only и не изменён.

| Набор | Строк | SHA256 упорядоченного JSON |
|---|---:|---|
| cities(order id) |33401|095e028cb5ffc415bcc02a4b05710c18422542b340ab9e142a23b0e0ba04206e|
| city_names(order cityId,language,normalizedKey,nameId)|34428|e407916301c4462f9945bcfb0edff130d1e60f8f3597cfd007968977fe67591c|
| country_names(order countryCode,languageCode)|244|f852aa8ba814bd7fb0d6b44976b90a63b92e8733eb5ac41204223f5105fbe3fe|

Canonical33401,aliases1027; difficulty375/2674/9956/20396. Metadata целиком, включая конфиги/bytes/source hashes/версии, сохранены в catalog.json. Модель/центры/overrides — текущие catalog-tool/model.properties,cultural-centers.tsv,name-overrides.tsv; даты не заменяются текущими. Известные ограничения «Алеппо»/«Заир» не исправляются этим этапом.

UI:71 строк-кандидатов с кириллицей/литералами в app/src/main/java сохранены с путём/номером в ui-literals.json. Это аудит кандидатов, не утверждение, что previews, имена городов или измерительные строки являются переводами. Регрессионные assertions русских текстов остаются независимыми golden ожиданиями.

## Подготовка каталога: короткое измерение

Windows, JBR Android Studio JDK21, три отдельных JVM с -Xmx512m, один и тот же файл. PreparationProbe.java использует существующие benchmark CatalogKt.loadCatalog и InMemoryPlayerCitiesLookup. Время Gradle/компиляции, GC и ожидания исключены. Retained heap — разность used heap после GC до/после подготовки, не Android PSS и не максимальная память процесса. Данные удерживаются и проверяются exact-запросом «москва».

| Запуск | Load ms | Lookup ms | Total ms | Retained bytes |
|---|---:|---:|---:|---:|
|1|967.524|297.572|1265.096|37819448|
|2|710.252|360.822|1071.073|37838912|
|3|696.607|302.807|999.414|37866384|

Медиана total1071.073ms, retained37838912байт. Это baseline данной среды, не новый SLA и не время телефона. После изменения повторяется тот же probe/heap/число запусков. Длительный exact/fuzzy benchmark не запускался.

Команды: JAVA_HOME=C:\Program Files\Android\Android Studio\jbr; gradlew -p benchmarks/exact-and-fuzzy-search installDist --max-workers=2; javac/java PreparationProbe из build/stage_20. Логи baseline-install.log/preparation.jsonl и capture.cjs сохраняют воспроизводимость.

Связанные проверки: coreOnly :game-core:test; app:testDebugUnitTest и связанные instrumentation menu/game/completion/settings/catalog; catalog-tool:test, console-game:test; самостоятельный benchmarks/... test. Изменяющие анимации тесты на телефоне не запускаются. Gate A проверяет профили/ресурсы/настройки поверх legacy RU; Gate B — generic каталог/потребители/эквивалентную RU-поставку и повтор этих метрик. Ни один gate заранее не отмечен Passed.

Размер исходного QA-release этапа19:12669789байт, build/acceptance/stage_19/apk/app-release-qa-acc005.apk (C8DB86DE…). Это принятая сборка до изменения кода этапа20; сравнение APK после изменения использует тот же build type/signing и отмечает размер отдельно от БД.
