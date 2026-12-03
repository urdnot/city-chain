# Игровое ядро CityGame

## Игровые режимы

Easy использует класс 1, Medium — классы 1 и 2, Hard — весь каталог. Игрок может назвать любой допустимый город. Подсказка на Easy сначала ищет среди кандидатов Medium, затем Hard. На Medium, Hard и после продолжения выполняется один поиск на Hard.

Для добровольной сдачи нужны одновременно очки и правильные ходы. Пары заданы в game_rules.xml и по умолчанию равны 6600/17, 9900/25 и 16500/41. После продолжения действует Hard без повторной сдачи. Если вариантов ответа на Hard нет, игра завершается.

`AICandidate` содержит только cityId, canonicalName и CityGameplayData, без
ссылки на полную City. Источник данных может перебирать кандидатов без
материализации всех городов; движок получает имя/модель выбранного города через
PlayerCitiesLookup. Конструктор из City извлекает нужные скаляры для JVM-источников.
CatalogName.fromStored предназначена для квалифицированного неизменяемого
хранилища: сохраняет доверенные ключи/буквы, проверяя базовые инварианты модели.
Алгоритмы выбора AI и разрешения имён не зависят от конкретного хранилища.

Чистый Kotlin/JVM-модуль. Приложение будет зависеть от ядра; обратная зависимость,
Android, Compose, Room и реальные каталоги в production classpath ядра запрещены.

## Поиск города — этап 4

Порт `domain.search.PlayerCitiesLookup` хранит язык и версию снимка, возвращает
все точные/нечёткие совпадения и находит конкретный вариант имени по cityId и
playedName. `InMemoryPlayerCitiesLookup` — эталон: принимает список существующих
City, готовит ключи один раз и не читает SQLite. Непригодные имена/повторные ID
считаются ошибкой подготовки. Коллекции результатов защищены от внешних изменений.

```kotlin
val city = City("petersburg", mapOf(GameLanguage.Russian to
    CityNames("Санкт-Петербург", listOf("Питер"))))
val lookup = InMemoryPlayerCitiesLookup(listOf(city), "catalog-4")
val resolver = CityNameResolver(lookup)
val result = resolver.resolve("Питер") as NameResolution.Exact
val name = result.candidates.single().name
// name.playedName == "Питер", name.canonicalName == "Санкт-Петербург"
```

Типы поиска находятся в `com.example.citygame.domain.search`, модели — в
`com.example.citygame.domain.model`. Resolver ограничивает исходный ввод
100 UTF-16 единицами и использует нормализацию этапа 2: пробелы/дефисы внутри
имени сохраняются. NameResolution: Invalid(reason), NoMatch, Exact(candidates)
или Fuzzy(candidates), у найденных результатов есть matchKind.

Exact включает canonical и алиасы, объединяет их по ID, возвращает все точные
омонимы. Если несколько имён одного города имеют одинаковый ключ, приоритет:
точное совпадение исходной строки, canonical, стабильное имя. Данные City не
переписываются ради алиаса. В примере выше дальнейшие игровые буквы будут по
"Питер", а не по "Санкт-Петербург".

Fuzzy выполняется только при отсутствии exact: <=3 символов ключа — без fuzzy,
4–7 — одна правка, от 8 — две. Обычный Левенштейн, без специальной операции
перестановки: она может стоить две правки. Используются разница длин, полоса
DP и ранний выход. Метрика возвращает WithinLimit(distance) или ExceedsLimit.
Кандидаты не фильтруются по первой букве, сложности игры или известности;
для каждого ID берётся минимальное расстояние по именам. Порядок: distance,
canonical normalizedKey, cityId; лимит пяти применяется после объединения ID.
Fuzzy возвращает список, не принимает первый вариант автоматически. UI сможет
показать его как подсказку. Скорость на устройстве измеряется позднее; смена
метрики/индексов требует сравнения с этой эталонной реализацией.

Корпус примеров находится в `src/test/resources/stage4/typo-corpus.tsv`:
пропуски/замены/перестановки, первая буква, Unicode и отрицательные случаи.

## Проверка ввода — этап 4

