# Подключение country-names-v1

## Выпуск

В `app/src/main/assets/catalog/cities-ru.sqlite` подключён `country-names-v1`, схема v2,
генератор catalog-tool-3, политика стран country-names-v1. Рядом находится согласованный
`catalog-manifest.json`; Android, консоль и search benchmark читают один asset.

| Показатель | Значение |
| --- | --- |
| SHA-256 | c1b2d2747f23084fb98874b75b9910a4e0aa66f4b415d81a45a5f139f9363efc |
| Размер | 7 524 352 байта |
| Города | 33 401 |
| Канонические названия | 33 401 |
| Алиасы | 1 027 |
| Используемые коды стран | 244 |
| Русские названия стран | 244 |
| Пропуски переводов | 0 |
| Difficulty 1 / 2 / 3 / 4 | 597 / 2406 / 10002 / 20396 |

Схема новой таблицы:

```sql
CREATE TABLE country_names (
    countryCode TEXT NOT NULL,
    languageCode TEXT NOT NULL,
    name TEXT NOT NULL,
    PRIMARY KEY (countryCode, languageCode)
);
```

Только ru и коды окончательной cities. Наименование выбирается по ID страны из
countryInfo, не по ID города/столицы. Исторические и не действующие на дату отбора
имена исключаются; затем приоритет preferred DESC, short DESC, colloquial ASC,
alternateNameId ASC. Например, в источнике preferred «ОАЭ» и «США»; аббревиатуры
здесь ожидаемы. Остальные варианты остаются в candidate-отчёте, не в алиасах стран.
Игровые буквы и ранги к странам не применяются. Сейчас en не импортируется, поэтому
при отсутствии ru SQL LEFT JOIN с резервом возвращает countryCode. UI пока прежний.

## Источники и сохранность данных

Новая база создана операцией enrich-countries из прежнего подключённого
`pplc-ppla-review-v1` (SHA-256
`44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`).
Источник read-only, публикация через независимый VACUUM INTO и новую выходную папку.
Добавление/заполнение country_names и обновление metadata не переимпортируют города
и не пересчитывают familiarityRank/difficulty. Перед публикацией выполнено двустороннее
сравнение всех колонок cities и city_names через SQLite EXCEPT: различий нет.
Старый и новый файлы имеют точный проверенный DDL/индексы для своих версий.
Уменьшение размера файла объясняется уплотнением SQLite, а не удалением игровых строк.

Прочитаны локальные `geo-names/countryInfo.txt` и `geo-names/alternateNamesV2.txt`.
Хеши фактически потреблённых байтов и родительский SHA хранятся в metadata/manifest.
Прежний source_names_sha256 городов сохранён отдельно от country_names_source_sha256;
аудит PPLC/PPLA заново не выполнялся. Политика импорта городов, конфигурации центров,
алгоритм fr-v3 и версии языковых правил унаследованы без изменения.

Явная дата отбора: **2026-11-12**. Это не дата скачивания TSV: source_snapshot_date
остаётся unknown. Неполные периоды from/to трактуются как начало/конец года или месяца
с включительными границами. Истёкшие/невалидные периоды диагностируются отдельно.

Команда выпуска из корня проекта после сборки installDist:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat enrich-countries `
  --input app/src/main/assets/catalog/cities-ru.sqlite `
  --country-info geo-names/countryInfo.txt `
  --alternate-names geo-names/alternateNamesV2.txt `
  --country-names-as-of 2026-11-12 `
  --catalog-version country-names-v1 `
  --output-dir catalog-tool/build/catalog/country-names-v1
```

Команда фиксирует первоначальный запуск до замены asset. Повторить его можно с
сохранённым source-catalog-v1.sqlite в качестве input и другой новой output-папкой.
Исходники и действующие выходные папки никогда не перезаписываются генератором.

Артефакты выпуска в `catalog-tool/build/catalog/country-names-v1/`:
country-names-coverage.tsv, country-name-candidates.tsv, quality-report.json/.md,
database.sha256, model.properties, cultural-centers.tsv, сохранённые source-catalog-v1.sqlite
и source-manifest-v1.json. Каталог build не является зависимостью APK: проверенные
байты БД и manifest находятся в assets.

## Совместимость и проверка

Producer validate поддерживает точные схемы v1/v2. Build создаёт v2 и требует явных
country-info/as-of параметров; recalculate сохраняет версию схемы входа и справочник.
Android требует v2. Консоль и бенчмарк поддерживают v1/v2 явно; v2 без корректной
таблицы/происхождения отвергается. Нет ослабления проверки неизвестных версий.

Установщик выбирает файл по SHA. Существующий v1-кэш сохраняется отдельным файлом
и не используется вместо нового v2. Живой файл не мигрируется in-place; хранилища
игровых настроек и рекордов не изменяются. Проверены чистая установка, v1-кэш,
повторное открытие, неверный SHA/DDL/версия, пустое имя/неверный язык/чужой код страны,
доступность игрового каталога и сохранность соседних файлов хранилищ.

Итоговые результаты:
- catalog-tool: 40 тестов, включая пять новых country-сценариев;
- console-game: 19 тестов;
- exact-and-fuzzy-search: 12 тестов;
- app JVM: 64 теста;
- Android API 24, emulator-5554: 24 каталожных/runtime проверки;
- debug APK и test APK собраны;
- консольная игра загрузила v2 и выполнила первый ход;
- smoke-бенчмарк seed=42, warmup=0, iterations=1: Exact 80/80,
  Typo 67/80, все 80 искажённых запросов прошли нечёткую ветку.

Все перечисленные тесты завершились без ошибок. Во время адаптации fixtures были
исправлены параметры новых build-вызовов; ранняя консольная проверка ожидала новую
версию до подключения asset. Итоговые результаты относятся к подключённому v2.
Доля Typo не является требованием 100%: генерация ошибок и алгоритм поиска прежние.
Логи smoke: `build/catalog-checks/country-names-v1/`. Это проверка работоспособности,
не полноценное измерение производительности Android. Телефон не требовался: проверка
минимального API выполнена на эмуляторе.

Для отката согласованно восстановить прежние asset/manifest и потребителей схемы v1;
исторические выпуски и отчёты не изменены. Настройки/рекорды не откатываются вместе
с read-only каталогом.
