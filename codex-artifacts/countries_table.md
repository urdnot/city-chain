## Таблица локализованных названий стран

Добавить в существующий SQLite-каталог таблицу `country_names` для хранения названий стран на разных языках.

### Схема

```sql
CREATE TABLE country_names (
    countryCode TEXT NOT NULL,
    languageCode TEXT NOT NULL,
    name TEXT NOT NULL,

    PRIMARY KEY (countryCode, languageCode)
);
```

### Поля

- `countryCode` — двухбуквенный код страны, соответствующий `cities.countryCode`.
- `languageCode` — идентификатор языка, используемый также в `city_names`.
- `name` — название страны на указанном языке.

### Правила

1. Существующую таблицу `cities` не изменять.
2. Каждая пара `(countryCode, languageCode)` должна быть уникальной.
3. Отдельный числовой идентификатор записи не требуется.
4. Для получения названия страны использовать `LEFT JOIN` по `countryCode` и `languageCode`.
5. Если перевод на выбранном языке отсутствует, использовать английское название (`en`), когда оно присутствует в каталоге. В текущем выпуске импортируется только `ru`, поэтому английская ветка предназначена для будущих выпусков.
6. Если английское название также отсутствует, отображать `countryCode`.

### Пример данных

| countryCode | languageCode | name |
|---|---|---|
| DE | ru | Германия |
| DE | en | Germany |
| FR | ru | Франция |
| FR | en | France |

### SQL-запрос с резервным языком

```sql
SELECT
    c.id,
    COALESCE(localized.name, english.name, c.countryCode)
        AS countryName
FROM cities c
LEFT JOIN country_names localized
    ON localized.countryCode = c.countryCode
    AND localized.languageCode = :languageCode
LEFT JOIN country_names english
    ON english.countryCode = c.countryCode
    AND english.languageCode = 'en'
WHERE c.id = :cityId;
```

Таблица входит в существующую предустановленную SQLite-базу и не требует отдельного хранилища.

## Импорт текущего выпуска (схема v2)

Коды языка совпадают со значениями `city_names.language`; имя колонки в новом справочнике — `languageCode`.
Включаются только коды окончательной `cities`, без изменения самой таблицы городов.
`countryInfo.txt` сопоставляет код с geonameid; один проход `alternateNamesV2.txt` выбирает только ru.
Исторические и не действующие на явную дату `--country-names-as-of` варианты исключаются.
Приоритет выбора: preferred DESC, short DESC, colloquial ASC, alternateNameId ASC.
Неполные from/to раскрываются до начала/конца соответствующего года или месяца, границы включительные.
Пустая граница не ограничивает период; неправильная дата отклоняет кандидат с записью причины в отчёт.
Текст приводится к NFC и очищается от крайних пробелов, без городских игровых ограничений.
При отсутствии перевода строка не фабрикуется; LEFT JOIN сохраняет город и возвращает его код.
Полные решения сохраняются в `country-names-coverage.tsv` и `country-name-candidates.tsv` рядом с выпуском.
