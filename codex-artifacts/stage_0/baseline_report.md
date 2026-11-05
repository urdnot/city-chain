# Этап 0: проверка исходной точки

Дата: 4 ноября 2026 года (Europe/Warsaw).
Изменение OpenSpec: `verify-project-baseline`.
Статус: **VERIFIED**. Тесты и debug-сборка подтверждены; после выполненного пользователем `git init` репозиторий доступен, блокеров этапа нет.

## Исходное состояние

Документы proposal/design/specs/tasks в `stage_0` и OpenSpec совпали по SHA-256 до выполнения. Исходный код и тесты не изменялись.

В `app/src/test` обнаружено пять `@Test`: четыре в `domain/model/GameStateTest.kt`, один в `ExampleUnitTest.kt`. Все пять выполнены успешно; результаты приведены ниже.

| Параметр | Объявлено | Источник |
| --- | --- | --- |
| Модули | `:app` | `settings.gradle.kts` |
| Gradle | 9.4.1, SHA-256 закреплён | `gradle/wrapper/gradle-wrapper.properties` |
| JVM daemon | 21 | `gradle/gradle-daemon-jvm.properties` |
| Целевой байткод Java | 11 | `app/build.gradle.kts` |
| compileSdk / targetSdk / minSdk | 36 minor 1 / 36 / 24 | `app/build.gradle.kts` |
| AGP / Compose plugin Kotlin | 9.2.1 / 2.2.10 | `gradle/libs.versions.toml` |
| Compose BOM / JUnit | 2026.02.01 / 4.13.2 | `gradle/libs.versions.toml` |

## Git

### Первичная диагностика (устранённый блокер)

Git установлен: `git version 2.51.0.windows.2`. Команды `git rev-parse --show-toplevel` и `git status --short --branch` обе завершились кодом 128: `fatal: not a git repository (or any of the parent directories): .git`.

При первичной проверке `.git` был обычным пустым каталогом, без `HEAD`, `config`, `objects`, `refs`; ошибок чтения не получено. Переменные `GIT_DIR`, `GIT_WORK_TREE`, `GIT_COMMON_DIR`, `GIT_CEILING_DIRECTORIES` не были заданы. Дополнительный запуск обеих Git-команд и чтение `.git` вне ограниченного доступа дали тот же результат. Агент не выполнял `git init` и не восстанавливал историю. На тот момент проверка была остановлена со статусом BLOCKED.

### Повторная проверка после действий пользователя

Пользователь сообщил, что самостоятельно выполнил `git init`, и запросил повторную проверку. Подтверждено:

- `git rev-parse --show-toplevel`: код 0, корень совпадает с корнем CityGame.
- `git status --short --branch`: код 0, `No commits yet on master`.
- `git symbolic-ref --short HEAD`: код 0, ветка `master`.
- `git rev-parse --verify HEAD`: код 128, `Needed a single revision`; это ожидаемо для нового репозитория без коммитов, не повреждение.
- Все текущие файлы пока untracked: `.agents/`, `.gitignore`, `.idea/`, `app/`, `build.gradle.kts`, `codex_artifacts/`, `gradle.properties`, `gradle/`, `gradlew`, `gradlew.bat`, `openspec/`, `prompts/`, `settings.gradle.kts`, `ui_design/`.

Git теперь исправен; состояние без коммитов допускается сценарием спецификации. Прежняя история не восстановлена и не заявляется восстановленной. Агент не добавлял файлы в индекс и не создавал коммитов. Отсутствие коммита ограничивает сравнение с исторической версией, но не является блокером этапа.

## Фактические инструменты

| Инструмент | Подтверждено |
| --- | --- |
| ОС | Windows 10, 10.0.19045, amd64 |
| PowerShell | 7.6.5 |
| Java / Javac | JetBrains OpenJDK 21.0.10, build 21.0.10+-14961533-b1163.108 |
| Launcher JVM | Та же JDK из Android Studio |
| Gradle daemon JVM | Та же JDK 21.0.10; фактический старт подтверждён выводом `--info` при запуске тестов |
| Gradle Wrapper | 9.4.1, запуск `--version` завершён кодом 0 |
| Встроенный Kotlin Gradle | 2.3.0 из `--version`; это отдельное значение от Kotlin Compose plugin 2.2.10 проекта |

