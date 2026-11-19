# Этап 21 — украинский язык

Дата: 2026-11-19. Изменение: `add-ukrainian-language`. Реализованы UK-профиль ядра, воспроизводимый импорт, совместный каталог и украинские UI/accessibility resources.

## Результат

| Язык | Города | Имена | Сложность 1 | 2 | 3 | 4 |
|---|---:|---:|---:|---:|---:|---:|
| RU | 34 831 | 35 837 | 375 | 2 645 | 10 835 | 20 976 |
| EN | 31 717 | 97 734 | 315 | 2 435 | 13 593 | 15 374 |
| UK | 34 831 | 35 176 | 318 | 2 082 | 10 558 | 21 873 |

UK: 345 алиасов, 244 названия стран. GeoNames обеспечивает 12 201 город, TSV — 22 630 городов / 22 918 сохранённых имён после объединения ключей. Все RU-baseline города получили пригодное UK-имя. Включены все 238 PPLC и 3 259 PPLA из baseline. Статусы переводов не изменены; SHA исходного TSV сохранён.

Из fallback-городов у 22 614 совсем нет uk-строк GeoNames, у 16 все найденные uk-варианты отклонены. Эти группы различаются в coverage по hasRawUk; наличие сырых переводов не блокирует пригодный TSV fallback.

RU/EN: все столбцы cities, city_names, country_names и scoped metadata проверены двусторонним сравнением с прежним пакетом. UK-only перерасчёт теми же параметрами дал идентичные строки всех трёх таблиц. Скрипт независимой сверки — `build/stage21_verify.py`; результаты — `catalog-qualification.json` рядом с этим отчётом.

## Каталог и воспроизведение

- Asset: `app/src/main/assets/catalog/cities-ru.sqlite`, schema 2 / manifest format 2.
- Версия: `ru-en-uk-stage21-v1`.
- SQLite: 28 880 896 байт; SHA-256 `79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71`.
- Manifest SHA-256: `f5764e613690f4b76c22b4740404f9f8837eda529ecf65fdb5e6fc01a5e463a1`.
- RU+EN baseline SHA-256: `6574c889f71a7cbbf4f400f5dcd68fa877670df70e461e99edf0c94e0965afad`.
- TSV SHA-256: `50a8871cb309bc7d70131a3db3ff37c366e226b74520eff97fb9d8be78d0c1fc`.

