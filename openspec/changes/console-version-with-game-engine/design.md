# Design

## Context

Мотивация и границы — в proposal.md; поведение — в specs/console-city-game/spec.md.

Проверено в проекте:

- GameEngine уже запускает партию ходом AI и предоставляет Start/Submit/Confirm/CancelChoice/MakeAiMove/Finish/Abandon, immutable snapshots, revision и commandId. Ошибки возвращаются отдельно от победы.
- CityNameResolver при отсутствии exact автоматически вызывает fuzzy. PlayerMoveValidator при нескольких exact-кандидатах создаёт AwaitingChoice, в том числе для недоступных кандидатов. Confirm с отказом сохраняет AwaitingChoice, поэтому для повторного ввода необходим CancelChoice.
- InMemoryPlayerCitiesLookup и InMemoryAICitiesStore готовы; последний также реализует CityGameplayLookup. CityGameplayData хранит rank отдельно от City.
- Android-источники этапа 7 зависят от framework SQLiteDatabase/Looper. Они не предназначены для JVM-консоли.
- В benchmarks/exact-and-fuzzy-search есть JDBC-загрузка City/difficulty, но нет familiarityRank; загрузчик принадлежит отдельному benchmark build. catalog-tool использует тот же sqlite-jdbc 3.54.1.0. Общего production JDBC-адаптера нет.
- Корневой settings.gradle.kts выключает app при -PcoreOnly=true. База этапа 7 уже поставляется в app/src/main/assets/catalog/cities-ru.sqlite (7 823 360 байт), а выпуск в catalog-tool/build игнорируется Git.
- Пользователь уточнил: при точной неоднозначности автоматически выбирать первый вариант. Сложная географическая точность и интерактивное меню выбора не требуются.

## Goals / Non-Goals

**Goals:** тонкий синхронный адаптер терминала к настоящему движку; изолированное JVM-чтение существующей базы; проверяемые сценарии ввода/повторного приглашения и корректного завершения.

**Non-Goals:** новый игровой автомат, замена алгоритмов/источников Android, SQL на каждый ввод, универсальная библиотека импорта/валидации каталога, перенос benchmark в production, изменения завершённых этапов. Объём определяется сценариями и проверками, оценка строк не является ограничением качества.

## Decisions

### 1. Отдельный модуль console-game в корневой сборке

Зарегистрировать :console-game рядом с :game-core вне условия !coreOnly. Использовать Kotlin/JVM application, существующие версии Kotlin/JDK 21 и JVM target 11, зависимости game-core, sqlite-jdbc 3.54.1.0 и JUnit для тестов. app/catalog-tool/benchmark не являются зависимостями. Код — com.example.citygame.console.

Отдельная вложенная сборка, как у benchmark, возможна, но здесь усложняет обычный запуск/проверку без пользы. Подключение JDBC непосредственно к game-core нарушило бы его независимость. Общую JDBC-библиотеку сейчас не выделять: это дополнительный рефакторинг двух инструментов и Android-специфичный reader всё равно остаётся отдельным.

### 2. Read-only загрузчик с одним полным снимком

ConsoleCatalogLoader открывает существующий файл через jdbc:sqlite:<file URI>?mode=ro; не использовать URL, который создаёт файл при отсутствии. Проверять regular/readable path, SQLite integrity_check/foreign_key_check, schema_version=1, normalization/letter_rules=russian-stage2-v1, algorithm=fr-v3 и непустую catalog_version. Обязательные SQL-колонки читаются явно; отсутствие/неверный тип/NULL обязательных значений — ошибка.

Читать города/ru-имена/показатели в одной read-транзакции с предсказуемым ORDER BY id/nameId. Проверять положительные Long ID, orphan, ровно один canonical на каждый город, unique(cityId,language,normalizedKey), допустимые country/population/GeoPoint, конечный rank [0,1], difficulty 1..4 и их равенство у алиасов. Не пропускать некорректные строки молча. Данные других языков этот выпуск не поддерживает.