Первый запуск из командной строки не нашёл `java`, `javac` и `JAVA_HOME`, Wrapper завершился кодом 1. Уже установленный JDK найден в стандартной папке `C:\Program Files\Android\Android Studio\jbr`. Для следующих команд `JAVA_HOME` задаётся только в процессе PowerShell, системные настройки не менялись.

Обычный запуск Wrapper с этим JDK остановился при загрузке Gradle: `java.net.SocketException: Permission denied: getsockopt`, код 1. Повтор с разрешённым доступом завершил `--version` успешно. Это ограничение доступа среды, не ошибка проекта или тестов. Доступ к общему кэшу Gradle и загрузке зависимостей необходим для последующих команд.

SDK найден через `sdk.dir` в `local.properties`; сам файл и личный путь не публикуются. Установлена платформа `android-36.1`, Build Tools `36.0.0`, `36.1.0`, `37.0.0`. Эффективная конфигурация Android extension после оценки проекта подтверждает Build Tools **36.0.0**. Числовое поле compileSdk возвращает 36, minorApiLevel=1 задаётся в `app/build.gradle.kts`; платформа 36.1 установлена и компиляция успешна.

Для чтения эффективного `android.buildToolsVersion` выполнена команда Wrapper `help --quiet` с временным init-файлом в системной папке временных файлов. Он только печатал свойства после конфигурации проекта, удалён сразу после команды, не добавлен в проект и не изменял настройки сборки. Код завершения 0, вывод `STAGE0_BUILD_TOOLS=36.0.0`. Постоянный диагностический скрипт не создавался.

## Повторение

