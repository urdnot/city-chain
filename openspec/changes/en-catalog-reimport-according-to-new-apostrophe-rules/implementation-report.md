# Результат EN apostrophe reimport

Дата: 2026-11-18. Новая поставка **english-apostrophe-v2 подключена**, интеграционные проверки пройдены.

## Импорт и сравнение

Один полный EN-only build из прежних локальных cities5000.txt/alternateNamesV2.txt/countryInfo.txt, затем replace-english в копии baseline. RU повторно не импортировался. Источники, модели/центры, даты и политики feature/population не менялись. Все маленькие producer-тесты (EnglishReplacementTest, ApostropheCatalogTest, EnglishImportTest, EnglishPopulationTest, EnglishFeatureTest) прошли. Команда отказывает при конфликтах cities/nameId, несовместимых source/config metadata, неизвестных версиях и повреждённых ключах, не публикуя результат и не меняя входы.

| Выборка | Города | Имена до → после | Алиасы до → после | Сложности 1 / 2 / 3 / 4 |
|---|---:|---:|---:|---|
| EN | 31717 | 97444 → 97831 | 65727 → 66114 | 315 / 2435 / 13593 / 15374 |
| RU | 33401 | 34428 → 34428 | 1027 → 1027 | 375 / 2674 / 9956 / 20396 |

Union47424; EN241 PPLC, RU238 PPLC; по244 названия стран каждого языка. Все cityIds, атрибуты cities, country_names и rank/difficulty общих EN cityIds неизменны. RU city_names/country_names/cities для RU IDs и вся language.ru metadata совпадают полностью. RU storage остаётся russian-stage2-v1, EN storage теперь english-apostrophe-v2; runtime обоих языков использует текущие v2.

Восстановлено388 имён, ранее объединённых по legacy ключу; одно имя объединено по v2. У2895 сохранённых имён изменился ключ; у29 — canonical flag (с пересечением). Всего2900 изменённых существующих строк; другие их колонки неизменны. Новых или удалённых cityIds нет.

Удалённый nameId2000001648686 — Cava de'Tirreni, cityId3179337; теперь объединён с nameId2000001648681: пробел возле апострофа убирается как возле дефиса. Ранее разные legacy ключи стали одинаковыми. Восстановленные имена могут не содержать апостроф: например, Tāif снова отдельный alias от главного имени с апострофом. Изменение canonical связано с прежним алгоритмом preferred/source order при разделении ключей; предпочтения источников не менялись.

[Полный diff с provenance](evidence/en-name-diff.tsv), [машинное сравнение](evidence/semantic-comparison.json), [hashes до](evidence/before-hashes.json) и [после](evidence/after-hashes.json). Все12 hashes source/config/baseline совпадают. Скрипт compare_catalogs.py выполняет read-only сравнение и проверки.

Новая поставка english-apostrophe-v2:

- DB SHA256: 3bfdbd6f5eb3fdb62b7a5cf51a7f91ef84e85ea4bbd3f8e7c019cfb79077d1cd.
- Manifest SHA256: ca57f69e4a3f22dd8d09236b65979aaf70e5d29fe4a6c1e26303a90621433cd1.
- DB21622784 байт, baseline21774336; компактнее на151552 байта несмотря на увеличение имён (композиция копии через VACUUM).

## Команды

JAVA_HOME=C:/Program Files/Android/Android Studio/jbr; CATALOG_TOOL_OPTS=-Xmx1536m. Команды выполняются из корня проекта. Output-dir должны быть новыми.

```powershell
.\gradlew.bat :catalog-tool:test --tests '*EnglishReplacementTest' --tests '*ApostropheCatalogTest' --tests '*EnglishImportTest' --tests '*EnglishPopulationTest' --tests '*EnglishFeatureTest' :catalog-tool:installDist --max-workers=2 --console=plain
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat build --languages en --profile-config catalog-tool/language-profiles.properties --cities geo-names/cities5000.txt --alternate-names geo-names/alternateNamesV2.txt --country-info geo-names/countryInfo.txt --catalog-version english-apostrophe-en-source-v2 --output-dir catalog-tool/build/catalog/english-apostrophe-en-source-v2
.\catalog-tool\build\install\catalog-tool\bin\catalog-tool.bat replace-english --input build/en-catalog-reimport-according-to-new-apostrophe-rules/baseline.sqlite --english-input catalog-tool/build/catalog/english-apostrophe-en-source-v2/cities-ru.sqlite --catalog-version english-apostrophe-v2 --output-dir catalog-tool/build/catalog/english-apostrophe-v2
```

