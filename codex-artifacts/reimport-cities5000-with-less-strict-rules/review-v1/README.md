# Реимпорт PPLC/PPLA: review-v1

Подготовлен 8 ноября 2026 года. **Новая база создана для проверки и не подключена**
к Android, консоли или benchmark. Полное покрытие PPLC/PPLA пока не достигнуто.

## База и результат

Файл из корня проекта:
`catalog-tool/build/catalog/pplc-ppla-review-v1/cities-ru.sqlite`.

- catalog_version=`pplc-ppla-review-v1`, import_policy_version=`pplc-ppla-current-v1`.
- generator=`catalog-tool-2`, schema=1, модель=fr-v3.
- Размер: 7 946 240 байт; SHA-256:
  `44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412`.
- 33 401 город, 34 428 имён: 33 401 canonical и 1 027 алиасов.
- Сложности 1/2/3/4: **597 / 2406 / 10002 / 20396**.
- Полный импорт занял 13,393 с на JDK 21.0.10 / Windows 10. Сумма пиков heap-пулов:
  223 423 248 байт (не RSS процесса). Время отдельного validate сюда не входит.

Модель, культурные центры и пороги 0.6/0.4585/0.288127 сохранены. Распределение
изменилось из-за добавления городов; квоты не подгонялись.

## Покрытие приоритетных городов

| Код | В исходном cities5000 | В новой SQLite | Отсутствует |
|---|---:|---:|---:|
| PPLC | 241 | 238 | 3 |
| PPLA | 3476 | 3221 | 255 |
| Всего | 3717 | 3459 | 258 |

Знаменатель — весь исходный cities5000, до фильтров. Полное покрытие городов
и отсутствие отклонённых алиасов являются разными показателями.

Оставшиеся 258 городов:

- **206**: в alternateNamesV2 нет связанных записей языка `ru`.
- **52**: записи `ru` есть, но все они исключены текущими правилами.

Три отсутствующих PPLC — все по причине отсутствия ru-записей:

| GeoNames ID | Исходное название | Страна |
|---:|---|---|
| 2110394 | Funafuti | TV |
| 3424934 | Saint-Pierre | PM |
| 7304591 | West Island | CC |

В этом шаге не создавались переводы, не исправлялись исходные TSV и не отменялись
правила русских игровых букв. Например, помеченные `ru` строки «Бuale» со смесью
алфавитов и «Хілла» с неподдерживаемой буквой `і` попадают в names.invalid_name.
Полные причины по каждому городу/имени доступны в файлах ниже для следующего решения.

## Полные файлы для разбора

- [priority-city-exclusions.tsv](priority-city-exclusions.tsv): **416 записей**,
  включая 258 отсутствующих городов, 157 исключённых имён и один объединённый дубль.
  Лимит в 100 примеров к этому файлу не применяется.
- [priority-city-coverage.tsv](priority-city-coverage.tsv): **3717 записей**,
  каждый исходный PPLC/PPLA, признак включения, canonical и исходы ru-имён.
- [quality-report.md](quality-report.md) и [quality-report.json](quality-report.json):
  полная сводка выпуска, параметры/исходные SHA, показатели качества/размеров и SQL-планы.
- [verification.json](verification.json): SHA выпуска/рабочей базы/копий отчётов,
  контрольные итоги и подтверждение изоляции.
- [independent-verification.txt](independent-verification.txt): результат независимой
  сверки исходников, SQLite и каждой строки полных TSV.

Распределение исключений имён: **96 исторических**, **61 не соответствующее правилам
русского ввода**. Один `merged/duplicate_normalized_key` указывает на сохранённого
представителя и не считается отклонённым именем или отсутствующим городом.
Всего рассмотрено 3794 связанных ru-строки: 3636 принятых + 1 merged + 157 excluded.

Политика для точных PPLC/PPLA: from/to игнорируются, разговорные имена принимаются,
historic=1 исключается. Принято 16 разговорных и 9 датированных имён. Среди
неприоритетных featureCode прежние фильтры сохранены. Одно пригодное имя canonical,
остальные уникальные ключи — алиасы.

## Изменения относительно рабочей базы

Добавлено **10 городов и 25 имён**; удалений/изменений существующих логических
строк cities/city_names нет. Из 25 имён 10 — canonical новых городов, 15 — алиасы.
Неприоритетные города, имена, rank/difficulty полностью совпали с рабочим выпуском.
Списки: [city-changes.tsv](city-changes.tsv), [name-changes.tsv](name-changes.tsv).

