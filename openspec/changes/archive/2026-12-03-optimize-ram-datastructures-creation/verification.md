# Проверка optimize-ram-datastructures-creation

## Исходная точка

2026-11-21: переиспользована контрольная серия `build/profiling/name-rows-detail/control/`, два EN/Easy-старта на SM-A256B / API 36 / RZCY1034EGR. Данные скопированы в `build/profiling/optimize-ram-datastructures-creation/before/`; исходные файлы сохранены. Подтверждены тот же телефон/API, байтовое совпадение SQLite и manifest в baseline APK с текущими assets, прежний алгоритм чтения и крупные маркеры без детальных таймеров. Различие обычной и ранее профилирующей веток не меняет алгоритм; подробная ветка выключена.

- Baseline APK SHA-256: `a7330e0bedfc2a4c5bd25fa336cc2725da145e1ab15794ceb5e93881d54510e0`.
- Каталог SHA-256: `79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71`.
- Manifest SHA-256: `f5764e613690f4b76c22b4740404f9f8837eda529ecf65fdb5e6fc01a5e463a1`.
- `baseline.json` содержит происхождение, флаги, условия и SHA.
- Перед действиями на телефоне сохранён установленный APK: `phone-original.apk`, SHA-256 `8c0b8b2efa47a6d630cb723d7698c5ab1cd8d309563b79d719b278204c496864`.
- Текущий исходный выбор меню: **English / Medium**, подтверждён снимком и UI-иерархией `original-ui/001-original-menu.*`. Он отличается от выбора в старой серии; после новой серии восстановлен именно English / Medium.

## Статус

Все пять задач выполнены. Общий запрос чтения имён заменён на `SELECT * FROM city_names WHERE language=? ORDER BY normalizedKey`. Сравнение с сохранённым до реализации CatalogSnapshot подтвердило ровно одну замену поля ORDER BY. Дальнейший pipeline, скалярные проверки и AI-запросы сохранены.

## Связанные тесты

- JVM: CityNameResolverTest — 7 тестов; PlayerMoveValidatorTest — 15. Все 22 прошли без ошибок/пропусков.
- Android на SM-A256B / API 36: CatalogSnapshotTest — 8, PublishedCatalogRuntimeTest — 2, CatalogMemoryReleaseTest — 3, CatalogNameReadProfilingTest — 1. Все 14 прошли, 35,011 с.
- Новый Snapshot-сценарий проверяет RU/EN/UK, основные имена/несколько алиасов, одноимённые города, независимые от ключей nameId, поля моделей/индикаторы/буквы и упорядоченные exact/fuzzy-ответы относительно отдельно построенного эталона.
- SQL-probe сопоставляет `nameId → fingerprint всех полей строки` вместо прежнего fingerprint последовательности. Число строк 97 734 и карты совпали во всех четырёх обходах; map hash `1484491929`. Это проверка содержимого 64-битными отпечатками, не криптографическое доказательство.
- План старого SQL: `SEARCH city_names USING INDEX idx_city_names_lookup (language=?)` + `USE TEMP B-TREE FOR ORDER BY`. План нового: тот же индекс, без временной сортировки.
- Probe повторяет old/new и new/old; времена включают чтение всех полей, вычисление отпечатков и заполнение карты для обоих вариантов. Сравнение карт выполняется после измеряемого обхода. Это изолированный SQL-замер, не запуск партии.
- В начале сборки нового fixture исправлен тип тестовых SQL-параметров (`arrayOf<Any>` вместо вывода пересечения типов Kotlin); повторная сборка прошла. Это не ошибка приложения и не провал регрессионного теста.

Артефакты: `build-tests.log`, `build-tests-retry.log`, `android-tests.txt`, `sql-probe.log`, `sql-probe.json` в директории профилирования change; JVM XML в `game-core/build/test-results/test/`.

## Обычная сборка

`assembleRelease verifyCatalogAsset -PprofileSessionStart=false -PprofileNameRows=false` — успешно, 26 с. Оба флага false подтверждены по сгенерированному release BuildConfig. SHA-256 asset/manifest совпадают с исходными; таблицы, индексы и версия каталога не менялись. Дополнительно сохранены копии XML двух выбранных JVM-классов в `jvm-results/`. Полный набор тестов проекта и матрица UI/IME не запускались.

## Профилирование старта EN

Тот же физический телефон и методика, EN/Easy, два запуска до и два после. Диагностический release: `profileSessionStart=true`, `profileNameRows=false`; последовательность: перезапуск процесса перед серией, затем две новые партии в одном процессе. Baseline переиспользован с проверенным происхождением, новый снят в этой реализации. Дисковый кэш не очищался, телефон не перезагружался, системные условия не фиксировались; это сравнение конкретных четырёх запусков, не p95 или гарантия для всех устройств.

