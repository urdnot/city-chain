# Проверка границы шкалы

5 декабря 2026 года. Собраны debug APK и тестовый APK. Прошли 4 JVM-теста ScorePopupGeometryTest и все 10 инструментальных тестов ScoreGainPresentationTest на CityGame_Manual_Standard_API24 (786 × 1704, 320 dpi). Другие устройства не запускались.

На [снимке отладочного игрового экрана](score-half.png) показана тема тетради и счёт 3 300 из 6 600. На высотах y = 231, 259 и 287 пиксели обводки #416F9D занимают одни и те же столбцы x = 392 и 393. Это вертикальная линия толщиной 2 px (1 dp). Внешние углы округлены, подписи читаются.

Новый тест проверяет геометрию в теме тетради при 0%, 2%, 50%, 98%, 100% и превышении цели, а также на промежуточных кадрах роста и снижения. Остальные тесты охватывают переключение тем, смену направления, расположение сумм и сохранение геометрии. После уточнения допуска на сглаживание весь класс повторно прошёл на том же эмуляторе.

## Команды

После сборки установить оба APK на выбранный эмулятор перед запуском инструментальных тестов.

```powershell
.\gradlew.bat --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --tests "*ScorePopupGeometryTest"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5588 shell am instrument -w -e class com.example.citygame.design.ScoreGainPresentationTest com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
& $adb -s emulator-5588 shell am start -S -W -n com.cosmicpickle.citychain/com.example.citygame.design.GamePrototypeActivity --ez scoreBar true --el score 3300 --es theme notebook --ei previewOrientation 1
```