Оба входа и итог валидированы producer; полное сравнение выполнено до активации. Первый запуск replace-english получил AccessDeniedException на baseline в ограниченной среде; повтор с доступом завершился успешно без повторного EN build. Логи в build/en-catalog-reimport-according-to-new-apostrophe-rules.

## Откат

Baseline DB/manifest и unsigned APK сохранены в build/en-catalog-reimport-according-to-new-apostrophe-rules/baseline.sqlite, baseline-manifest.json и baseline-release-unsigned.apk. Для отката вернуть согласованную DB/manifest пару и прежние version/hash/count pins, пересобрать приложение с сохранённой legacy/current совместимостью. Пользовательские DataStore/TOP10 не очищать. Архивация — отдельное действие.

## Подключение и результаты проверок

Активные app/src/main/assets/catalog/cities-ru.sqlite и catalog-manifest.json заменены согласованно после сравнения. Связанные pins Android/console/benchmark актуализированы; committed legacy fixtures не менялись. Существовавшие до этой задачи изменения parser/loader из предыдущего change сохранены. Новых AI/UI/игровых правил нет.

Проверки выполнены последовательно, root и standalone Gradle не запускались одновременно:

```powershell
.\gradlew.bat :console-game:test --tests '*ConsoleCatalogTest.realAssetComposition' :app:verifyCatalogAsset :app:assembleRelease :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=2 --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search :test --tests '*BenchmarkTest.defaultAssetRelease' --max-workers=2 --console=plain
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -r -e class com.example.citygame.data.catalog.ReducedEnglishCatalogTest com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
```

- Producer: 5 выбранных JVM-тестов, успешно; [вывод](evidence/producer-tests.txt).
- Console real-asset: 1 тест, успешно; asset guard/release/debug/test APK сборки успешны. Lint: 0 ошибок,25 существующих предупреждений; [вывод](evidence/release-and-consumer.txt).
- Standalone benchmark loader: 1 тест, успешно, без80 поисковых замеров; [вывод](evidence/benchmark-loader.txt).
- Android: 1 EN/RU smoke, `OK (1 test)`; [вывод](evidence/android-smoke.txt), [runtime JSON](evidence/android-smoke.json). Один существующий эмулятор API24, Android7 x86_64, max heap268435456. Телефон не использовался, системные настройки не менялись. Установка поверх, без удаления/очистки приложения или пользовательских хранилищ.

В Android smoke восстановленный source alternateNameId51872 (`‘Uyūn al Jiwā’`, cityId108782, nameId2000000051872) найден по всем трём glyph-вариантам; disk/runtime key одинаковый `uyun al jiwa'`. EN31717/97831, RU33401/34428; EN241 PPLC и315 easy, RU375 easy. Проверены population/feature exceptions, engine Start и close; обе фазы завершились ownsPayload=false/cache0. Закрытый lookup отклоняет обращение.

Время debug открытия на эмуляторе: EN27.445с, RU8.425с; оно включает подготовку и в первом EN запуске установку новой копии каталога. Это smoke compatibility, не сравнительный release performance benchmark. Освобождение подтверждено ownership/cache, не немедленным падением heap после GC. Release APK собран, на устройство установлен debug для instrumentation.

| Артефакт | До, байт | После, байт | Разница, байт |
|---|---:|---:|---:|
| SQLite | 21774336 | 21622784 | -151552 |
| Release unsigned APK | 19642770 | 19478042 | -164728 |
| SQLite внутри APK, compressed | 10481376 | 10316522 | -164854 |

[Размеры и APK hash](evidence/sizes.json). Новый unsigned APK: app/build/outputs/apk/release/app-release-unsigned.apk, SHA256 04efc2efd6560d9a450eef74719c25631a990e5d5ff0191a03a2ed17c3723bc3. Содержимое SQLite внутри APK сверено с hash активного asset. Старый локально подписанный APK, если есть, этим запуском не пересобирался.

`git diff --check` и `openspec validate en-catalog-reimport-according-to-new-apostrophe-rules --strict` пройдены. Широкие project/UI/IME/TalkBack/device/memory проверки не запускались; полного повторного RU-импорта не было. Проверки относятся к указанному адресному набору, не ко всем тестам проекта.