`domain.validation.PlayerMoveValidator` проверяет кандидата, но не меняет партию.
Ему передаются CityNameResolver и rulesVersion, совпадающая с SessionConfig.
ValidationContext содержит неизменяемый GameSession и requestRevision >= 0.
Язык и catalogVersion также должны совпадать с lookup. Ввод допустим только
в HumanTurn; новая партия начинается с AppTurn, как и раньше.

```kotlin
val validator = PlayerMoveValidator(resolver, "rules-4")
val context = ValidationContext(session, requestRevision = 1) // session в HumanTurn
when (val result = validator.validate("Питер", context)) {
    is ValidationResult.AcceptedCandidate -> {
        val candidate = result.candidate
        // candidate.playedName, canonicalName, nameKind, firstLetter,
        // nextLetter и letterRange (относительно playedName).
    }
    is ValidationResult.Suggestions -> {
        // matchKind == Fuzzy, упорядоченный список result.candidates.
        // UI может показать первый как подсказку, но выбор делает пользователь.
        val chosenId = result.candidates.first().cityId // пример явного выбора
        val checked = validator.confirm(result.pending, chosenId, context)
    }
    is ValidationResult.Ambiguous -> {
        // Все точные омонимы, у каждого candidate.eligibility.
        // После выбора ID: validator.confirm(result.pending, выбранныйID, context).
    }
    is ValidationResult.Rejected -> {
        // UI локализует result.reason.
    }
}
```

Типы проверки находятся в `com.example.citygame.domain.validation`.
Точный допустимый алиас не требует замены/подтверждения canonicalName:
если требуется `п`, ввод «Питер» проверяется по `п`, следующая буква будет `р`.
Факт повтора проверяется по cityId, поэтому другой алиас использованного
города запрещён; отдельный ID с таким же названием остаётся отдельным городом.
Недопустимое точное совпадение не подменяется нечётким. У вариантов омонимов
и fuzzy есть Available либо Unavailable(reason), чтобы не скрывать причины.
Сложность сессии не ограничивает поиск городов человека.

Причины: WrongTurn(actual), CatalogMismatch(expected,actual),
RulesMismatch(expected,actual), UnsupportedLanguage(expected,actual),
InputTooLong(maximum), InvalidName(NameIssue), NoMatch, CityAlreadyUsed(cityId),
WrongFirstLetter(expected,actual), StaleChoice, InvalidChoice. Сейчас язык
GameLanguage содержит только Russian; проверка языка предусмотрена в контракте
без добавления фиктивного второго языка.

PendingSelection связан с sessionId, config, полной историей/status и ревизией
запроса. При смене текста, отмене, новом запросе вызывающий слой обязан повысить
requestRevision. confirm отвергает устаревший контекст до проверки выбранного ID,
не принимает ID вне списка и заново проверяет каталог/имя и допустимость. Повторный
confirm при том же контексте детерминирован; токен не «потребляется», принятие
хода ровно один раз будет обязанностью будущего движка.

AcceptedCandidate не является Move: здесь не начисляются очки и не добавляется
история, отсутствует новый статус AwaitingChoice. Существующий Move хранит
canonicalName и проверяет диапазон относительно него. Для будущего хранения
сыгранного алиаса потребуется отдельное совместимое расширение истории/движка.
Нельзя подменять City или передавать диапазон алиаса как диапазон canonicalName.
На этапе 4 существующие модели не меняются. Асинхронное выполнение вне UI и
отображение подсказок принадлежат будущему вызывающему слою.

## Сборка и тесты

