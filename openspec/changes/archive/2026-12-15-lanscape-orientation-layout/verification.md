# Проверка прототипа

Итерация 1. Основа рабочего дерева — `709257a`. Снимки получены из отладочной `GamePrototypeActivity` на Android 7.0 (API 24) штатной командой `screencap -p` после стабилизации кадра. Тема — школьная тетрадь. Использовалась настоящая IME с английской раскладкой. Параметр показа экранной клавиатуры при подключённой аппаратной восстановлен после тестов.

| Профиль | Параметры в альбоме | Закрытая IME | Открытая IME |
|---|---|---|---|
| Compact | 1280 × 720, 320 dpi | [Обычная панель](verification/compact/compact-closed.png) | [Ввод и компактная сводка](verification/compact/compact-ime-input.png), [верхний](verification/compact/compact-ime-actions.png) и [нижний](verification/compact/compact-ime-actions-bottom.png) ряды матрицы при прокрутке |
| Wide | 1600 × 960, действующий override 240 dpi | Эталон в одну строку [RU](verification/wide/wide-closed-ru.png), [EN](verification/wide/wide-closed-en.png), [UK](verification/wide/wide-closed-uk.png) | [Ввод и обычная панель](verification/wide/wide-ime-input.png), [после прокрутки к матрице](verification/wide/wide-ime-actions.png) |

Геометрия проверена по границам Compose. Допуск соотношения колонок 40/60 и полного покрытия строки ввода — 1 px. На Wide масштаб истории больше системной базы для всех трёх эталонов. В портрете и альбоме у четырёх действий сохранены счётчики и зоны от 48 × 48 dp. На Compact оба ряда проверены с открытой клавиатурой, фокус остаётся в поле ввода. Проверены единственная шкала, полное доступное имя сокращённого города, возврат обычной панели при закрытии клавиатуры и отсутствие изменений портретного кэша. Синтетическое длинное название и запись джокера после города использованы для проверки защищённого окончания и поиска последнего сыгранного города.

Модульные тесты `:app:testDebugUnitTest` — 231 прошёл. В частности проверены значения 79%, 80%, 81% и сохранение выделения при сокращении. `LandscapeOverviewTest` — 3 прошли на Compact и 3 на Wide с аргументом `-e landscapeProfile compact` или `-e landscapeProfile wide`.

Пользователь утвердил показанную компоновку в чате. То же представление подключено через `GameScreen`.

## Рабочий игровой экран

На каждом профиле прошли четыре инструментальных теста. Проверены получение и расход ресурсов, набор и подтверждение города с открытой клавиатурой, начисление очков, платная подсказка и уменьшение заполнения шкалы. После поворота туда и обратно сохранились сессия и введённый текст, альбомный режим сохранил портретный кэш. В отдельном тесте подсказки проверены на всех трёх встроенных каталогах.

Тест поворота использует рабочие экран, контроллер и движок с небольшим каталогом для повторяемости. Цена платной подсказки в тестовой сессии берётся из настроек приложения. Если закреплённая шкала закрывает часть ячейки матрицы, тест прокручивает её в видимую область перед касанием.

| Профиль | Альбом без IME | Альбом с IME | Начисление | Платная подсказка | После возврата в портрет |
|---|---|---|---|---|---|
| Compact | [Кадр](verification/integrated/compact/landscape-closed.png) | [Кадр](verification/integrated/compact/landscape-ime.png) | [Кадр](verification/integrated/compact/landscape-score.png) | [Кадр](verification/integrated/compact/landscape-paid-hint.png) | [Кадр](verification/integrated/compact/portrait-return.png) |
| Wide | [Кадр](verification/integrated/wide/landscape-closed.png) | [Кадр](verification/integrated/wide/landscape-ime.png) | [Кадр](verification/integrated/wide/landscape-score.png) | [Кадр](verification/integrated/wide/landscape-paid-hint.png) | [Кадр](verification/integrated/wide/portrait-return.png) |

Рядом с каждым PNG сохранены размеры, плотность, ориентация, масштаб системного шрифта и состояние IME.
