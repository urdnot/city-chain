# Ландшафтный эмулятор для компоновки A

Отдельный профиль: `CityGame_Manual_Landscape_A_API24`, Android 7.0/API 24, google_apis/x86_64. Постоянная геометрия 1440×2304 px/320 dpi, в landscape **1152×720 dp**. Это укрупнённый экран для проверки A с обычной открытой русской IME, а не замена телефонной матрице.

## Открыть окно эмулятора

В PowerShell из корня проекта выполните следующую команду. Она открывает видимое окно (без `-no-window`). Если профиль уже работает, повторно запускать его не надо. Порты 5562/5563/8558 должны быть свободны; другой эмулятор на 5554 может продолжать работать.

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd CityGame_Manual_Landscape_A_API24 -port 5562 -grpc 8558 -grpc-use-token -no-snapshot -gpu swiftshader
```

Первый холодный старт может занять около минуты. Дождитесь Android; для команд приложения откройте второе окно PowerShell:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5562 wait-for-device
& $adb -s emulator-5562 shell getprop sys.boot_completed
```

Продолжайте, когда последняя команда выводит `1`. В проверках использовалась та же конфигурация запуска с дополнительными `-no-window -no-audio -no-boot-anim` для фонового снятия доказательств; само интерактивное Qt-окно отдельно не проверялось.

## Установить текущую сборку и открыть приложение

Из `C:\Users\urdno\Documents\Projects\Android\CityGame`:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug --console=plain
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb -s emulator-5562 install -r .\app\build\outputs\apk\debug\app-debug.apk
& $adb -s emulator-5562 shell am start -W -n com.cosmicpickle.citychain/.MainActivity
```

APK уже установлен. Для повторного открытия достаточно последней команды.

## Проверить A

1. Нажмите «Старт» в главном меню, дождитесь первого города.
2. Нажмите на поле города. Дождитесь полного открытия клавиатуры.
3. Должна появиться штатная Android Keyboard (AOSP), русская раскладка. Если видна английская — нажмите глобус. Русская включена в настройках языков; после перезапуска активный русский сохранён.
4. История слева, очки/сообщение справа, ввод с подтверждением снизу одновременно видимы над клавиатурой. Проведите по правой части вверх: внешняя компоновка не должна прокручиваться. Отдельная прокрутка истории остаётся доступной.
5. Введите подходящий город по требуемой букве и подтвердите. Обычное «Молодец!» также помещается. Первый город случайный; пример измеренного прогона: Мито → Омск → Киншаса.

Измеренный результат: H=509 px, минимум 429 px, запас **40 dp**. API 24 не показывает метку A через UIAutomator; доказательство геометрическое, с проверкой отсутствия внешней прокрутки. PNG и JSON находятся в `build/manual-testing/landscape-a/`. Длинный текст, другая IME или большой fontScale могут дать C.

## Восстановить ориентацию и проверить параметры

Только для этого serial:

```powershell
& $adb -s emulator-5562 shell settings put system accelerometer_rotation 0
& $adb -s emulator-5562 shell settings put system user_rotation 1
& $adb -s emulator-5562 shell settings put system font_scale 1.0
& $adb -s emulator-5562 shell settings put secure show_ime_with_hard_keyboard 1
& $adb -s emulator-5562 shell wm size
& $adb -s emulator-5562 shell wm density
```

Ожидается `Physical size: 1440x2304`, `Physical density: 320`, без Override. `wm size` сообщает физические портретные размеры даже при landscape: фактический PNG/UI имеет 2304×1440 px, rotation=1. Не применяйте `wm size`/`wm density` overrides ради A.

## Устройство профиля и повторное создание

Файлы: `%USERPROFILE%\.android\avd\CityGame_Manual_Landscape_A_API24.ini` и отдельная `.avd`-папка. Исходный установленный образ: `%LOCALAPPDATA%\Android\Sdk\system-images\android-24\google_apis\x86_64`. Создание выполнялось `avdmanager create avd -n CityGame_Manual_Landscape_A_API24 -k "system-images;android-24;google_apis;x86_64" -d pixel` с ответом `no` на custom hardware; повторять при существующем имени не нужно.

У выключенного нового AVD в config.ini заданы hw.lcd.width=1440, hw.lcd.height=2304, hw.lcd.density=320, hw.initialOrientation=landscape, hw.keyboard=no, hw.ramSize=1536, skin.name=1440x2304, skin.dynamic=yes, hw.gpu.enabled=yes, hw.gpu.mode=swiftshader, showDeviceFrame=no. Копия — `build/manual-testing/landscape-a/config-final.ini`. Настройки языка: Android Settings → Languages & input → Virtual keyboard → Android Keyboard (AOSP) → Languages; выключить Use system languages, включить Russian, выбрать глобусом в клавиатуре.

Закрывайте новый эмулятор штатным закрытием его окна. Он подготовлен выключенным; после запуска данные настроек сохраняются, новая партия начинается через главное меню. Флаг `-no-snapshot` исключает зависимость от снимка старой игровой сессии. Прежние AVD и cold/warm не менялись. Полная ручная приёмка 17.2/17.3 этой подготовкой не выполняется.
