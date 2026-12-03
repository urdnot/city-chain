# Proposal

## Why

Загрузка английских имён занимает около 3,81 с: текущий запрос фильтрует язык через индекс `(language, normalizedKey)`, затем сортирует строки по `nameId`. Профилирование от 2026-11-21 выявило дорогие заполнения CursorWindow; порядок `nameId` не нужен поисковым структурам.

## What Changes

- Читать имена в `CatalogSnapshot.prepare` запросом `SELECT * FROM city_names WHERE language=? ORDER BY normalizedKey`, подставляя выбранный язык RU/EN/UK; английский запрос из задания — конкретный пример общей операции.
- Сохранить существующие временные `Name`, группировку по `cityId`, построение моделей и поисковых структур, простые проверки и отмену. Название change не расширяет задачу до переработки структур RAM.
- Адресно проверить эквивалентность данных и поведения поиска после изменения порядка чтения, включая основные имена, алиасы и неоднозначности.
- Проверить план нового SQL на Android и измерить фазу чтения и полный старт EN до/после существующим профилированием.

## Capabilities

### New Capabilities

Нет. Изменяется внутренняя стратегия чтения без нового игрового поведения или API. Для чистой оптимизации установлен `skip_specs: true`; отдельная delta-spec не создаётся.

### Modified Capabilities

Нет. Основных specs в текущем OpenSpec root нет. Историческая формулировка «строки читаются в прежнем порядке» в change `improve-performance-for-game-sessiont-start-remove-redundant-normalization-and-checks` описывала границу того изменения; здесь внутренний порядок намеренно меняется при сохранении игровых результатов. Исторические артефакты не переписываются.

## Impact

- Production: только SQL чтения имён в `app/src/main/java/com/example/citygame/data/catalog/CatalogSnapshot.kt`, общий для обычной и диагностической веток.
- Тесты: `CatalogSnapshotTest`, существующие `CityNameResolverTest` и `PlayerMoveValidatorTest`, короткие трёхъязычные runtime/close-проверки; SQL-диагностика на основе `CatalogNameReadProfilingTest`.
- Измерения: существующий `StartupProfiling`, артефакты `build/profiling/optimize-ram-datastructures-creation/`, итоговый `verification.md` внутри change при реализации.
- Каталог, manifest, индексы, AI-запросы, нормализация, UI и публичные интерфейсы не меняются. Новых зависимостей нет. Git-команды не выполняются.