Из корня проекта, JDK 21 (для стандартной установки Android Studio на Windows):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :game-core:test --rerun-tasks
.\gradlew.bat :game-core:test :app:testDebugUnitTest :app:assembleDebug
```

`coreOnly=true` исключает конфигурацию app и потребность в Android SDK. Без свойства
или с `coreOnly=false` подключены оба модуля. Другие значения отклоняются.
Для полной сборки нужны SDK 36.1 и локальный sdk.dir. Доступ к загрузкам и общему
кэшу Gradle может потребоваться в обоих режимах; offline-режим не гарантируется.
Целевой байткод Java/Kotlin — 11, JDK выполнения — 21.

## Конфигурация

`SessionConfig` содержит язык, одну из Easy/Medium/Hard и непустые версии
правил/каталога. Идентификатор сессии передаёт вызывающий код. Случайность, часы и
глобальные настройки ядру для создания данных не нужны.

## Контракт доверенных данных

`GameSession.newGame(sessionId, config)` создаёт пустую сессию с очередью App.
`withAcceptedHistory(moves, result?)` строит следующий снимок той же сессии из полной
подготовленной истории; существующий префикс нельзя изменить или удалить.
Завершённый снимок продолжить нельзя. Все коллекции имеют защитные копии и
неизменяемые представления, включая вложенные имена/алиасы.

Фабрика проверяет только структуру: порядок App/Human, уникальные ID, язык,
диапазоны и очки. Буква и очки уже переданы вызывающим кодом. Успешное построение
не подтверждает корректность пользовательского ввода: языковые правила вызываются
отдельно, поиск и формула очков появятся в следующих этапах. ID разных городов с одинаковым именем пока
не склеиваются и не запрещаются. City и CityNames сравниваются по всем значениям,
а игровые повторы определяются по ID.

Счёт человека и usedCityIds выводятся из истории. App получает 0, сумма очков
неотрицательна и не переполняет Long. Результат содержит типизированную причину;
победитель и следующий участник не задаются независимыми полями.

## Состояния и переходы

Таблица описывает снимки для будущего движка; обработчиков пользовательских команд
в этом модуле пока нет. Фаза определяется историей и результатом, а не отдельным
изменяемым значением. `requiredFirstLetter` берётся из последнего Move и остаётся
доступной в Finished для просмотра истории; `nextPlayer` в Finished равен null.

| До | Подготовленные данные | После |
| --- | --- | --- |
| Новая сессия | Пустая история | AppTurn, 0 очков, нет требуемой буквы |
| AppTurn | Добавлен Move App | HumanTurn, счёт прежний |
| HumanTurn | Добавлен Move Human | AppTurn, счёт увеличен на points |
| HumanTurn | Отклонённый ввод (позже) | Прежний снимок |
| HumanTurn | HumanSurrendered | Finished(AppWon), история/счёт прежние |
| AppTurn после Human | AiNoMoves / AiVoluntarySurrender | Finished(HumanWon) |
| Любое активное | Abandoned | Finished без победителя |
| Finished | Попытка продолжения | IllegalArgumentException, старый снимок сохранён |

Причины сдачи здесь только хранятся и структурно согласуются с очередью; наличие
AI-ходов или вероятность сдачи не вычисляются. Пустой стартовый AI-каталог не
моделируется победой человека. Ничья и AwaitingChoice пока не определены в API.

`GameSession` заменяет прежний `GameState`; source compatibility старых
конструкторов не сохраняется. Сериализации и миграции пользовательских данных
сейчас нет. `GameSessionTest` сохраняет смысл прежних тестов порядка/игроков/ID,
но начинает последовательность ходом приложения.

## Русские имена и игровые буквы

Пакет `com.example.citygame.domain.language` содержит:

- `RussianCityNameNormalizer.normalize(input)` → `NameNormalizationResult`:
  `Success(key)` или `InvalidName(issue)`.
- `RussianCityLetterRules.firstSymbol(displayName)` → `CitySymbolResult`.
- `LastSymbolPolicy.lastSymbol(displayName)` реализован в `RussianCityLetterRules`.
  Результат: `Found(letter, range)`, `InvalidName(issue)` или `NoPlayableLetter`.

Причины `NameIssue`: `EmptyInput` (пустая строка или только разрешённые пробелы),
`NoRussianLetters` (разделители без букв), `UnsupportedCharacter(range)` (первый
недопустимый исходный сегмент). Ошибки входа возвращаются как значения, не как
исключения. `NoPlayableLetter` — отдельный случай: буквы есть, но все относятся
к исключениям конца, например `ЬЪЫЙ`. Ключ такого имени нормализуется успешно.

Нормализатор создаёт отдельный поисковый ключ: NFC, нижний регистр независимо от
локали, ё → е; й остаётся й. Он обрезает/схлопывает разрешённые пробелы, приводит
дефисы к `-` и убирает пробелы вокруг них. Дефисы и пробелы между словами не
удаляются; повтор `--` не исправляется. CityNames и исходная строка не меняются.

| Исходное имя | Ключ | Первая | Последняя |
| --- | --- | --- | --- |
| Москва | москва | м | а |
| Тверь | тверь | т | р |
| Алматы | алматы | а | т |
| Великий | великий | в | и |
| Йошкар-Ола | йошкар-ола | й | а |
| Набережные Челны | набережные челны | н | н |
| Ростов - на - Дону | ростов-на-дону | р | у |
| Аё (синтетическое) | ае | а | е |

Первая буква пропускает только разрешённые разделители. Последняя идёт с конца и
пропускает всю цепочку ь/ъ/ы/й и разделителей. Для обеих операций сначала
проверяется **всё** имя: `Москва!` не превращается в успешный результат.

Точный допустимый набор:

- Буквы А–Я/а–я и Ё/ё; также канонически эквивалентные записи е + U+0308 и
  и + U+0306 (с учётом регистра). Чужая кириллица и латинские похожие буквы запрещены.
- Пробелы: U+0009–U+000D, U+0020, U+00A0, U+1680, U+2000–U+200A,
  U+2028, U+2029, U+202F, U+205F, U+3000.
- Дефисы: U+002D, U+2010, U+2011. Тире U+2013/U+2014, минус U+2212,
  мягкий перенос U+00AD, U+200B, апострофы, точки, цифры и emoji дают ошибку.

Диапазон `[startInclusive,endExclusive)` относится к **переданной исходной строке**
в UTF-16, а не к ключу. У `  Тверь  ` р имеет диапазон `[5,6)`. У синтетического
`Аё` е имеет `[1,2)`, у `Ае\u0308` (е плюс реальный комбинируемый знак) — `[1,3)`:
подсвечивается весь исходный сегмент. Первая `И\u0306` даёт й с диапазоном `[0,2)`.

Для подготовки доверенного хода сначала вычислите результат политики по тому же
каноническому имени, которое хранится в CityNames, затем явно передайте Found.letter
и Found.range в Move. Фабрика Move не вызывает политику автоматически и не проверяет
существование города. Результаты без Found нельзя подменять фиктивной буквой.

Эти операции не ищут город, не исправляют опечатки/раскладку, не принимают алиасы,
не объединяют ID и не определяют игровые очки. Успешный ключ означает только
лексически допустимую запись. Поиск и работа с коллизиями ключей — следующие этапы.

## Метаданные каталога и наборы AI — этап 5

CityGameplayData (domain.catalog) хранит переданные difficulty и familiarityRank
по cityId/языку. Это показатели готового каталога; население, расстояния и featureCode
ядро не пересчитывает. AICandidate объединяет существующую City с этими данными.

CityGameplayLookup.find(cityId) возвращает показатели или null при отсутствии;
нулевая известность не подставляется. Источник имеет language и catalogVersion.
InMemoryAICitiesStore реализует этот lookup и AICitiesStore над одной защитной
копией входа. Он проверяет ID, дубликаты, диапазоны и пригодность canonical-имени.

Пример подготовки (импортировать domain.catalog.* и domain.model.*):

```kotlin
val language = GameLanguage.Russian
val city = City("petersburg", mapOf(language to
    CityNames("Санкт-Петербург", listOf("Питер"))))
