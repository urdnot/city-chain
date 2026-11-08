# Tasks

Только этап 8. Реализация — после отдельного запроса apply. Canonical checklist здесь; proposal/design/specs/tasks в codex-artifacts/stage_8 являются точными копиями. При apply после каждой отметки синхронизировать stage_8/tasks.md. Не редактировать общий план и этапы 0–7, не реализовывать UI/координатор/рекорды.

## 1. Зависимости, контракт и формат

- [x] 1.1 Добавить минимальные app-зависимости Preferences DataStore 1.3.0 и необходимую Coroutines/test-поддержку через version catalog без обновления AGP/Kotlin/Compose/minSdk. Проверить dependency graph и сборку app, совместимость AAR с API 24, согласованные Coroutines runtime/test и отсутствие новых зависимостей у game-core.
- [x] 1.2 Добавить LastGameSettings/Repository API и mapper ключей difficulty/language с явными easy/medium/hard/expert/ru. Локальными тестами проверить все режимы, Easy/Russian defaults, отсутствие каждого ключа, неизвестные коды/типы и сохранность второго поля/неизвестных ключей; документировать формат/defaults и границу без SessionConfig в app/README.md.

## 2. Долговременные настройки и ошибки

- [x] 2.1 Реализовать PreferencesLastGameSettingsRepository с Flow/read и suspend setters отдельного поля через атомарный edit без собственного изменяемого кэша и fire-and-forget записи. На реальном временном DataStore проверить round-trip каждого режима, повторное открытие после cancelAndJoin владельца, два наблюдателя, быстрые ordered updates, concurrent updates разных полей и неизменность исходных байтов при чтении неизвестного значения. Документировать семантику commit и порядка конкурентных обновлений.
- [x] 2.2 Сохранить явные IO/corruption/cancellation failures без emit(defaults), удаления файла или corruption reset handler. Тестовыми сбоями проверить read/Flow/write failure, отсутствие частичного обновления, успешный явный retry после временной ошибки и отмену до commit; реальным повреждённым файлом проверить CorruptionException и сохранность его байтов. Документировать retry, отличие неизвестного поля от повреждения и отсутствие автоматического сброса; не строить UI восстановления.

## 3. Владелец Android-хранилища

- [x] 3.1 Добавить ленивый applicationContext owner одного production DataStore/Repository для filesDir/datastore/last_game_settings.preferences_pb и изолированную file/scope factory для тестов. Android-тестами проверить повторное получение одного владельца, чтение/запись/новое открытие изолированного файла без каталога/движка, отсутствие изменений asset и корректное освобождение scope перед reopen. Не подключать компонент к MainActivity; добавить в app/README.md минимальный пример API, lifetime и отсутствие сохранения партии.

## 4. Интеграционная проверка этапа

- [x] 4.1 Выполнить :app:testDebugUnitTest :app:lintDebug :app:assembleDebug и :app:connectedDebugAndroidTest на Android API 24; отдельно -PcoreOnly=true :game-core:test. Зафиксировать реальные команды/среду/результаты в разделе проверки app/README.md, проверить отсутствие UI/сессионных/рекордных изменений и полное совпадение proposal/design/specs/tasks с codex-artifacts/stage_8. Недоступную проверку не отмечать выполненной; завершить openspec validate persist-last-game-settings --strict и git diff --check.