City.id=Long.toString(), region=null, остальные поля из cities; имена — CityNames, rank/difficulty — CityGameplayData. Подготовить InMemoryPlayerCitiesLookup, сверить его ключи/буквы/UTF-16 диапазоны с city_names; затем создать InMemoryAICitiesStore из canonical AICandidate. JDBC Connection/Statement/ResultSet закрываются через use до старта игры, в том числе при ошибке. После загрузки игра работает без открытой SQLite-сессии.

Формулы ранга, DDL, индексы и строки не менять. Не дублировать полный Android installer/SHA-manifest lifecycle: консоль читает указанный локальный файл, не устанавливает/обновляет app asset. Контроль неизменности источника SHA до/после — часть тестов. SQL-backed AI здесь не нужен: уже готовый эталонный источник в памяти сокращает адаптер и использует тот же planner; SQL-производительность этим инструментом не измеряется.

Default path относителен рабочей папке: app/src/main/assets/catalog/cities-ru.sqlite; запуск по умолчанию документировать из корня репозитория. --db принимает абсолютный либо относительный путь с пробелами. Никакой зависимости от ignored build-выхода и второго binary asset. При запуске из другой директории использовать --db. Самостоятельная переносимая дистрибуция с вложенной базой не требуется.

### 3. Exact preflight перед Submit

ConsoleGame читает строку, обрабатывает /exit, затем использует RussianCityNameNormalizer. Для ввода длиннее CityNameResolver.MAX_INPUT_LENGTH или InvalidName передать исходный ввод движку: его валидатор вернёт точную причину до fuzzy. Для нормального ключа вызвать lookup.findExact. Пустой результат означает локальное сообщение об отсутствии и повтор приглашения без Submit, создания choice и изменения revision. Непустой результат — Submit с исходной строкой; именно движок определяет playedName, допустимость и очки.

Это сохраняет контракт PlayerCitiesLookup: findSimilar не подменяется пустым ответом. Альтернатива — специальный lookup с отключённым fuzzy — формально меняла бы семантику порта. Отправлять любой ввод прямо в GameEngine также нельзя: это включило бы fuzzy и подтверждения опечаток. Preflight — только политика консольного режима, а не новый валидатор хода.

### 4. Автоматическое подтверждение первого exact-кандидата

После Submit/AwaitingChoice взять pendingChoice.candidates.first() в порядке движка, без пересортировки по числовому ID, стране, rank или eligibility. Использовать публичные candidates/matchKind: внутренний selection недоступен вне game-core. Этот порядок сейчас определяется CityNameResolver: distance, canonicalKey, cityId (строковое сравнение). Не выбирать первый сырой SQL-ряд. Отправить Confirm с актуальным token и новым commandId.

Если Confirm отклонён как неверная буква/использованный город, сохранить сообщение причины, выполнить CancelChoice с текущими token/revision и вернуться к HumanTurn. История/очки/used IDs не изменятся, но техническая revision после открытия/закрытия choice увеличится. Это отличается от полного отсутствия exact, когда revision не меняется. Не пробовать следующего кандидата: пользователь выбрал упрощённое правило «первый вариант».

Успешный Confirm вызывает ровно тот же вывод принятия/ответ AI, что обычный Submit. Не печатать список и не требовать дополнительный ввод. При неожиданном типе choice (fuzzy), Failed или ошибке CancelChoice завершать с явной ошибкой, а не засчитывать ход.

### 5. Один цикл поверх команд/событий движка

Main разбирает --db/--difficulty/--help, создаёт каталог, новый sessionId, SessionConfig из metadata + PlayerScoreCalculator.VERSION и KotlinRandomSource. Default Expert выбран как диагностический режим со всем каталогом и без добровольной сдачи AI; --difficulty easy/medium/hard/expert позволяет проверить остальные существующие профили. Не вводить меню настройки или CLI seed: тесты внедряют RandomSource.

ConsoleGame получает Reader/Writer и готовую композицию (инъекция в тестах), хранит только идентификатор сессии/счётчик commandId. Перед каждой командой берёт актуальную revision из snapshot. Все изменения accepted state — через GameEngine. Не вычислять очки, следующую букву или победу самостоятельно.

Переходы:

