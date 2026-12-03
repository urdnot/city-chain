# correct-difficulty-ranges — результат

Обновлены только два стандартных порога model.properties:
difficulty.medium=0.4585 и difficulty.hard=0.288127; easy=0.6 сохранён.
Сравнение со снимком настроек stage3-v1 подтвердило неизменность остальных
параметров и культурных центров. Формула familiarityRank и algorithm_version
fr-v3 не изменились.

Обновлены тесты границ RankingTest, README и актуальные описания диапазонов
в business_logic_plan_v2.md/familiarity_rank.md. Предыдущие отчёты этапа 3,
его спецификация исходного выпуска и старые базы сохранены как история;
новые диапазоны заданы изменением correct-difficulty-ranges.

## Готовый каталог

Путь от корня проекта:
`catalog-tool/build/catalog/stage3-difficulty-v1/cities-ru.sqlite`.
Рядом находятся quality-report.json/md, снимки настроек и database.sha256.
Выходы build/ игнорируются Git, исходная база stage3-v1 остаётся доступной.

| difficulty | Интервал F | Городов |
| --- | --- | ---: |
| 1 | [0.6,1] | 595 |
| 2 | [0.4585,0.6) | 2400 |
| 3 | [0.288127,0.4585) | 10000 |
| 4 | [0,0.288127) | 20396 |

Всего 33391 город, учёт по canonical ru, без повторного подсчёта алиасов.
Все 34403 записи имён сохранены; difficulty изменился у 22242 имён.

| Показатель | Значение |
| --- | --- |
| catalog_version | stage3-difficulty-v1 |
| parent_catalog_version | stage3-v1 |
| algorithm_version | fr-v3 |
| model_sha256 | 53ef7b5434c3bf1280a38384032f631926b87da054b26d6caeb05818a21a0390 |
| Исходная база SHA-256 | 5a5111feab179c3e98e9a8eac17f427ffe0a3edb5ce4bb8fb8c4b807bfcf9b90 |
| Новая база SHA-256 | 96ae16677e03906cb5052a2a8f0535464ec1a832624bc3c47e1c3d4a3df89211 |

## Проверки и повторение

Из корня проекта, PowerShell, JDK 21 из Android Studio:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PcoreOnly=true :game-core:test :catalog-tool:test :catalog-tool:installDist
$bin = Join-Path (Get-Location) 'catalog-tool/build/install/catalog-tool/bin'
& "$bin/catalog-tool.bat" recalculate `
  --input catalog-tool/build/catalog/stage3-v1/cities-ru.sqlite `
  --centers "$bin/cultural-centers.tsv" --model "$bin/model.properties" `
  --catalog-version stage3-difficulty-v1 `
  --output-dir catalog-tool/build/catalog/stage3-difficulty-v1
& "$bin/catalog-tool.bat" validate `
  --input catalog-tool/build/catalog/stage3-difficulty-v1/cities-ru.sqlite
```

Все команды завершились кодом 0. При повторении recalculate нужен новый
output-dir и новая версия: существующий выпуск не перезаписывается.
Тесты утилиты выполнены заново: 25 тестов, 0 failures/errors/skipped.
46 тестов неизменённого ядра подтверждены актуальной Gradle-задачей
UP-TO-DATE; её прежние результаты успешны. В installDist находится
байтово совпадающий с исходным файл новых настроек.

Независимое сравнение двух баз (source launcher JDK, SQLite read-only):

```powershell
& "$env:JAVA_HOME/bin/java.exe" `
  --class-path 'catalog-tool/build/install/catalog-tool/lib/*' `
  openspec/changes/correct-difficulty-ranges/verification/VerifyDifficulty.java `
  catalog-tool/build/catalog/stage3-v1/cities-ru.sqlite `
  catalog-tool/build/catalog/stage3-difficulty-v1/cities-ru.sqlite `
  openspec/changes/correct-difficulty-ranges/verification-result.json
```

Код 0; результат записан в verification-result.json. Сравнение подтвердило:

- Полное равенство cities и всех столбцов city_names, кроме difficulty.
- Точное равенство всех familiarityRank через представление Double.toHexString.
- Корректную классификацию всех записей по новым границам и равенство
  сложности canonical/алиасов каждого города.
- Сохранение исходных SHA-256, центров, параметров формулы и прочих metadata;
  изменились только версия/родитель, текст настроек и их отпечаток.
- Сохранение исходного SHA-256 базы до и после проверки; совпадение хешей
  обоих выпусков с database.sha256; отсутствие WAL/journal-зависимостей.

validate также подтвердил целостность SQLite, внешние ключи, схему,
русские имена, игровые буквы/диапазоны и повторный расчёт модели.

Точные количества относятся к данному снимку и модели; на другом каталоге
фиксированные пороги могут давать иное распределение. Новые квотные
алгоритмы, изменения схемы и интеграция Android не добавлялись.
