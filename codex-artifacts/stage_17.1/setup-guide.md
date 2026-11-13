# Подготовка среды 17.1

Работа ведётся по `prepare-portrait-manual-test-environment`. Только подготовка: игровые сценарии 17.2/17.3 и release-приёмка не выполняются.

## Инструменты и сборка

- JAVA_HOME: `C:\Program Files\Android\Android Studio\jbr`, OpenJDK 21.0.10.
- SDK: `%LOCALAPPDATA%\Android\Sdk`; ADB 37.0.0, emulator 36.5.11; API 24 google_apis/x86_64 revision 27.
- Используются native CLI: Python-wrapper не требуется. Предупреждение avdmanager об отсутствующем devices.xml образа не мешает работе с определением pixel из SDK.
- Сборка из корня: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat :app:assembleDebug --console=plain`.
- Зафиксированный APK: `build/manual-testing/stage_17/17.1/build/citygame-stage17-1-debug.apk`; хеш и происхождение — в `build/hashes.json`, `revision.txt`, `git-status.txt`, `working-tree.diff`, `apk-badging.txt` рядом.
- Адресовать устройство явно: `adb -s <serial> ...`; установка — `install -r <путь к APK>`, запуск — `shell am start -W -n com.example.citygame/.MainActivity`.

Не удалять личную установку при конфликте подписи и не применять pm clear к телефону/существующему AVD. Созданные для блока AVD имеют собственные userdata; старый CityGame_API_24 сохраняется.

Измерения профилей и состояния: [matrix.md](matrix.md), `build/manual-testing/stage_17/17.1/environment.json`. Все пять обязательных сред готовы.

## Запуск подготовленного AVD

Профили: `CityGame_Manual_Compact_API24`, `CityGame_Manual_Standard_API24`, `CityGame_Manual_Large_API24`, `CityGame_Manual_Wide_API24`. Их имена/параметры и финальные config.ini сохранены в inventory. Все имеют отдельные userdata; используемый serial при последовательном запуске — emulator-5560. Существующий emulator-5554 относится к прежнему CityGame_API_24 и не участвует в этой матрице.

Из корня проекта, PowerShell, последовательно для выбранного профиля:

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$profile = 'CityGame_Manual_Compact_API24'
Start-Process -WindowStyle Hidden -FilePath "$sdk\emulator\emulator.exe" -ArgumentList @(
    '-avd', $profile, '-port', '5560', '-grpc', '8556', '-grpc-use-token',
    '-no-window', '-no-audio', '-no-boot-anim', '-no-snapshot-save',
    '-gpu', 'swiftshader', '-memory', '1024'
)
. .\build\manual-testing\stage_17\17.1\environment-tools.ps1
Wait-StageDevice
Invoke-Snapshot 8556 LoadSnapshot stage17_1_cold
Wait-StageDevice
& "$sdk\platform-tools\adb.exe" -s emulator-5560 shell am start -W -n com.example.citygame/.MainActivity
```

Это воспроизведение проверенного запуска без окна; PNG и XML доступны через ADB. Для ручной работы с видимым окном можно запустить профиль через Android Studio, сохранив параметры образа/геометрии/рендерера, но такой способ в этом блоке отдельно не проверялся. Не запускать два профиля на одном serial/порту; после работы завершить только текущий профиль через `Stop-StageEmulator`. Вызовы SnapshotService используют штатную схему SDK, HTTP/2 .NET и короткоживущий локальный токен из discovery-файла; токен не копируется в отчёты. Новые библиотеки не устанавливались.

В emulator 36.5.11 прежние `adb emu avd snapshot ...` и `adb emu kill` недоступны. Использовать проверенные функции `Invoke-Snapshot` и `Stop-StageEmulator`, а не старые примеры из help. После LoadSnapshot ADB временно отключается: `Wait-StageDevice` обязателен. Первое холодное включение API 24 на этом хосте может занимать больше минуты; не считать ранний таймаут дефектом приложения. Функция ожидания предусматривает до 120 секунд плюс время команд.

## Cold и warm

- `stage17_1_cold`: общий APK установлен, приложение остановлено до первого запуска/входа в игру, preferences-файл с IME-ключами отсутствует. Настройки будут иметь штатные значения по умолчанию, пользовательских рекордов нет; стартовые записи появятся штатно при инициализации.
- `stage17_1_warm`: та же сборка и профиль после одного установочного входа в игру и открытия IME, запись завершена, приложение остановлено. В protobuf подтверждён `imeAvailableHeightPx`; присутствие `baseAvailableHeightPx` записано индивидуально в metadata, отсутствие базы допустимо. Значения чисел не декодировались и не подставлялись вручную.
- Восстановление warm: `Invoke-Snapshot 8556 LoadSnapshot stage17_1_warm`, затем `Wait-StageDevice`. Файл кэша после восстановления совпал по SHA-256 с сохранённым образцом на каждом AVD. Чтение образца: `adb -s emulator-5560 exec-out run-as com.example.citygame cat files/datastore/last_game_settings.preferences_pb`; для бинарного сохранения использовать `Read-DeviceBytes`, не текстовое перенаправление старого PowerShell.
- Вернуть исходное состояние: остановить приложение, загрузить cold и дождаться ADB. После проверки оставить cold и остановленный процесс; завершить профиль через `Stop-StageEmulator`. Снимки не сохраняют игровую RAM-сессию: перед ними процесс остановлен.

Снимки лежат в `%USERPROFILE%\.android\avd\<имя>.avd\snapshots\`; восемь snapshot.pb и их хеши перечислены в `snapshot-manifests.json`. Измерения/PNG/raw outputs отдельно лежат в build/manual-testing/stage_17/17.1/<id>/. При смене APK/образа/геометрии старую отметку готовности не переносить автоматически. Если материалы build удалены, восстановить точно идентифицированную сборку/инструкции и подтвердить совместимость, прежде чем использовать старые снимки.

## Настройки и ограничения

AVD baseline: portrait, fontScale 1.0, 320 dpi, светлая система, трёхкнопочная навигация, экранная AOSP LatinIME 7.0. При калибровке выбрана английская QWERTY, русский subtype присутствует в XML системной IME; переключение вариантов не проверялось. Первый баннер предложения контактов на клавиатуре сохранён как наблюдённое исходное состояние. Не выдавать поддержку русского subtype за проверенный ввод партии.

API 24 не даёт жестовую системную навигацию; это ограничение передано будущему блоку 17.3. Средства доступности инвентаризированы, но аудит озвучивания/48 dp/контраста не проводился.

Телефон `phone` — Samsung SM-A256B, API 36. Его serial и фактические параметры находятся в локальном environment.json. Установка общего APK через `install -r` прошла без удаления личных данных. На телефоне не менялись fontScale, тема, навигация, язык IME или кэш; открыто только штатное меню. Существующие cold/warm не создавались. При следующем подключении сначала проверить serial/авторизацию и идентичность APK.

## Повторное создание среды

AVD создавались через `avdmanager create avd -n <имя> -k "system-images;android-24;google_apis;x86_64" -d pixel` без перезаписи существующих имён. Геометрию задают hw.lcd.width/height/density и skin.name; точные финальные значения — в inventory/*-final-config.ini. Матрица dp×2 даёт px: 720×1280, 786×1704, 824×1830, 960×1600. Сначала подготовить baseline и установить общий APK, затем cold, установочное открытие IME и warm; повторить проверку восстановления обоих. Вспомогательные команды фактической подготовки сохранены рядом в environment-tools.ps1/prepare-remaining.ps1; повторный запуск подготовки не является способом очистки существующего профиля.
