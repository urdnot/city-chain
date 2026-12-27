# Проверка Battle

## Прототип перед утверждением

- Standard API 24, 786×1704, 320 dpi, fontScale 1.0, тема тетради/RU, три щита: `standard-portrait.png`.
- Compact API 24, 1280×720 в альбоме, 320 dpi, fontScale 1.0, тёмная тема/UK, три щита и пять жизней: `compact-landscape.png`, `5556-final-ime.png`.
- Wide API 24, 1600×960 в альбоме, 240 dpi, fontScale 1.0, светлая тема/EN, последний щит из трёх и пять жизней: `wide-landscape.png`, `wide-final-ime.png`. Дополнительный критерий компактной панели обеспечивает видимость кольца при IME.
- `standard-five-endings.png` — промежуточный снимок пяти букв до уточнения их адаптивного шрифта. Предварительные PNG с суффиксами `-ime.png` без `final` содержат более раннюю итерацию.
- Пользователь запросил дополнительные визуальные правки; ожидается их описание. До утверждения новый UI не подключён к живому экрану, включение механики в штатном Android Runtime временно заблокировано флагом `BattlePresentationApproved`.

## Проверки до утверждения

- Полный JVM-прогон game-core, app и console-game — 456 тестов без падений. Дополнительно два теста Android-координатора (победа от урона и таймаут с паузой) прошли в следующем JVM-прогоне app.
- Консольный тест ранее ожидал версию каталога до исключения районов. Обновлены только ожидаемые версия и числа из текущего манифеста; каталог не изменялся. Все 24 теста консоли прошли, включая прежний Hard.
- Standard — 8 инструментальных тестов (BattlePresentationTest и SurvivalPresentationTest); Compact с fontScale 1.3 — 2 теста сводки и IME; Wide — 1 тест сводки и IME. Все прошли, логи рядом.
- Проверка миграции: старые незавершённые Medium/Hard удаляются при чтении, не изменяя другие ключи и статистику; новый формат сохраняет состояние боя.

- Повторные снимки после адаптации пяти атакующих букв и варианта щита на длину: `standard-five-endings-final.png`, `compact-length13.png`.
- `:app:assembleDebug` и `:app:assembleRelease` завершились успешно до штатного подключения Battle.

## Вторая итерация оформления

- По замечанию пользователя заменён вектор мечей, изменены пропорции щитов в портрете. Скриншоты `revised-portrait.png` и `revised-landscape.png`: Standard API 24, 786×1704/1704×786, 320 dpi, fontScale 1.0, тема тетради/RU, три щита. В портрете сохраняются центры и координаты порогов, ширина увеличена, высота ограничена 34 dp и отношением 1.1:1.
- Debug и AndroidTest APK успешно собраны; BattlePresentationTest — 2 теста без падений, включая проверку новой геометрии, логического порога, стабильности после снятия и всех тем. Лог `revised-presentation-tests.log`.
- Ожидается утверждение второй итерации перед подключением.

- Третья итерация: увеличен зазор между портретными щитами. Снимок `revised-portrait-shield-gap.png` (те же параметры Standard). BattlePresentationTest: 2 теста прошли, включая проверку зазора не менее 12% шага. Лог `revised-shield-gap-tests.log`. Ожидается утверждение.
- `revised-landscape-ime.png` — компактная панель с новой иконкой мечей на Standard API 24 (1704×786, 320 dpi, fontScale 1.0, RU, тема тетради). Реальная IME открыта (`mInputShown=true`).

- Четвёртая итерация: множитель справа от шкалы здоровья, центры совпадают по вертикали; сердца и сообщение выровнены под шкалой; щиты 18 dp при шкале 13 dp. Снимки `revised-landscape-toolbar-aligned.png` (Standard/RU/тетрадь/fontScale 1.0) и `revised-compact-toolbar-aligned.png` (Compact/UK/тёмная/fontScale 1.3, пять жизней). Реальная IME открыта на обоих. `LandscapeOverviewTest#battleToolbarKeepsHealthShieldsAndInputAvailableWithIme` прошёл на обеих конфигурациях с геометрическими проверками и кликом по исправлению; логи `revised-5554-toolbar-tests.log`, `revised-5556-toolbar-tests.log`. Ожидается утверждение.

## Утверждение и итоговая интеграция

- Пользователь утвердил портретный макет с увеличенными промежутками и компактную альбомную панель после выравнивания кольца, жизней и сообщений. `BattlePresentationApproved` удалён, Android Runtime для Hard включает Сражение, GameScreen передаёт состояние боя в UI.
- `final-wide-toolbar.png` — Wide API 24, 1600×960, 240 dpi, fontScale 1.0, EN/светлая тема, последний щит из трёх и пять жизней, открытая реальная IME.
- Gradle `:app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:testDebugUnitTest :game-core:test :console-game:test` успешен. Результаты XML: game-core 202, app 232, console-game 24, всего 458, ошибок нет. Debug/AndroidTest APK после уточнения проверки реального каталога также собраны.
- Инструментальные тесты финального интерфейса Compact (fontScale 1.3) 2/2 и Wide 1/1. Standard первый запуск прервался из-за SIGSEGV в системном процессе `system_server` API 24 (android.display, memcpy); повторный последовательный запуск 8/8, включая полную победу от урона, паузу/потерю жизней Сражения, Выживание, продолжение Easy, Back в полной победе, геометрию и реальные каталоги трёх языков/трёх режимов. Логи `final-5554-integration-tests.log`, `final-5554-integration-retry.log`, `final-5556-integration-tests.log`, `final-5558-integration-tests.log`.
- Настоящее приложение MainActivity на Compact API 24, EN/тетрадь/fontScale 1.0: из главного меню начата новая партия Battle, случайные буквы r/v, здоровье 20 400, одна защита на два города 7+, три жизни. `final-live-portrait.png`. Реальный ответ Salvador: 30 очков, здоровье 20 370, серия щита 1/2, новый набор z/u, ответ AI Radevormwald. `final-live-move.png`. Ответ Dushanbe снял щит, счёт 60, буквы p/o/a. Пауза, выход в меню, остановка процесса и запуск снова: Continue EN — Elgin, восстановлены здоровье 20 370/20 400, счет 60, три жизни, снятый щит и три буквы. `final-live-paused.png`, `final-live-restored.png`. Открытие реальной IME после поворота: `final-live-landscape-ime.png`, шкала, кольцо, три сердца и ввод видны.
- Release APK `app-release-unsigned.apk` 23 541 461 байт; в DEX есть BattleHealthBar и OpponentHealthDepleted. Нет GamePrototypeActivity, BattlePresentationTest и BattlePresentationApproved. Физические устройства не использовались.
- `openspec validate battle-mode --strict`: valid. CLI предупреждает о порядке архивирования зависимых предыдущих изменений, указанном в tasks.md.
- Дополнительный Standard прогон регрессий диалога обычного выхода (отмена/подтверждение, сохранение геометрии) и SurvivalPresentationTest: 8/8. Лог `final-exit-survival-tests.log`. Итоговый адресный прогон после подключения: 19 инструментальных тестов без падений (Standard 16, Compact 2, Wide 1); первоначальный системный сбой устранён повтором.