val data = CityGameplayData(city.id, language, difficulty = 2, familiarityRank = 0.5)
val aiStore = InMemoryAICitiesStore(listOf(AICandidate(city, data)), "catalog-5")
check(aiStore.find(city.id) == data) // тот же ID и для сыгранного "Питер"
aiStore.visitCandidates(AICandidateQuery('с', 2)) { candidate ->
    check(candidate.canonicalName == "Санкт-Петербург")
}
```

visitCandidates синхронно вызывает обработчик для canonical-имён языка с
difficulty <= maxCityDifficulty и требуемой первой игровой буквой. null вместо
буквы означает первый ход; алиас не создаёт дополнительного кандидата. Ошибки
источника/обработчика распространяются. Адаптер владеет ресурсами в течение вызова
и не удерживает callback после возврата; Android-адаптер появится на этапе 7.

DifficultyProfile.forDifficulty явно сопоставляет Easy/Medium/Hard
порогам 1/2/3. Человеческий поиск этими порогами не ограничивается. Метаданные
и порт не меняют City, Move, SessionConfig, GameSession и PlayerCitiesLookup.

## Очки — City Scoring v1

PlayerScoreCalculator (domain.scoring) принимает только сохранённый конечный
familiarityRank в [0,1] и возвращает Long. Неверный F вызывает
IllegalArgumentException, значения не ограничиваются диапазоном молча.

```text
rawPoints = 20 + 80 * (1 - F)^1.5
points = 10 * roundHalfUp(rawPoints / 10)
city_scoring_version = PlayerScoreCalculator.VERSION = 1
```

Половина округляется вверх, награда 20–100 с шагом 10. Для
F=1/.9/.8/.7/.6/.5/.4/.3/.2/.1/0 результаты:
20/20/30/30/40/50/60/70/80/90/100.
Например, PlayerScoreCalculator.calculatePoints(0.5) == 50L.

Имя/алиас, режим игры, скорость и серия ответов не являются входами формулы.
Повторный вызов лишь вычисляет награду; калькулятор не принимает ход, не проверяет
повтор города, не обновляет сессию и не пересчитывает уже выданные Move.points.
Будущий движок применит награду ровно один раз после принятия человеческого хода.
Версия доступна из политики; SessionConfig и сохранение рекордов здесь не меняются.

## Выбор хода AI — этап 5

AIMovePlanner (domain.ai) использует Weighted Reservoir Sampling: вес
0.1 + 0.9 * F², один последовательный обход visitCandidates.
Каждый used cityId пропускается до веса и случайности; первый допустимый
кандидат выбирается без RNG, каждый следующий заменяет его при
u < w / totalWeight. RandomSource возвращает конечное u в [0,1);
нарушение контракта вызывает IllegalArgumentException. KotlinRandomSource
адаптирует kotlin.random.Random, в тестах можно передать заданную последовательность.

Продолжение примера каталога, с импортом domain.ai.*:

```kotlin
val used = hashSetOf<String>()
val planner = AIMovePlanner(aiStore, RandomSource { 0.25 })
val candidate = planner.chooseMove(Difficulty.Medium, requiredFirstLetter = null, usedCityIds = used)
check(candidate?.canonicalName == "Санкт-Петербург")
// Записать ход и обновить used должен будущий движок, не planner.
```

chooseMove возвращает AICandidate?; null означает успешное исчерпание
допустимого набора. Ошибки источника/случайности распространяются, даже если
ранее уже был предварительно выбран кандидат. Они не означают победу человека.

Время O(K), дополнительная память выбора O(1), без учёта буферов источника
и HashSet использованных ID. Сам reference-каталог хранится в памяти с O(N)
подготовкой; на каждый выбор новый список не создаётся. Для ожидаемого O(1)
contains передавайте HashSet; не изменяйте used set конкурентно во время обхода.
Callback синхронный; будущий SQL-адаптер сможет закрыть Cursor внутри вызова.
Ядро не задаёт Android-поток, не сортирует выдачу и не делает повторных обходов.

При одинаковом порядке и последовательности RNG выбор воспроизводим.
Один seed не обещает тот же город при ином порядке SQL-выдачи; распределение
по весам от порядка не меняется. Измерения на устройстве относятся к этапу 7.

## Добровольная сдача AI — этап 5

AISurrenderPolicy.shouldSurrender(difficulty, humanScore, humanCorrectMoves,
voluntarySurrenderEnabled) — чистое Boolean-решение. Отрицательный счёт/число
ходов вызывают IllegalArgumentException при отключённой проверке.

Оба порога обязательны и включительны: Easy >=6600 очков и >=17 правильных ходов,
Medium >=9900 и >=25, Hard >=16500 и >=41. После первой победы повторной добровольной сдачи нет.
Ориентиры 10/15/25 минут не являются таймером; случайность не участвует.

На очередном AI-ходе будущий движок сначала вызовет эту политику, передав число
только принятых ходов человека. При true он предложит победу/завершение/продолжение
вместо выбора города. После продолжения он передаст voluntarySurrenderEnabled=false.
Эти переходы и хранение победы ещё не реализованы: политика не меняет GameSession.

Важно различать:

- false политики — добровольная сдача не рекомендуется;
- null планировщика — успешно проверены кандидаты, допустимого города нет
  (вынужденное отсутствие ходов возможно и на Hard);
- исключение источника — ошибка, требующая обработки, а не победа.

Сохранение рекордов и доска лучших N результатов относятся к следующим этапам.

## Модели движка — этап 6

Move.playedName хранит принятое написание, canonicalName сохраняет каноническое.
По умолчанию playedName равен canonicalName; существующие конструкторы работают.
Диапазон LetterRange относится к playedName: для алиаса «Город Тверь» это [9,10),
а для «Тверь» — [3,4). Имя должно принадлежать City текущего языка; модель не
пересчитывает букву, поиск или очки. При copy с заменой города укажите его playedName.

SessionConfig.scoringVersion по умолчанию 1, отдельна от rulesVersion/catalogVersion.
GameSession.humanCorrectMoves и humanScore/usedCityIds выводятся из принятой истории;
ошибочные попытки и AI-ходы в humanCorrectMoves не входят.

GameSession.revision отслеживает принятые команды движка. У доверенных legacy-фабрик
по умолчанию 0. AwaitingChoice хранит неизменяемую выдачу и ChoiceToken,
AwaitingFinishOrContinue — ожидание решения после добровольной победы.
В этих фазах nextPlayer=null: обычный ввод запрещён.
humanVictory фиксирует достигнутую победу; continuedAfterVictory разрешает дальнейшую
цепочку без добровольной сдачи. Это ещё не терминальный GameResult.
completionReason описывает окончание партии отдельно от причины победы.

Finished окончателен: ни engine-переход, ни withAcceptedHistory его не открывают.
Legacy-фабрика сохраняет префикс/победу и не подменяет доверенную историю в движке.

## Команды GameEngine — этап 6

GameEngine (domain.engine) владеет одной партией в RAM и получает PlayerCitiesLookup,
CityGameplayLookup, AICitiesStore, RandomSource и поддерживаемую rulesVersion.
Источники уже подготовлены; движок не открывает SQLite и не запускает фоновых задач.
Каждой новой партии соответствует новый экземпляр. snapshot() до start возвращает null.

Команды EngineCommand передаются в execute; удобные именованные методы делегируют ему.
Header содержит commandId, sessionId и expectedRevision. Start требует ревизию 0:
```kotlin
val header = CommandHeader("start-1", "session-1", 0)
val result = engine.execute(EngineCommand.Start(header, config))
val snapshot = (result as EngineResult.Applied).snapshot
check(snapshot.revision == 1L) // первый AI-ход уже принят
```

Перед первым выбором проверяются язык/версия всех портов, rulesVersion и scoringVersion.
Первый ход не ограничен буквой. Пустой старт — InitialCatalogEmpty, не победа человека.
Ошибочный запуск не публикует сессию, его ID можно повторить после устранения причины.

Applied содержит новый неизменяемый снимок и события. AlreadyApplied возвращает
текущий снимок без повторных событий/вызовов зависимостей. Rejected описывает отказ
по контексту/правилам, Failed — несовместимость/целостность или ошибку источника/RNG.
Применённый commandId запоминается вместе с видом/содержимым/исходной ревизией.
Изменённое содержимое с тем же ID даёт CommandIdConflict. Запоздалый повтор не
откатывает более новую сессию. Неудачные команды не занимают ID.

Все вызовы сериализованы JVM-монитором; синхронный повторный вход из callback
получает Busy. Callback не видит промежуточного опубликованного состояния.
Android-координатор позднее будет вызывать движок вне UI-потока.

## Человеческий ввод и выбор кандидата — этап 6

Submit допустим в HumanTurn. AcceptedCandidate читает rank через CityGameplayLookup,
создаёт один Move и переводит в AppTurn; при ошибке метаданных весь снимок остаётся
прежним. Suggestions/Ambiguous переводят в AwaitingChoice без очков и возвращают
pendingChoice с кандидатами и токеном, сохраняя порядок/статусы этапа 4.

```kotlin
val submitted = engine.execute(EngineCommand.Submit(
    CommandHeader("input-1", snapshot.sessionId, snapshot.revision), "Афини"))
