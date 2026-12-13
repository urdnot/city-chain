# Проверка

- Сборка `:app:assembleDebug` и `:app:assembleDebugAndroidTest` прошла.
- `HistoryCountryTest` и `GameInputTest` — 31 JVM-тест прошёл. Включено восстановление признака самостоятельного хода из сохранённой партии.
- Compact API 24 — 5 целевых тестов `CaptionHistoryPresentationTest` прошли. Проверены габариты маркера, перенос названия, эталон портретной ширины для EN/RU/UK, семантика и удержание.
- Standard API 24 — `GameRealCatalogTest` прошёл. После продолжения партии сохранённая история и кружок были видны. Удержание кружка и названия открыло подтверждение GeoNames с правильным адресом.
- [Снимки и согласование](../../../../ui-design/approved/stage_16/player-move-indicator/approval.md) сохраняют итоговый приглушённый красный цвет в трёх темах.