1. Start → MoveAccepted(App): «Компьютер: <playedName>».
2. HumanTurn → приглашение с requiredFirstLetter; flush до блокирующего чтения.
3. Отказ ввода → причина → повтор приглашения; никаких дополнительных AI-команд.
4. Принятый Submit/Confirm → «Город принят. Очки: <snapshot.humanScore>» → MakeAiMove ровно один раз.
5. MoveAccepted(App) → следующий город → HumanTurn. Терминальный результат → итог и остановка.
6. AwaitingFinishOrContinue после добровольной сдачи → Finish, победа/счёт и остановка без Continue. Полное отсутствие ходов AI уже даёт Finished.
7. /exit (после trim, только эта команда) либо EOF → Abandon активной сессии → сообщение о выходе/итоговый счёт → остановка. Победа заново не объявляется. Ctrl+C остаётся обычным прерыванием процесса без обещания печати итога.

Различать сообщения NoMatch, WrongFirstLetter, CityAlreadyUsed, InvalidName/InputTooLong. Не выводить sealed-классы или stack trace как основной игровой текст. Ошибки запуска/движка/IO — stderr и exit=1, неверные аргументы — exit=2, --help/обычный конец/EOF — exit=0. Непредвиденные технические Rejected не зацикливать как ошибку имени.

### 6. Проверяемый PowerShell-запуск

Application plugin создаёт installDist launcher; это основной ручной способ, поскольку запускать интерактивный терминал напрямую проще, чем через Gradle. Для run настроить standardInput=System.`in`, workingDir=rootProject.projectDir, --console=plain. Launcher из примера также вызывается из корня репозитория. stdout/stderr и перенаправленный stdin — UTF-8; интерактивный ввод — System.console().reader() с кодовой страницей консоли, fallback без Console — UTF-8. Приглашения flush, EOF не равен пустой строке.

Проверено при apply: CP65001 на интерактивном вводе этой Windows-машины превращает русские буквы в U+0000 даже через Java Console. Раздельные InputEncoding=CP866 и OutputEncoding=UTF8 устраняют проблему; перенаправленный поток остаётся UTF-8. Это настройка терминального адаптера, не изменение правил или метрики ядра.

В console-game/README.md дать проверенные команды, например после реализации:

```powershell
chcp 65001 > $null
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
[Console]::InputEncoding = [System.Text.Encoding]::GetEncoding(866)
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
./gradlew.bat -PcoreOnly=true :console-game:test :console-game:installDist
./console-game/build/install/console-game/bin/console-game.bat
# Другой файл/профиль:
./console-game/build/install/console-game/bin/console-game.bat --db 'C:\path with spaces\cities-ru.sqlite' --difficulty medium
# Альтернативный запуск через Gradle:
./gradlew.bat -PcoreOnly=true :console-game:run --console=plain
```

На apply проверить реальные имена launcher/tasks, чтение интерактивного stdin и перенаправленного UTF-8 потока; не считать один assemble доказательством работоспособного диалога.

## Risks / Trade-offs

- [Омоним автоматически выбран неверно географически] → осознанное упрощение пользователя; первый вариант стабилен, игровые ограничения не отключаются.
- [Отказ Confirm оставляет AwaitingChoice] → обязательный CancelChoice с актуальной revision/token и отдельный тест недоступного первого кандидата.
- [Preflight незаметно пропускает fuzzy] → lookup-spy, который падает на findSimilar, и сценарий опечатки рядом с настоящим именем.
- [JDBC-пример не содержит rank] → самостоятельный loader с CityGameplayData, golden fixture и проверкой очков через реальный движок; benchmark не менять.
- [Консоль/Gradle съедают ввод или искажают кириллицу] → основной launcher installDist, явный UTF-8 и smoke stdin/EOF в Windows.
- [Default path зависит от cwd] → запуск из корня, --db для других директорий, понятная ошибка с разрешённым путём.
- [Дублируется часть маппинга] → небольшой изолированный loader; общую библиотеку выделять отдельным изменением при реальной необходимости.

## Migration Plan

Миграций данных нет. Зарегистрировать новый модуль, собрать launcher и пользоваться существующим SQLite. Откат — убрать модуль/include. app, game-core, исходная база, схемы/индексы, benchmark и общий план остаются прежними; изменения этапа 7, уже присутствующие в рабочей папке, не откатывать.
