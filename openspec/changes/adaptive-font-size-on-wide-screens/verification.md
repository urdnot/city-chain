# Проверка портретной типографики

API 24, 320 dpi. Wide — 960 × 1600 px, Large — 824 × 1830 px. Тест запускает MainActivity с активным каталогом, сверяет язык партии, измеряет реальную область ввода, открывает системную клавиатуру и закрывает её кнопкой «Назад». Три стадии обозначены closed, open и restored.

Размеры приведены в физических пикселях. База оценена по границам первой и последней секции и равным крайним интервалам. При скрытии секций в таблице указана предшествующая принятая база. Ширина относится к эталону выбранного языка. На каждом AVD серия использует одно хранилище настроек, поэтому принятую после открытия IME базу может использовать следующий язык.

| AVD | Язык и стадия | База | Доступно | Масштаб | Ширина эталона | Строк | Свидетельство |
|---|---|---:|---:|---:|---:|---:|---|
| wide | en-closed | 884 | 1326.0 | 1.370 | 634.3 | 1 | [PNG](../../../build/verification/adaptive-font/wide/en-closed.png) · [замер](../../../build/verification/adaptive-font/wide/en-closed.txt) |
| wide | en-open | 884 | 651.0 | 1.000 | 463.0 | 1 | [PNG](../../../build/verification/adaptive-font/wide/en-open.png) · [замер](../../../build/verification/adaptive-font/wide/en-open.txt) |
| wide | en-restored | 884 | 1326.0 | 1.370 | 634.3 | 1 | [PNG](../../../build/verification/adaptive-font/wide/en-restored.png) · [замер](../../../build/verification/adaptive-font/wide/en-restored.txt) |
| wide | ru-closed | 884 | 1326.0 | 1.370 | 765.8 | 1 | [PNG](../../../build/verification/adaptive-font/wide/ru-closed.png) · [замер](../../../build/verification/adaptive-font/wide/ru-closed.txt) |
| wide | ru-open | 884 | 651.0 | 1.000 | 559.0 | 1 | [PNG](../../../build/verification/adaptive-font/wide/ru-open.png) · [замер](../../../build/verification/adaptive-font/wide/ru-open.txt) |
| wide | ru-restored | 884 | 1326.0 | 1.370 | 765.8 | 1 | [PNG](../../../build/verification/adaptive-font/wide/ru-restored.png) · [замер](../../../build/verification/adaptive-font/wide/ru-restored.txt) |
| wide | uk-closed | 884 | 1326.0 | 1.370 | 769.9 | 1 | [PNG](../../../build/verification/adaptive-font/wide/uk-closed.png) · [замер](../../../build/verification/adaptive-font/wide/uk-closed.txt) |
| wide | uk-open | 884 | 651.0 | 1.000 | 562.0 | 1 | [PNG](../../../build/verification/adaptive-font/wide/uk-open.png) · [замер](../../../build/verification/adaptive-font/wide/uk-open.txt) |
| wide | uk-restored | 884 | 1326.0 | 1.370 | 769.9 | 1 | [PNG](../../../build/verification/adaptive-font/wide/uk-restored.png) · [замер](../../../build/verification/adaptive-font/wide/uk-restored.txt) |
| large | en-closed | 1036 | 1556.0 | 1.538 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/en-closed.png) · [замер](../../../build/verification/adaptive-font/large/en-closed.txt) |
| large | en-open | 965 | 965.0 | 1.508 | 698.4 | 1 | [PNG](../../../build/verification/adaptive-font/large/en-open.png) · [замер](../../../build/verification/adaptive-font/large/en-open.txt) |
| large | en-restored | 965 | 1556.0 | 1.508 | 698.4 | 1 | [PNG](../../../build/verification/adaptive-font/large/en-restored.png) · [замер](../../../build/verification/adaptive-font/large/en-restored.txt) |
| large | ru-closed | 965 | 1556.0 | 1.274 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/ru-closed.png) · [замер](../../../build/verification/adaptive-font/large/ru-closed.txt) |
| large | ru-open | 965 | 965.0 | 1.274 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/ru-open.png) · [замер](../../../build/verification/adaptive-font/large/ru-open.txt) |
| large | ru-restored | 965 | 1556.0 | 1.274 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/ru-restored.png) · [замер](../../../build/verification/adaptive-font/large/ru-restored.txt) |
| large | uk-closed | 965 | 1556.0 | 1.267 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/uk-closed.png) · [замер](../../../build/verification/adaptive-font/large/uk-closed.txt) |
| large | uk-open | 965 | 965.0 | 1.267 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/uk-open.png) · [замер](../../../build/verification/adaptive-font/large/uk-open.txt) |
| large | uk-restored | 965 | 1556.0 | 1.267 | 712.0 | 1 | [PNG](../../../build/verification/adaptive-font/large/uk-restored.png) · [замер](../../../build/verification/adaptive-font/large/uk-restored.txt) |

[Wide с проверкой анимации счёта и кеша B/C](../../../build/verification/adaptive-font/wide-final.log) · [Large по трём каталогам](../../../build/verification/adaptive-font/large.log) · [Регрессии на Large](../../../build/verification/adaptive-font/large-regression.log) · [Сборка и модульные тесты](../../../build/verification/adaptive-font/build.log).

Финальная сборка прошла все 132 модульных теста. Повторный запуск трёх каталогов прошёл на обоих эмуляторах. На Large английский каталог при повторном входе использовал коэффициент 1.508 до открытия клавиатуры, при вводе и после её закрытия. [Wide](../../../build/verification/adaptive-font/wide-matrix-final.log) · [Large](../../../build/verification/adaptive-font/large-final.log).

На Compact дополнительно проверены режимы B/C, поворот экрана, длинные названия, фокус поля и доступность кнопки при системном шрифте 200 %. [Основной прогон](../../../build/verification/adaptive-font/compact.log) · [Проверка фокуса](../../../build/verification/adaptive-font/compact-focus.log) · [Проверка базы](../../../build/verification/adaptive-font/compact-base.log).
