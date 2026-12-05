# Проверка 5 декабря 2026 года

Собраны debug APK и тестовый APK. Прошёл 21 адресный JVM-тест (19 GameInputTest и 2 AiReplyDelayTest).

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest --tests "*GameInputTest" --tests "*AiReplyDelayTest" :app:assembleDebug :app:assembleDebugAndroidTest
```

Единственный эмулятор — CityGame_Manual_Standard_API24, Android 7.0, emulator-5588. После установки обоих APK выполнены два теста. Оба прошли, итоговый журнал сохранён локально в build/quiet-standard-final.log.

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s emulator-5588 shell am instrument -w -e class "com.example.citygame.session.CompletionActivityTest#hintedMoveStaysSilentDuringDelayExecutionAndReturn,com.example.citygame.session.CompletionActivityTest#paidHintRestoresFieldAndChargesActualPriceBeforeManualConfirmation" com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```

Проверены подтверждение кнопкой и действием IME, пустой текст во время задержки, выполнения ответа и после возврата хода, пересоздание экрана, размеры блока и кольца. На следующем самостоятельном ходе снова видны ожидание и похвала. Проверены штраф и отсутствие награды за подсказанный город.

Проверка доступности охватывает текст и отсутствие отдельного описания в семантике Compose. Озвучивание TalkBack вручную не проверялось. Полная матрица устройств не запускалась.
