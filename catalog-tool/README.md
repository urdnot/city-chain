# Каталог городов — этап 3

Отдельная JVM-утилита создаёт SQLite для игры из уже скачанных файлов
`geo-names/cities5000.txt` и `geo-names/alternateNamesV2.txt` в корне проекта.
Android SDK и эмулятор не нужны. Для сборки нужна JDK 21 и Gradle Wrapper;
первая сборка может получать зависимости. Сам импорт работает локально.

## Сборка и выпуск

Из корня проекта в PowerShell (путь к JDK можно заменить своим):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :game-core:test :catalog-tool:test :catalog-tool:installDist
$root = (Get-Location).Path
$bin = Join-Path $root 'catalog-tool/build/install/catalog-tool/bin'
& "$bin/catalog-tool.bat" build `
  --cities "$root/geo-names/cities5000.txt" `
  --alternate-names "$root/geo-names/alternateNamesV2.txt" `
  --centers "$bin/cultural-centers.tsv" --model "$bin/model.properties" `
  --name-overrides "$bin/name-overrides.tsv" `
  --catalog-version stage3-v1 --output-dir "$root/catalog-tool/build/catalog/stage3-v1"
& "$bin/catalog-tool.bat" validate --input "$root/catalog-tool/build/catalog/stage3-v1/cities-ru.sqlite"
```

Все пути передаются явно; launcher можно вызывать из любой папки. `--help`
показывает команды. Успех — код 0, ошибка — код 1. Каждый output-dir должен
быть новым. При ошибке папка `.incomplete-*` остаётся для диагностики и не
считается выпуском. Входные файлы не изменяются. Выходы в build/ не включаются
в Git; скачанные исходники утилита не дублирует.

## Настройка и пересчёт

В `bin/` рядом с launcher находятся редактируемые UTF-8-файлы:

- `cultural-centers.tsv`: language, centerId, name, latitude, longitude,
  разделённые табуляцией, с заголовком. Начальные ru-центры: Москва, Краснодар,
  Владивосток. Можно менять координаты, добавлять и удалять центры; для ru
  должен остаться хотя бы один. centerId уникален внутри языка.
- `model.properties`: веса, радиус Земли, масштаб расстояния, опорные
  значения населения, статусы и пороги сложности. Синтаксис `ключ=число`,
  комментарии начинаются с `#` или `!`. Дубли и неизвестные ключи отвергаются.
  Новые `status.CODE` допустимы. Веса неотрицательные, сумма 1; статусы [0,1].
  Пороги строго упорядочены. Значения NaN/Infinity запрещены.
- `name-overrides.tsv`: необязательные исправления существующих ru-имён,
  столбцы alternateNameId, cityId, displayName, reason. Не добавляет переводов
  или городов, не отменяет языковые правила/исторические флаги. Неизвестные ID,
  повторы и пустая причина — ошибка. Пример поставляется пустым с заголовком.

Исходные версии настроек находятся в корне catalog-tool/. Повторный installDist
может восстановить их значения в bin/; сохраняйте ручные настройки отдельно
или редактируйте исходные версии до сборки.

Стандартная модель: `F=clamp(.35*S+.20*D+.45*P,0,1)`,
`D=exp(-dMin/1800)`, haversine R=6371 км,
`P=clamp(ln(N/5000)/ln(2000),0,1)`.
S: PPLC=1, PPLA=.75, PPLA2=.50, PPLA3=.35, PPLA4=.30, PPL=.25,
остальные (включая PPLA5) = .25. Берётся ближайший центр языка.
Difficulty: 1 [0.6,1]; 2 [0.4585,0.6); 3 [0.288127,0.4585); 4 [0,0.288127).
Классификация по исходному Double, без округления.

Эти пороги заменяют прежние 0.4/0.1 согласно `correct-difficulty-ranges`.
Калибровка выполнена по базовому stage3-v1: канонические ru-имена сортируются
по убыванию familiarityRank, по одному на город, без алиасов. После первых
595 городов (F>=0.6) границы выбраны после позиций 2995 и 12995.
Распределение: 595 / 2400 / 10000 / 20396 городов. На других данных оно может
измениться: квоты автоматически не поддерживаются, одинаковые F не разделяются.
Выпуск с этими порогами: `build/catalog/stage3-difficulty-v1/cities-ru.sqlite`;
его создают командой recalculate из stage3-v1 с новым catalog-version.
Исторические базы и отчёты stage3-v1/v2 описывают прежние настройки.

После изменения центров или модели выпустить новую базу:

```powershell
& "$bin/catalog-tool.bat" recalculate `
  --input "$root/catalog-tool/build/catalog/stage3-v1/cities-ru.sqlite" `
  --centers "$bin/cultural-centers.tsv" --model "$bin/model.properties" `
  --catalog-version stage3-v2 --output-dir "$root/catalog-tool/build/catalog/stage3-v2"
