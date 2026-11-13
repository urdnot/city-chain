# Итерация 001: строка селекторов в ландшафте

Статус: итерация явно утверждена пользователем 2026-11-13 сообщением «утверждаю». Утверждённая компоновка подключена к штатному меню; временный переключатель удалён.

## Решение

MainMenuContent использует текущую ориентацию и временный параметр landscapePrototype. В landscape сложность/язык занимают равные доли строки с промежутком 14 dp; кнопки сохраняют полную ширину. В portrait остаётся прежняя Column. Группа в обычном fontScale уменьшилась на 76 dp: вместо двух селекторов по 62 dp и промежутка остаётся одна строка 62 dp. Равные ширины, общий верх и совпадение внешних границ с кнопками проверены на компактной и широкой конфигурациях.

Центрирование, отдельные сообщения и внешняя прокрутка сохранены. Поля/шрифты/минимальные области действий не уменьшались. Стрелки и callbacks переиспользованы. Текущее значение не переносится в собственное состояние меню.

Алгоритм shortenCountryName без изменения тела вынесен в нейтральный shortenWithDots; CountryCaption использует тот же алгоритм. В ландшафтном меню он измеряет titleMedium в центральной области между стрелками, даёт одну строку с буквальными U+002E `...`, а семантика текста сохраняет полное значение. Никаких новых языков или моделей данных не добавлено; длинные названия — только фикстура. В портрете сохраняется прежний Text.

## Проверки и материалы

Основные материалы: build/design-previews/landscape-orientation-components-layout/iteration-001/. Подкаталоги compact и wide содержат PNG и metadata отдельных состояний с API, полным размером в px/dp, dpi, ориентацией, fontScale и fixture. fontScale 2 задаётся CompositionLocal в тесте, а не изменением настройки Android.

Проверки выполняются на существующем emulator-5554/API 24 с временным effective wm size/density: compact 720×1280 px/320 dpi и wide 960×1600 px/320 dpi. В landscape — 640×360 и 800×480 dp. Подготовленные AVD/cold/warm блока 17.1 не используются и не перезаписываются. По завершении effective overrides возвращаются к исходным 1080×1920 px/420 dpi; временный screen timeout также восстанавливается.

Промежуточные проблемы проверочного окружения устранены: регрессия страны первоначально была запущена на слишком узком экране и затем успешно повторена на исходном размере без ослабления ожиданий. Для стабильного первого кадра debug-host получил previewOrientation, применяемый только при первом создании Activity; повторное применение при пересоздании мешало тесту поворота. Добавлено ожидание готовности окна. Итоговые проверки поворота прошли на обоих размерах; production Activity и хранилища не менялись.

Итог: 3 JVM-теста HistoryCountryTest прошли; debug APK и test APK собраны. Успешно выполнены 14 UI-проверок по конфигурациям (11 разных методов): 7 существующих проверок меню и 1 регрессия подписей стран на исходном экране, по 3 новых проверки на compact/wide. Итоговые журналы: portrait-regression-tests.txt (8), compact-final-tests.txt и wide-final-tests.txt (по 2 успешных проверки длинных значений/ошибки), compact-rotation-final.txt и wide-rotation-final.txt (по 1 успешной проверке поворота). В final-tests сохранены и прежние неуспешные попытки поворота до исправления debug-host.

Просмотрены все 12 PNG: по 6 на профиль (portrait-ready, landscape-ready, landscape-long-values, landscape-long-values-font2, landscape-error-font2-top/bottom). При fontScale 2 на компактном экране группа требует прокрутки; нижние действия и retry достижимы, наложений нет. В обычном масштабе обе колонки равны, текст помещается или заканчивается тремя точками. Полные значения проверены в Compose semantics, области стрелок не менее 48 dp. Ручной сеанс TalkBack не проводился.

Проверено восстановление wm size/density: Physical 1080×1920 / 420 dpi без override. screen_off_timeout до/после равен 2147483647. Системный fontScale не менялся. PNG сохраняют полный системный снимок, включая чёрные поля эмулятора при временном изменении размера; JSON указывает размер всего снимка, а не границы окна приложения.

## Границы оценки

Утверждённые исходные PNG и metadata сохранены отдельно в ui-design/approved/landscape-orientation-components-layout/iteration-001/. Прежние эталоны не заменялись. Игровой экран, IME-кэш, SQLite/DataStore/Room и правила игры в этой итерации не менялись.

## Подключение после утверждения

В MainMenuContent удалён параметр landscapePrototype: обе оболочки используют одну ветвь, выбираемую только по LocalConfiguration.orientation. Из debug-host удалён landscapeSelectors; previewOrientation остаётся только техническим параметром начальной ориентации тестового окна. Настройки, coordinator и ViewModel не изменены.

Новая rotateDuringPendingWriteKeepsSelectionAndStartsCurrentDifficulty проверяет штатный UI через MenuTestHost, наследующий MainActivity: быстрый выбор Expert, блокировка первой записи, portrait → landscape → portrait, сохранение владельца ViewModel/menuContext, одна запись Medium до снятия блокировки, старт с Expert до окончания записи и итоговая последовательность Medium/Hard/Expert без лишних событий от поворота.

productionMainActivityStartsRealAssetWithoutChangingUserSettings дополнительно снимает обе ориентации настоящей MainActivity, сохраняет выбранные настройки при повороте и запускает реальную партию из asset. PNG просмотрены: строка селекторов равная, кнопки полной ширины, портретный порядок сохранён. Снимки и metadata: build/design-previews/landscape-orientation-components-layout/integrated/native-{portrait,landscape}.{png,json}. API 24, 1080×1920 / 1920×1080 px, 420 dpi, системный fontScale 1; metadata берёт текущую конфигурацию Activity.

После подключения прошли 10 JVM-тестов (MenuCoordinatorTest: 7; HistoryCountryTest: 3), debug/test APK собраны. MenuActivityTest, MenuScreensTest и MainMenuPresentationTest: 19/19 успешны, включая прежние рекорды, закрытие, ошибки/retry, настоящий DataStore/Room и реальный каталог. Журнал menu-integration-tests.txt находится рядом с контрольными снимками.

Повтор LandscapeMenuPresentationTest после удаления переключателя: 3/3 успешны; всего после подключения 22 UI-теста. Ландшафтные fontScale/длинные значения/retry и поворот проверены в той же общей реализации. Журнал landscape-presentation-tests.txt и снимки presentation/ находятся в integrated/. Временная фиксация системной ориентации восстановлена (accelerometer_rotation=1, user_rotation отсутствует); wm size/density остались исходными без override. SHA-256 утверждённых копий PNG/metadata совпадает с исходниками. OpenSpec strict validation и git diff --check пройдены. Ручной TalkBack и следующие этапы не выполнялись.
