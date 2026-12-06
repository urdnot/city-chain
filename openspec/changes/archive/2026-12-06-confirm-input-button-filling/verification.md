# Проверка на CityGame_Manual_Standard_API24

Сборки debug и androidTest прошли. На [портретном](portrait.png) и [альбомном](landscape.png) снимках направление градиента, скругление и белый треугольник соответствуют [варианту 1](variants.png). Минимальный расчётный контраст белого с заливкой составляет 4,35 к 1 у верхнего края.

Тест submitFillTracksTurnAndTheme прошёл отдельно в каждой ориентации. Он проверяет цвета в трёх темах, блокировку, отправку через IME, приглушение и восстановление. Тест correctionKeepsButtonsBrightAndEditorActive прошёл в портретной ориентации для всех тем. Всего три успешных запуска.

Команды для повторения после установки обоих APK на эмулятор. Первую команду инструментального тестирования выполнить в каждой ориентации. Снимок submit-Notebook.png сохраняется в каталоге внешних файлов приложения и перезаписывается при следующем запуске.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --offline
adb shell am instrument -w -e captureSubmit true -e class 'com.example.citygame.session.GameInputActivityTest#submitFillTracksTurnAndTheme' com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class 'com.example.citygame.session.GameInputActivityTest#correctionKeepsButtonsBrightAndEditorActive' com.cosmicpickle.citychain.test/androidx.test.runner.AndroidJUnitRunner
```
