# Tasks

## 1. Удаление избыточных assertions

- [x] 1.1 В GameContent заменить `request!!.sessionId` на `request.sessionId` и `request!!.id` на `request.id`, не меняя условия, состояние редактора или порядок SideEffect. Выполнить `:app:compileReleaseKotlin` с JAVA_HOME Android Studio JBR; сохранить журнал и подтвердить отсутствие указанных Unnecessary non-null assertion для DraftCursorRequest. Не использовать suppressions или отключение предупреждений. По diff подтвердить, что production-изменение ограничено двумя операторами, результаты кратко записать в заметку изменения.
- [x] 1.2 Для адресной регрессии выполнить только существующий GamePresentationTest.hintCursorEndsForEveryLengthAndManualSelectionSurvivesUpdates на одной текущей конфигурации эмулятора (сборка debug/test APK по необходимости). Зафиксировать успешный результат; не добавлять новые тесты, не запускать полный набор, матрицу устройств, screenshots или бенчмарки.

## Планирование

Specs намеренно пропущены через skip_specs: true: контракт приложения не меняется. Условный design.md не создаётся, поскольку локальное удаление двух избыточных операторов не требует архитектурного решения, миграции или новых зависимостей. Способ правки и проверки полностью определён выше и в proposal.md.
