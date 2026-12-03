# Проверка исправления файловых JVM-тестов DataStore

На Windows тест IME с прежней файловой реализацией зарегистрировал ошибку фоновой записи сразу после завершения операции. Цепочка исключений содержит IOException при замене settings.preferences_pb.tmp на settings.preferences_pb. Это подтверждает причину седьмого падения. [Первичная трассировка](../../../build/verification/datastore-rename-1796055428312/before.xml).

| Проверка | Результат | Свидетельство |
|---|---|---|
| Три класса настроек с тестовой фабрикой OkioStorage | SettingsRepositoryTest 10/10, AppearanceSettingsTest 6/6, ImeCacheRepositoryTest 4/4 | [JUnit XML](../../../build/verification/datastore-rename-1796055428312/focused) |
| Полный набор app на Windows, Gradle :app:testDebugUnitTest --rerun-tasks --no-build-cache | 131/131, ошибок и пропусков 0. Имена семи прежде падавших методов сверены с XML | [Журнал](../../../build/verification/datastore-rename-1796055428312/full.log) · [JUnit XML](../../../build/verification/datastore-rename-1796055428312/full) |
| SettingsStorageTest на CityGame_Manual_Standard_API24, emulator-5560 | 2/2, включая повторное открытие файла штатной фабрикой | [Протокол AndroidJUnitRunner](../../../build/verification/datastore-rename-1796055428312/android.log) |

Изменения кода находятся в app/src/test/java/com/example/citygame/data/settings. Добавлен TestSettingsStorage.kt, обновлены SettingsRepositoryTest.kt, AppearanceSettingsTest.kt и ImeCacheRepositoryTest.kt. Проверка diff подтвердила отсутствие изменений в основном коде, инструментальных тестах, Gradle-скриптах и каталоге версий. Проверка git diff --check прошла.