val waiting = (submitted as EngineResult.Applied).snapshot
val choice = requireNotNull(waiting.pendingChoice)
val confirmed = engine.execute(EngineCommand.Confirm(
    CommandHeader("confirm-1", waiting.sessionId, waiting.revision),
    choice.token, choice.candidates.first().cityId))
```

Первый кандидат сам не принимается. Перед выбором вызывающая сторона должна
предложить пользователю варианты; код выше показывает только форму команды.
CancelChoice(header, token) очищает выбор и возвращает HumanTurn без изменения истории.

Выбор открыт на ревизии r+1, а его внутренний ValidationContext описывает исходную
HumanTurn на r. Движок проверяет текущий токен/принятую историю/конфигурацию/победу
и передаёт существующему validator.confirm сохранённый исходный контекст.
Проверка sameSnapshot валидатора не ослабляется; имя перечитывается при подтверждении.
Отмена/новый выбор меняют токен, прежний уже неприменим. Ошибка оставляет выбор
доступным для повтора или отмены; обычный ввод в AwaitingChoice запрещён.

## AI-ход и достижение победы — этап 6

MakeAiMove допустим только в AppTurn. Сначала проверяется добровольная сдача
по счёту и принятым человеческим ходам. При true публикуются humanVictory и
AwaitingFinishOrContinue, без обращения к AI-store/RNG; result ещё null.
После продолжения выигранной партии проверка добровольной сдачи пропускается.

Иначе выполняется один взвешенный выбор. Для результата проверяются canonical-имя
общего каталога, язык/ID/показатели, требуемая буква, used IDs и порог AI.
Географические nullable-поля разных представлений City могут различаться.
Неправильный кандидат — CatalogInconsistent, повторного случайного выбора нет.

Успешный null в начатой партии означает AiNoMoves и Finished с победой человека.
Пустой первый набор при start — ошибка конфигурации, а исключение источника/RNG —
Failed; ни то ни другое не означает победу. HumanVictoryAchieved выдаётся один раз,
SessionFinished содержит окончательные score/result/completionReason.
Формула/веса/пороги этапа 5 сохранены.

## Продолжение и окончательное завершение — этап 6

После HumanVictoryAchieved(AiVoluntarySurrender) снимок находится в
AwaitingFinishOrContinue. finishSession(header) завершает игру с текущим счётом.
continueAfterVictory(header) выполняет отложенный AI-ход в одной атомарной команде:
сохраняет победу/цепочку/used IDs/очки, ставит continuedAfterVictory и возвращает
HumanTurn либо Finished/AiNoMoves. Дополнительный makeAiMove сразу после успешного
продолжения не нужен и отклоняется по фазе. Ошибка оставляет прежнее решение
доступным, идентичный успешный повтор не выбирает второй город.

```kotlin
val won = requireNotNull(engine.snapshot())
val continued = engine.continueAfterVictory(
    CommandHeader("continue-1", won.sessionId, won.revision))
