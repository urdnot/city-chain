# cities-db-human-sanity-check — результат

Добавлены ровно три @Test: difficulty1, difficulty2 и difficulty3 в
`catalog-tool/src/test/kotlin/com/example/citygame/catalog/CitiesDbHumanSanityCheckTest.kt`.
Каждый читает сохранённые оценки canonical ru-имён и печатает верхние/нижние
50 городов своего уровня с ID, названием, страной и familiarityRank.
Равные F упорядочиваются по cityId. Проверяются размер, уникальность,
принадлежность уровню, допустимые данные и порядок обеих выборок.

Добавлена отдельная задача `:catalog-tool:catalogSanityTest`: stdout включён,
UTF-8, один test fork, выполнение при каждом запуске без build cache.
Путь задаётся через -PcatalogDb; стандартный — итоговая stage3-difficulty-v1.
Новый класс исключён из обычного test. Production-код, база, формула и пороги
не изменялись. Команды и пути результатов добавлены в README утилиты.

## Выполненные проверки

Из корня проекта, PowerShell с JAVA_HOME на JDK 21 Android Studio:

```powershell
.\gradlew.bat -PcoreOnly=true :catalog-tool:test :catalog-tool:catalogSanityTest --console=plain
```

Код 0: обычные 25 тестов (18 CatalogTest и 7 RankingTest) прошли без ошибок;
три новых теста прошли отдельно. XML обычной задачи не содержит нового класса.
Для базы stage3-difficulty-v1 получено 6 блоков по 50, всего 300 строк данных.
Русские названия читаемы в консоли, XML и HTML, оценки печатаются без округления.

Выполнены отдельно все три команды с `--tests`:

```powershell
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty1' --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty2' --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty3' --console=plain
```

Каждая дала 1 passed и 100 строк своего уровня. difficulty1 запущен повторно
без изменения кода: задача снова выполнилась и напечатала 100 строк.

Через -PcatalogDb и фильтр difficulty1 проверены три ожидаемых отказа:

- Отсутствующий файл: failure с полным путём и подсказкой; файл не создан.
- SQLite с неподходящей схемой: failure с контекстом пути/сложности и причиной
  no such table, без частичного списка.
- Отдельная временная SQLite с 49 canonical ru-городами уровня 1: failure
  «требуется не менее 50 … доступно 49», без skip и укороченного вывода.

Это отдельные запуски существующего теста, дополнительных постоянных @Test
не добавлено. Логи и XML отказов сохранены локально в
`catalog-tool/build/sanity-verification/negative-456e5ff1e5f447d39a1c0cbf7c70e5b9/`.
Фикстуры не затрагивают настоящую игровую базу.

После отрицательных проверок выполнен итоговый общий запуск с явным
абсолютным -PcatalogDb к stage3-difficulty-v1: 3 passed, 0 failures/errors/skipped,
6 блоков и 300 строк. Текущий HTML/XML поэтому содержит успешный полный вывод,
а не последний отрицательный или отфильтрованный запуск.

## Где смотреть списки

Пути относительно корня проекта:

- `catalog-tool/build/reports/tests/catalogSanityTest/index.html` — полный
  HTML-отчёт; открыть класс тестов и его Standard output.
- `catalog-tool/build/test-results/catalogSanityTest/TEST-com.example.citygame.catalog.CitiesDbHumanSanityCheckTest.xml`
  — stdout всех трёх тестов.
- `catalog-tool/build/sanity-verification/final-full-run.log` — полный вывод
  последнего успешного запуска консоли.

SHA-256 игровой базы до/после совпал:
`96ae16677e03906cb5052a2a8f0535464ec1a832624bc3c47e1c3d4a3df89211`.
База открывается через существующий read-only доступ. Списки предназначены
для человеческой оценки; успешные assertions не означают автоматического
подтверждения узнаваемости городов.
