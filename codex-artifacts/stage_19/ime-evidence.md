# IME: итоговые свидетельства

| Режим | Фактическая среда | Доказательство |
|---|---|---|
| Portrait A | Standard393×852dp, native IME | logs/ime-frames-evidence/native-hidden.json:11 Closing кадров, unchanged offsets/scroll/origin; test Passed. Реальные release-партии Standard отдельно в standard-manual. |
| Portrait B | Wide480×800dp, native IME | logs/wide-native-frames/native-hidden.json:11 Closing кадров B,1/1 Passed6.739s; available651px. Реальный release wide-manual/portrait-1-accepted-ime.png показывает score скрыт, остальные секции целиком; после Back score50 вернулся. |
| Portrait C | Compact360×640dp, native IME | logs/compact-native-frames/native-c-hidden.json:11 Closing кадров C;1/1 Passed5.44s; offsets/scroll/origin фиксированы, после Closed original offsets восстановлены. Режим и параметры проверены явными assertions, тест не пропускается при неподходящей среде. Реальная release-геометрия отдельно в compact-manual/compact-variants. |
| Controlled A/B/C/interrupt | Общие production-компоненты, заданные высоты/фазы | logs/ime-frames-evidence/controlled-*.json; первые кадры с cache0/900, фиксация C/B до Closed, прерванное закрытие/повторное открытие, крупный текст. Это сценарии с override, не настоящие размеры клавиатуры. |
| Landscape A | Дополнительный1152×720dp, release-real | landscape-a-manual/landscape-a-retry-accepted-ime.png/xml: история/счёт/сообщение/ввод помещаются между app bar178px и IME687px, колонки1080px и gap32px;20/20 очков. |
| Landscape C/rotation/cache | Реальные четыре базовых профиля и телефон + controlled guards | native PNG/XML всех8 партий каждого профиля; LandscapeGamePresentationTest3/3, roundtrip ACC004, guard запрещает даже чтение cache в landscape; handoff8 комбинаций с настоящими анимациями после восстановления. |

Native-кадры снимаются существующим debug-прототипом общих компонентов с fixture и известной базой; поле controlled:false в JSON означает отсутствие viewport/motion override. Оно не превращает fixture в реальную release-партию или настоящий DataStore. Release-real screenshot/ходы приведены отдельно. Native-C использует seeded base1000 и long-content, а настоящий DataStore/warm owner проверен ImeCacheIntegrationTest и SettingsStorageTest.

Два сохранённых значения: ImeCacheIntegrationTest.latestAReopensAfterBAndCWithoutInvalidatingGameOrDifficulty на тесной среде Passed; ACC004 сохраняет запрет записей во время landscape и сравнивает возврат к реальной портретной геометрии без фиксированных случайных чисел. AppTaskExitTest fresh-owner/SettingsStorageTest подтверждают durable-настройки и отсутствие новой игры в RAM после нового owner. SharedSettingsRepository JVM-тесты проверяют ошибки записи, сохранность RAM и старые durable-значения.

На чистом landscape-A файл DataStore вообще не создавался; в Wide после portrait+landscape сохранилась портретная651px, а не ландшафтная высота. Original snapshots восстановлены после тестов. Политика IME/production-компоновка в этой приёмке не изменялась.
