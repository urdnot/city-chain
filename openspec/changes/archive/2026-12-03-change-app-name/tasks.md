# Tasks

## 1. Обновление имени

- [x] 1.1 Заменить только app_name=CityGame на City Chain в app/src/main/res/values/strings.xml, values-en/strings.xml и values-uk/strings.xml. Проверить XML, три одинаковых значения и отсутствие других переопределений; убедиться, что остальные строки, game_title, manifest, package и build-конфигурация не менялись.

## 2. Адресная проверка

- [x] 2.1 Выполнить :app:assembleDebug и :app:processReleaseResources с JAVA_HOME. Проверить через aapt2 итоговый app_name/label для default/en/uk, сохранение applicationId и ссылок application/MainActivity на тот же ресурс. Сохранить команды и результаты в build/change-app-name/verification.md и выполнить openspec validate change-app-name --strict. Не запускать эмуляторы, Git, установку или тесты игры и не добавлять постоянные тесты для строковых констант.
