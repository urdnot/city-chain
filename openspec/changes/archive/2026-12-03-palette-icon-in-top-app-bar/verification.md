# Проверка palette-icon-in-top-app-bar

Дата: 2026-11-23. Итерация 001. Результат: PASS. Визуальное утверждение пользователем отдельно не заявляется; изменение не архивировано.

## Реализация

- Добавлен `app/src/main/res/drawable/ic_palette.xml`, преобразованный из неизменённого `ui-design/palette.svg`: размер 24dp, viewport 24×24. Контур pathData перенесён без изменения, stroke 2/round сохранён; четыре круга преобразованы в замкнутые пары дуг с прежними центрами и радиусом 1.25. Происхождение указано комментарием в XML.
- В общем CitiesTopAppBar только дочерний Text("T") заменён на Icon с painterResource, размером 24dp и tint из onSurface. Нет отдельной SVG-библиотеки или root tint, зависящего от системной темы.
- Родительский IconButton 48dp, обработчик, положение, theme-toggle tag, локализованные действие/состояние и прозрачные Material-фоны сохранены. Дочерний Icon имеет contentDescription=null; он не создаёт второй доступный action.
- app/README.md описывает новый ресурс и поведение цвета. Настройки, ядро, каталог, палитры и IME-контроллер не менялись.

## Проверки

1. Проверка XML стандартным ElementTree: viewport/размер, точное равенство исходного pathData и stroke-width, четыре пары дуг с координатами/радиусами исходных кругов — PASS.
2. Debug, debugAndroidTest и release собраны одной командой, `BUILD SUCCESSFUL` (45 s).
3. PaletteToggleTest — 1/1: Icon 24×24dp, кнопка 48×48dp, отсутствие T, единственный доступный action, сохранённые описания и bounds. Проверены фактически отрисованные пиксели четырёх кругов и контура: чёрные в light и белые в dark; пустая область остаётся цветом фона. Снимки берутся после окончания обычного touch-ripple; синхронность фонов отдельно проверяется покадрово.
4. ThemeActivityTest — 4/4: три экрана, диалог, геометрия, пересоздание, открытая IME/курсор/выделение/фокус/черновик, запуск партии и ландшафт.
5. ThemePresentationTest — 1/1: RU/EN/UK, локальный fontScale 1.5 и сохранение истории/геометрии.
6. ThemeFrameSynchronizationTest — 3/3: 19 кадров на каждый экран, **0 несовпадений в 57 кадрах**.

Итого **9/9 Android-тестов**, пропусков/падений нет. Окончательный instrumentation-прогон занял 46.363 s. Строгая валидация OpenSpec проходит. Полная приёмка каталога/языков и несвязанные тесты не запускались. Подключённый телефон не использовался и его настройки не менялись.

## Среда и артефакты

Эмулятор `CityGame_Manual_Standard_API24`, emulator-5554, API 24; 786×1704 px, 320 dpi, fontScale 1.0. Интеграционная проверка дополнительно покрывает landscape и локальный шрифт 1.5 без изменения системного fontScale.

В `build/design-previews/palette-icon-in-top-app-bar/`:

- `previews/menu-light.png`, `previews/menu-dark.png` — реальные Android-снимки с новым значком. Контур, выемка и четыре точки визуально соответствуют SVG в натуральном размере.
- `frames/` — покадровые PNG и JSON меню/рекордов/игры; `metadata.json` — параметры среды и счётчики.
- `android-tests.log` — `OK (9 tests)`; `build.log` — успешные сборки.

Команды из корня проекта с `JAVA_HOME=C:/Program Files/Android/Android Studio/jbr`:

```text
gradle :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease --console=plain
adb -s emulator-5554 shell am instrument -w -r -e class com.example.citygame.design.PaletteToggleTest,com.example.citygame.session.ThemeActivityTest,com.example.citygame.design.ThemePresentationTest,com.example.citygame.design.ThemeFrameSynchronizationTest com.example.citygame.test/androidx.test.runner.AndroidJUnitRunner
openspec validate palette-icon-in-top-app-bar --strict
```

Снимки предоставлены пользователю для оценки. Существующее исключение контраста красного не затронуто; сама новая иконка использует чёрный/белый с контрастом 21:1. Системные панели и сторонняя клавиатура остаются вне гарантии одного Compose-кадра.