val playing = (continued as EngineResult.Applied).snapshot
// Далее обычные submitHumanMove / makeAiMove; награда остаётся City Scoring v1.
val latest = requireNotNull(engine.snapshot())
val finished = engine.finishSession(
    CommandHeader("finish-1", latest.sessionId, latest.revision))
```

После победы finishSession и surrenderHuman доступны в любой активной фазе,
включая выбор кандидата и ожидание AI; победа сохраняется. До победы finishSession
недоступен: сдача человека на его ходе/при выборе даёт AppWon, abandonSession
оставляет партию без победителя. После победы abandonSession сохраняет выигрыш
в последнем RAM-снимке, но completionReason=Abandoned отличает его от явного окончания.

При позднем исчерпании GameResult сохраняет исходную причину победы, а
completionReason=AiNoMoves описывает окончание цепочки. SessionFinished содержит
полный итоговый счёт, включая очки после победы. Finished никогда не возобновляется.
Новый экземпляр ничего не восстанавливает. Движок не показывает диалоги, не просит
имя игрока и не сохраняет рекорд: эти действия принадлежат следующим этапам.

## Продолжение после победы (этап 13)
Отсутствие ходов на Easy/Medium даёт AiLevelExhausted и AwaitingFinishOrContinue. Continue переводит эффективную сложность AI на Hard уже для первого ответа; SessionConfig сохраняется. На Hard отсутствие ходов завершает партию. История, использованные ID, счёт и достигнутая причина победы сохраняются. Пороги добровольной сдачи и формула очков прежние.
