# Отчёт качества каталога pplc-ppla-review-v1

Операция: build. GeoNames: CC BY 4.0, https://www.geonames.org/.

## Итог

- cities: 33401
- names: 34428
- canonical: 33401
- aliases: 1027
- homonym_keys: 1718

Сложности канонических имён: {1=597, 2=2406, 3=10002, 4=20396}
Все проверки целостности, языковых инвариантов и повторного расчёта модели успешны.

## Исходники и исключения

Счётчики кандидатов и городов относятся к разным уровням и не складываются в единый показатель потерь.
- cities.bad_attributes: 0
- cities.bad_coordinates: 0
- cities.bad_fields: 0
- cities.bad_id: 0
- cities.no_usable_ru: 36614
- cities.population_fallback: 72
- cities.rows: 70015
- cities.valid: 70015
- names.bad_city_id: 0
- names.bad_fields: 0
- names.bad_flags: 0
- names.bad_id: 0
- names.colloquial: 10
- names.corrected: 0
- names.dated: 45
- names.duplicate_key: 76
- names.eligible: 34504
- names.historic: 368
- names.invalid_name: 407
- names.no_playable_letter: 0
- names.other_language: 18502599
- names.outside_cities: 715432
- names.rows: 19253365

## Покрытие PPLC/PPLA

PPLC: 238/241, missing=3; PPLA: 3221/3476, missing=255; coverage_complete=false
Полные записи: priority-city-exclusions.tsv и priority-city-coverage.tsv. Дубли merged не являются отказами; покрытие городов и отказы имён считаются отдельно.

## Ограничения

Исторические имена исключены. Для PPLC/PPLA разговорные имена принимаются и from/to игнорируются; для остальных кодов действуют прежние фильтры.
Без автоматической транслитерации. Эвристика известности требует настройки. Буквы, параметры, хеши и планы запросов приведены в quality-report.json.

Длительность: 13.3926969 с. Сумма пиков heap-пулов JVM: 223423248 байт (это не RSS процесса).