| Фаза | До, проход 1 / 2, мс | После, проход 1 / 2, мс | Среднее до → после, мс |
|---|---:|---:|---:|
| Чтение имён | 3827,60 / 3793,12 | 1767,01 / 1682,74 | 3810,36 → 1724,87 |
| Модели городов | 1421,98 / 1314,07 | 1425,00 / 1335,61 | 1368,03 → 1380,30 |
| Поисковые структуры | 2449,62 / 2401,74 | 2604,67 / 2496,66 | 2425,68 → 2550,66 |
| Полный старт до game_editor_frame_ready | 7964,98 / 7636,16 | 6041,01 / 5639,54 | 7800,57 → 5840,27 |

- Измеренный выигрыш чтения: **2085,48 мс / 54,7%**.
- Измеренный выигрыш полного старта: **1960,30 мс / 25,1%**.
- Модели и search_index отдельно не оптимизировались. Их числа немного выросли; причины этой разницы отдельно не исследовались. Не приписываем им ускорение и не вычитаем их из фактического полного старта.
- До игры не исчезла оставшаяся работа: после изменения search_index около 2,55 с, модели около 1,38 с. Переработка этих этапов не входит в изменение.

SQL-probe текущей реализации, old/new и new/old:

| Порядок | Вариант | Получение строк moveToNext, мс | Обход с чтением/отпечатками, мс |
|---:|---|---:|---:|
| 1 | ORDER BY nameId | 3133,51 | 3647,16 |
| 2 | ORDER BY normalizedKey | 1248,88 | 1753,74 |
| 3 | ORDER BY normalizedKey | 1245,64 | 1760,68 |
| 4 | ORDER BY nameId | 3153,86 | 3650,66 |

Этот новый запрос быстрее исходного, но не совпадает с прежним экспериментом NOT INDEXED (около 0,82 с). Индексный доступ к строкам и заполнение окон по-прежнему имеют стоимость. Настоящий SQL приложения — выбранный пользователем ORDER BY normalizedKey; NOT INDEXED не внедрялся.

Сырые данные и условия: `before/results.json`, `after/results.json`, `after/phases.log`, `after/run.log`, `after/ui/`, `baseline.json`, `sql-probe.json` и `summary.json` в `build/profiling/optimize-ram-datastructures-creation/`. `summarize.py` воспроизводит агрегаты по маркерам; время UI-автоматизации и сохранения снимков после готовности в интервал старта не включено.

## Восстановление телефона и идентичность сборок

- После профилирования исходный APK установлен обратно через install -r без удаления данных; его повторно выгрузили с телефона. SHA-256 `phone-original.apk` и `phone-restored.apk` одинаков: `8c0b8b2efa47a6d630cb723d7698c5ab1cd8d309563b79d719b278204c496864`.
- После восстановления приложения подтверждён экран English / Medium: `restored-ui/001-restored-menu.*`. Диагностическая сборка в основном пакете телефона не оставлена.
- Рекорды не добавлялись; сценарий выходил через пустое имя. Настройки анимаций, тайм-аута, поворота, клавиатуры и прочие системные настройки телефона не изменялись. Git-команды не выполнялись.
- Новый диагностический signed release SHA-256: `c53e2e8513b1e583411ee1a16aa68af7215f57474988d2d84b5da2fc4c62d867`, сохранён в `after/app-release-profile.apk`; его BuildConfig сохранён рядом.
- Новый обычный unsigned release SHA-256: `a92221593924ae8e1be6ee8a96245e9f6b7c8a878b40c55e89ac7bbcea8e8030`, файл `app/build/outputs/apk/release/app-release-unsigned.apk`, оба profiling-флага false.

## Выполненные команды

Использованы установленный Gradle 9.4.1 и `JAVA_HOME=C:/Program Files/Android/Android Studio/jbr`. Основные аргументы Gradle:

```text
:game-core:test --tests com.example.citygame.domain.search.CityNameResolverTest --tests com.example.citygame.domain.validation.PlayerMoveValidatorTest :app:assembleBenchmark :app:assembleBenchmarkAndroidTest -Pstage7Benchmark=true
:app:assembleBenchmark :app:assembleBenchmarkAndroidTest -Pstage7Benchmark=true
:app:assembleRelease -PprofileSessionStart=true -PprofileNameRows=false
:app:assembleRelease :app:verifyCatalogAsset -PprofileSessionStart=false -PprofileNameRows=false
```

Повторная benchmark-сборка потребовалась для исправления типа нового fixture, описанного выше. Android instrumentation выполнялась адресно, после установки benchmark APK и его test APK:

```text
adb -s RZCY1034EGR shell am instrument -w -r -e class com.example.citygame.data.catalog.CatalogSnapshotTest,com.example.citygame.data.catalog.PublishedCatalogRuntimeTest,com.example.citygame.data.catalog.CatalogMemoryReleaseTest,com.example.citygame.data.catalog.CatalogNameReadProfilingTest com.example.citygame.benchmark.test/androidx.test.runner.AndroidJUnitRunner
python -X utf8 build/profiling/optimize-ram-datastructures-creation/after/run.py
python -X utf8 build/profiling/optimize-ram-datastructures-creation/summarize.py
```

Полный вывод сборок, адресного Android-прогона и автоматизации сохранён в соответствующих log/txt-файлах директории профилирования.