```

TSV GeoNames для пересчёта не нужны. Обновляются оценки всех канонических имён
и алиасов, метаданные модели и версии. ID, имена, буквы и исходные факторы
остаются прежними. Исходная база открывается read-only, через VACUUM INTO
создаётся согласованная копия; обновления транзакционные. Возврат — выбрать
файл предыдущего выпуска. Новая нормализация/написания требуют build.

## Импорт и качество

Рассматривается весь cities5000, включая города с населением менее 5000.
Положительное население сохраняется, пустое/некорректное/нулевое/отрицательное
заменяется на 5000 и попадает в population-fallbacks.tsv. Координаты должны
быть конечными и допустимыми; код страны — две заглавные латинские буквы.
featureCode сохраняется исходным и не ограничен известными модели кодами.

alternateNames читается потоком: только `ru` и ID допустимых городов.
Historic, colloquial и любые имена с from/to исключаются. Short допустим.
Нормализатор и игровые буквы берутся из game-core. Канонический выбор:
preferred, затем не-short, затем меньший alternateNameId; одинаковые ключи
объединяются только внутри города. Омонимы разных городов остаются.
Город без пригодного ru-имени исключается. Повторные ID и некорректный UTF-8
прерывают запуск; ошибки отдельных полей учитываются с причиной.

В выпуск входят:

- `cities-ru.sqlite`, `database.sha256`;
- `quality-report.json`, краткий `quality-report.md`;
- снимки `model.properties`, `cultural-centers.tsv`, при build — использованный
  `name-overrides.tsv`, если он передавался;
- `population-fallbacks.tsv`, `applied-name-overrides.tsv`.

Отчёт показывает количества входов/выходов, причины исключения (до 100
примеров на причину), распределения букв, F по десятым долям и всех четырёх
сложностей, планы запросов, время и сумму пиков heap-пулов JVM (не RSS).
Счётчики кандидатов и городов не складываются как одна величина потерь.
В отчёте пересчёта входные TSV-счётчики нулевые: источники не читались.

Таблицы: `cities` с ID/страной/featureCode/координатами/населением;
`city_names` с canonical/алиасами, ключами, буквами, lastStart/lastEnd в
UTF-16 и оценками; `catalog_metadata` с версиями и происхождением. Lookup
по language/normalizedKey не уникален; уникален cityId/language/normalizedKey.
Поиск canonical использует частичный индекс, cityId — префикс уникального
индекса. Отдельного runtime-репозитория здесь нет.

validate проверяет схему/индексы, integrity_check/foreign_key_check, имена и
диапазоны по core, каноничность, оценки алиасов и повторный расчёт модели.
В metadata хранятся также тексты конфигурации для независимой проверки базы,
их SHA-256 и SHA-256 исходников. Неизвестная дата снимка обозначается unknown.
Версия алгоритма fr-v3; настройки версионируются отдельными отпечатками.
Одинаковые входы дают одинаковые упорядоченные логические данные; бинарные
байты SQLite и время отчёта не являются критерием воспроизводимости.

Для независимого сравнения повторной полной сборки и пересчёта предусмотрена
проверка SQL-данных (не повторяет формулу или языковые правила):

```powershell
& "$env:JAVA_HOME/bin/java.exe" --class-path "$root/catalog-tool/build/install/catalog-tool/lib/*" `
  "$root/catalog-tool/VerifyRelease.java" `
  "$root/catalog-tool/build/catalog/stage3-v1" `
  "$root/catalog-tool/build/catalog/stage3-v1-repeat" `
  "$root/catalog-tool/build/catalog/stage3-v2" `
  "$root/catalog-tool/build/catalog/release-verification.json"
```

Повторный build запускается с той же версией и входами, но с новым
output-dir `stage3-v1-repeat`. Перед пересчётом для этой проверки измените
веса или центры; проверка требует фактически изменённых оценок. Она сравнит
все города/имена и стабильные metadata двух сборок, неизменяемые поля и
происхождение пересчёта, SHA-256 файлов выпусков и отсутствие WAL/journal.

## Просмотр крайних городов сложности

Три отдельных теста `CitiesDbHumanSanityCheckTest.difficulty1`, `difficulty2`
и `difficulty3` печатают по 50 городов с наибольшим и 50 с наименьшим
familiarityRank внутри соответствующей сложности. Используются canonical
ru-имена без алиасов, равные оценки упорядочены по cityId. В выводе есть
путь/версия базы, название, код страны, ID и сохранённая оценка без округления.

Подготовьте SQLite заранее. Стандартный путь от корня проекта:
`catalog-tool/build/catalog/stage3-difficulty-v1/cities-ru.sqlite`.
Из корня проекта в PowerShell с JDK 21:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty1' --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty2' --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --tests '*CitiesDbHumanSanityCheckTest.difficulty3' --console=plain
```

Другую базу можно выбрать явно (относительный путь — от корня проекта):

```powershell
.\gradlew.bat -PcoreOnly=true '-PcatalogDb=C:/path/to/cities-ru.sqlite' :catalog-tool:catalogSanityTest --console=plain
```

Задача выполняется при каждом вызове и показывает stdout успешных тестов.
Все списки доступны также в `build/reports/tests/catalogSanityTest/index.html`
и `build/test-results/catalogSanityTest/` внутри catalog-tool. Обычный `test`
эти три проверки не запускает. Если файл отсутствует, схема не подходит или
в уровне меньше 50 городов, запрошенный тест завершается ошибкой с причиной;
каталог автоматически не создаётся. База открывается только для чтения.
Оценка того, насколько естественно выглядят города, выполняется человеком;
assertions проверяют размер, уровень, уникальность и порядок выборок.

Источник: [GeoNames](https://www.geonames.org/),
[описание TSV](https://download.geonames.org/export/dump/readme.txt).
Данные GeoNames: [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
Известность — настраиваемая эвристика; корректность переводов ограничена
источником и ручными исправлениями. Датированные имена сейчас исключаются
консервативно, без календарной интерпретации границ.