Открыть PowerShell в корне проекта. Нужны установленный JDK 21, SDK с платформой 36.1, корректный `sdk.dir` в локальном `local.properties`, доступ к пользовательскому кэшу Gradle и сети для недостающих инструментов/зависимостей (Gradle distribution, Google Maven, Maven Central, plugin portal; Foojay при необходимости загрузки JVM).

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
& (Join-Path $env:JAVA_HOME 'bin/java.exe') -version
& (Join-Path $env:JAVA_HOME 'bin/javac.exe') -version
.\gradlew.bat --version
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --info
.\gradlew.bat :app:assembleDebug
```

Для другого расположения JDK изменить только значение `JAVA_HOME`. Фиксировать `$LASTEXITCODE` сразу после каждой команды. Запуск IDE для этих команд не нужен. При неудаче можно добавить `--stacktrace`. Первый успешный запуск не доказывает offline-режим и работоспособность на чистой машине.

## Unit-тесты

Команда `.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --info` с временным `JAVA_HOME` и разрешённым доступом к загрузкам завершилась кодом 0: `BUILD SUCCESSFUL in 33s`, 24 задачи выполнены. Gradle подтвердил, что тестовая задача перезапущена из-за `--rerun-tasks` и исполнитель реально запускал тесты.

Свежие XML содержат 5 тестов: `ExampleUnitTest` — 1, `GameStateTest` — 4. Failures: 0, errors: 0, skipped: 0. Это соответствует пяти исходным аннотациям `@Test`.

- XML: `app/build/test-results/testDebugUnitTest/TEST-*.xml`.
- HTML: `app/build/reports/tests/testDebugUnitTest/index.html`.

Ожидания тестов и исходный код не изменялись. Существующий старт ходом человека и отсутствие новых игровых функций — известные ограничения исходной версии, а не ошибки воспроизводимости данного запуска.

## Debug-сборка

Фактически выполненная команда `.\gradlew.bat :app:assembleDebug --info` с тем же `JAVA_HOME` и разрешённым доступом завершилась кодом 0: `BUILD SUCCESSFUL in 5s`, 36 задач (5 выполнено, 31 актуальна). Задача `packageDebug` выполнила упаковку APK в этом запуске.

- APK: `app/build/outputs/apk/debug/app-debug.apk`.
- Размер: 11 740 696 байт.
- Время изменения: 4 ноября 2026, 17:09:09 Europe/Warsaw (16:09:09 UTC).
- SHA-256: `D74F2D7684115E6A8EDE1B2FF443DE5D94F91C45675B740D7F041347246161AC`.
- `output-metadata.json` подтверждает variant `debug`, applicationId `com.example.citygame`, versionCode 1, versionName 1.0.

Установка и проверка на устройстве в этап не входили и не выполнялись.

## Сводка команд

| Проверка | Код / результат | Доказательство |
| --- | --- | --- |
| Сверка двух наборов документов | Успех | Совпавшие SHA-256 четырёх документов |
| `git --version` | 0 | 2.51.0.windows.2 |
| `git rev-parse --show-toplevel` | 128 | Репозиторий не распознан; повтор вне ограниченного доступа подтвердил проблему |
| `git status --short --branch` | 128 | Тот же результат |
| Повторный `git rev-parse --show-toplevel` после `git init` пользователя | 0 | Корень CityGame |
| Повторный `git status --short --branch` | 0 | Новая ветка master без коммитов, файлы untracked |
| `git symbolic-ref --short HEAD` | 0 | master |
| `git rev-parse --verify HEAD` | 128, ожидаемо | Коммитов ещё нет |
| `java` / `javac` до временной настройки | Команды не найдены | Отсутствуют в PATH |
| Wrapper до настройки JAVA_HOME | 1 | Java не найдена |
| Wrapper с JDK, без доступа к загрузке | 1 | `Permission denied: getsockopt` |
| Wrapper `--version` с разрешённым доступом | 0 | Gradle 9.4.1 / launcher JDK 21.0.10 |
| Unit-тесты `--rerun-tasks --info` | 0 | 5 tests, 0 failures/errors/skipped; свежие XML и HTML |
| `:app:assembleDebug --info` | 0 | APK упакован текущим запуском |
| Чтение эффективных инструментов через временный init | 0 | Build Tools 36.0.0 |

## Изменения и итоговая приёмка

Файлы исходного кода, тестов, конфигурации сборки и глобальные настройки не изменялись. Исправления конфигурации для тестов и сборки не потребовались. `JAVA_HOME` задавался только на время отдельных процессов PowerShell. Gradle использовал свои обычные локальные кэши и создал результаты в `app/build`; недостающие сборочные зависимости были получены при разрешённом запуске.

Агент изменил только отчёт и отметки выполнения в двух копиях `tasks.md`. Git инициализирован пользователем. Сравнить проект с Git-коммитом пока невозможно, поскольку коммитов ещё нет; отчёт не заявляет наличие чистого Git-diff.

При повторной проверке даты изменения обоих файлов unit-тестов, `app/build.gradle.kts`, `settings.gradle.kts` и `gradle/libs.versions.toml` совпали с первичной проверкой. Сохранённые XML повторно прочитаны: 5 tests, 0 failures/errors/skipped; HTML присутствует. SHA-256 APK совпал с подтверждённой сборкой. Новый запуск тестов/сборки в этом продолжении не выполнялся: изменения конфигурации или исходников не обнаружены, пользователь добавил только Git-метаданные. Используются успешные запуски этого же этапа, описанные выше.

Проверка требований:

- Git: доступен, ветка и отсутствие коммитов зафиксированы, рабочие файлы сохранены.
- Окружение: фактические и объявленные версии разделены; настройка JDK/SDK и доступ к зависимостям описаны.
- Unit-тесты: успешный фактический запуск всех пяти существующих тестов подтверждён отчётами.
- Debug-сборка: успешный запуск и APK с проверенным хешем подтверждены.
- Повторение: команды, предварительные условия и пути результатов приведены.
- Блокеры: JAVA_HOME задан для процесса, ограничение загрузок обойдено разрешённым доступом, Git инициализирован пользователем. Нерешённых блокеров нет; исправлений конфигурации сборки не требуется.
- Объём: код, тесты и игровые правила не изменены; задачи следующих этапов не выполнялись.

Итог: этап 0 завершён, **10/10 задач**. Чекбоксы в OpenSpec и `codex_artifacts/stage_0/tasks.md` синхронизированы. Архивирование изменения и начало этапа 1 автоматически не выполняются.