Команда из корня проекта (после `:catalog-tool:installDist`):

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
& .\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat add-ukrainian --input build/stage21-baseline/cities-ru.sqlite --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --translations codex-artifacts/uk-catalog-correction-missed-populated-cities.tsv --model catalog-tool/model-uk.properties --centers catalog-tool/cultural-centers-uk.tsv --catalog-version ru-en-uk-stage21-v1 --output-dir build/catalog-stage21-reproduced
```

Нужен исходный RU+EN baseline без UK. Локальная копия сохранена в `build/stage21-baseline`; после очистки build взять asset предыдущей версии с указанным SHA. Выходная папка должна отсутствовать. Основная сборка выполнена в `build/catalog-stage21`; там находятся все решения по именам, coverage и страны. Итоговый summary сохранён рядом с этим отчётом. Overrides в этом выпуске не применялись (`none`); отдельный пустой `catalog-tool/name-overrides-uk.tsv` и необязательная CLI-опция поддержаны и проверены.

Модель: отдельные `model-uk.properties` и `cultural-centers-uk.tsv`, fr-v4-pplc-bonus, Киев geonameid 703448 (50.45466 / 30.5238), прежние веса/пороги. UK не копирует RU rank. Команда независимого повторного расчёта:

```powershell
& .\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat recalculate --input app/src/main/assets/catalog/cities-ru.sqlite --languages uk --profile-config catalog-tool/language-profiles.properties --catalog-version uk-rerank-v2 --output-dir build/uk-rerank-v2
```

Откат: восстановить прежние SQLite и manifest совместно с проверкой списка языков в `app/build.gradle.kts`. Декларации для BuildConfig генерируются из manifest. Настройки и рекорды не удалять; недоступный persisted язык обрабатывается существующим fallback.

## Подключение и проверки

Профиль: `ukrainian-stage21-v1` / `ukrainian-separators-v1`. NFC, ґ→г, отдельные і/и/ї и є/е, допустимые разделители, исходные UTF-16 ranges, исключения окончания и/ї/й/ь. Ядро не зависит от Android/SQLite. UI использует 77 UK-строк с теми же форматными параметрами; country fallback UK→EN→код→«—» переиспользован без изменения RU/EN. EN-название страны доступно и городу без EN-представления.

Готовность языка определяется точной парой профилей из проверенного при сборке manifest и наличием presentation profile. Объявления переносятся в BuildConfig: при создании меню чтения каталога нет, полная runtime-валидация остаётся на worker. Выбор и ошибки записи используют существующую RAM/DataStore-политику.

Адресные Gradle-проверки прошли:

- `:game-core:test` с UkrainianLanguageTest, Russian*Test, EnglishLanguageTest, SeparatorLanguageTest; затем связанные GameLanguageProfilesTest и ApostropheLanguageTest. UK включает детерминированную партию, точный/нечёткий поиск, очки и продолжение на Expert.
- `:catalog-tool:test` с UkrainianImportTest, CountriesTest, RankingTest; отдельная финальная проверка UK overrides и `:catalog-tool:installDist`.
- `:app:testDebugUnitTest` с HistoryCountryTest, SettingsPreferencesTest, SettingsRepositoryTest, MenuCoordinatorTest, UkrainianReadinessTest; сборки `:app:assembleDebug` и `:app:assembleDebugAndroidTest`.
- Независимые SQL integrity/FK/row-preservation, пересчёт translation ID и сверка полноты ресурсов; `verifyCatalogAsset` принял согласованную пару DB/manifest.

Android: существующий `CityGame_Manual_Standard_API24`, API 24, Android SDK built for x86_64, debug. Прошли GameLocalizationTest (2), UkrainianAcceptanceTest (UI и отдельный lifetime), три адресных CatalogLifecycleTest — upgrade без изменения пользовательских хранилищ, живое предыдущее представление, отказ повреждённого/нечитаемого asset и retry. Финальный уточнённый UK UI-прогон также прошёл (`build/stage21-ui-acceptance.txt`).

Проверены точный ход, fuzzy-подсказка и подтверждение, история/страны, обе ориентации с открытой и закрытой IME, диалоги с именем UkTest, возврат в меню/рекорды и восстановление UK после пересоздания Activity. При небольшом счёте действует штатный NotQualified: имя принято, но TOP10 не пополняется. Russo One отображает ґ/є/і/ї (Paint.hasGlyph и снимки). Снимки: `build/design-previews/stage_21/`.

Отдельная последовательность RU→UK→EN→UK подтвердила retainedViewCount=0 и отсутствие ownsPayload после close. Времена открытия на этом debug-эмуляторе: 9 678 / 13 335 / 27 116 / 12 730 мс; это диагностические данные без утверждения о скорости release на телефоне. Полный отчёт — `catalog-lifetime.json`.

## Исправления по результатам проверок и ограничения

- Удалены устаревшие ожидания, что UK недоступен; обновлены pins версии/SHA. Старый тест legacy country enrichment переведён на небольшой RU-only fixture: production asset уже многоязычный, а команда рассчитана на RU-only.
- Первоначальная попытка читать manifest через worker-only API при создании меню заменена BuildConfig-декларацией, чтобы избежать I/O на UI-потоке.
- В UI-тесте имя ограничено допустимыми 12 символами. После Back на API 24 помощник явно запрашивает IME для уже сфокусированного поля; это подготовка тестового состояния, без изменений экранного кода или системных настроек.
- Переводы draft не объявляются лингвистически утверждёнными. Прежние review notes сохранены; статус не блокирует импорт.
- На эмуляторе Unicode-ввод выполнялся средствами Compose, системная раскладка оставалась русской. Ручной набор украинской клавиатурой на физическом телефоне не проверялся. Телефон показывал unauthorized; его настройки, тайм-аут и анимации не менялись.
- Полная матрица устройств, TalkBack, release-производительность, ES и публикация не входили в этот прогон.