| ID | Добавленный город | Страна | Код |
|---:|---|---|---|
| 524305 | Мурманск | RU | PPLA |
| 584716 | Гёйгёль | AZ | PPLA |
| 585231 | Габала | AZ | PPLA |
| 585333 | Огуз | AZ | PPLA |
| 616052 | Ереван | AM | PPLC |
| 616530 | Ванадзор | AM | PPLA |
| 616599 | Гавар | AM | PPLA |
| 616631 | Армавир | AM | PPLA |
| 616635 | Гюмри | AM | PPLA |
| 1526273 | Астана | KZ | PPLC |

Ереван: cityId=616052, nameId=1593294, современное имя принято несмотря на from=1936.
Эривань: nameId=20848923, в новой базе отсутствует, есть в полном аудите как
names.historic. Наличие слова в исходнике не равняется наличию в итоговой базе.

## Проверки и повторение

Пройдены 35 тестов catalog-tool и регрессии 139 тестов game-core. Проверены
различия PPLC/PPLA/PPLA2/PPL, ранние ошибки городов/имён, более 100 исключений,
дедупликация, TSV-экранирование, incomplete/полный coverage, совпадение количеств
при несовпадении ID, отказ записи аудита, legacy validate/recalculate и no-overwrite.

Фактически использованные команды из корня проекта:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
./gradlew.bat -PcoreOnly=true :catalog-tool:test :game-core:test :catalog-tool:installDist --console=plain
& './catalog-tool/build/install/catalog-tool/bin/catalog-tool.bat' build `
  --cities 'geo-names/cities5000.txt' --alternate-names 'geo-names/alternateNamesV2.txt' `
  --centers 'catalog-tool/cultural-centers.tsv' --model 'catalog-tool/model.properties' `
  --name-overrides 'catalog-tool/name-overrides.tsv' `
  --catalog-version pplc-ppla-review-v1 --output-dir 'catalog-tool/build/catalog/pplc-ppla-review-v1'
& './catalog-tool/build/install/catalog-tool/bin/catalog-tool.bat' validate `
  --input 'catalog-tool/build/catalog/pplc-ppla-review-v1/cities-ru.sqlite'
```

Существующий output-dir намеренно не перезаписывается. Следующая итерация требует
новых version/output-dir/review-vN. Текущий review-v1 сохраняется как результат
этой итерации, а не папка для повторного перезаписывания.

Независимый verifier не использует Importer/QualityReport/PriorityAudit. Он повторно
читает оба исходных TSV, использует только правила русского имени game-core,
сверяет множества ID/все допустимые имена/причины и сравнивает неприоритетные
логические строки с read-only рабочей базой. Исходники/модель/центры/исправления
имеют те же SHA, что у рабочего выпуска. Команда (из корня):

```powershell
& "$env:JAVA_HOME\bin\java.exe" -Xmx512m '-Dfile.encoding=UTF-8' `
  --class-path 'catalog-tool/build/install/catalog-tool/lib/*' `
  'codex-artifacts/reimport-cities5000-with-less-strict-rules/review-v1/VerifyReview.java' `
  'catalog-tool/build/catalog/pplc-ppla-review-v1' `
  'codex-artifacts/reimport-cities5000-with-less-strict-rules/review-v1'
```

Verifier записывает собственные результаты сравнения в переданную review-папку.
Копии полных отчётов совпадают по SHA с оригиналами рядом с SQLite. Coverage JSON
независимо сверен с TSV, суммы исходов имён совпадают.

Рабочий файл `app/src/main/assets/catalog/cities-ru.sqlite` и его manifest не менялись.
Его SHA остался
`96ae16677e03906cb5052a2a8f0535464ec1a832624bc3c47e1c3d4a3df89211`;
validate рабочей базы новым инструментом также успешен (`stage3-difficulty-v1`).
Старые выпуски, исходные TSV, модель/центры и default paths Android/консоли/benchmark
сверены с исходными SHA и сохранены. В новой базе не добавлялись таблицы/индексы.

Следующий шаг — разобрать 258 отсутствующих городов и причины названий по полным
файлам. Подключение кандидата и дальнейшие исправления требуют отдельного решения.
