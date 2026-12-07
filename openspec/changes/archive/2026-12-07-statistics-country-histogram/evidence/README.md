# Проверка карты «Географическая эрудиция»

## Сборка и сохранение

Собраны debug APK приложения и инструментальных тестов. Прошли 183 JVM-теста game-core и 181 тест app. Проверены самостоятельные ответы, подсказки, завершение и продолжение партии, повторная запись, откат и чтение старого хранилища. Из прежних длин цепочек восстановить страны нельзя. Накопление начинается с новых партий.

## Эмуляторы

На Compact и Wide (API 24) отключено сетевое подключение на время проверки. На каждом прошли пять профильных тестов в портрете и повторный тест карты в альбомной ориентации. CountrySessionTest использует каталог приложения и проверяет сохранение после выхода без имени с повторным открытием хранилища. Для снимков использовано синтетическое распределение. Проверены жесты, локализованная семантика Compose, загрузка геометрии и независимые состояния чтения. Ручная проверка TalkBack не проводилась.

| Экран | Пустая карта | Светлая | Тёмная | Тетрадь, шрифт 160% | Начало страницы |
|---|---|---|---|---|---|
| compact-portrait | [0](compact-portrait/empty.png) | [EN](compact-portrait/en.png) | [RU](compact-portrait/ru.png) | [UK](compact-portrait/uk.png) | [UK](compact-portrait/top-uk.png) |
| compact-landscape | [0](compact-landscape/empty.png) | [EN](compact-landscape/en.png) | [RU](compact-landscape/ru.png) | [UK](compact-landscape/uk.png) | [UK](compact-landscape/top-uk.png) |
| wide-portrait | [0](wide-portrait/empty.png) | [EN](wide-portrait/en.png) | [RU](wide-portrait/ru.png) | [UK](wide-portrait/uk.png) | [UK](wide-portrait/top-uk.png) |
| wide-landscape | [0](wide-landscape/empty.png) | [EN](wide-landscape/en.png) | [RU](wide-landscape/ru.png) | [UK](wide-landscape/uk.png) | [UK](wide-landscape/top-uk.png) |

На низком экране заголовок доступен при вертикальной прокрутке. Если подписи шкалы пересекаются, они располагаются на разных уровнях. Мельчайшие территории могут быть меньше пикселя. [Покрытие всех 245 кодов каталога](../../../../../scripts/maps/coverage.md).

## Дополнительная проверка таблицы рекордов

На Compact прошёл весь HighScoresPresentationTest (21 тест). На Wide при 240 dpi прошли обе дополнительные проверки графика цепочек. Воспроизводится падение largeFontPreservesFullExtremeValuesAndLastRow. Тест требует расположения счёта под именем даже при достаточной ширине для одной строки. Разметка записей и это условие теста не менялись.

Часть ранних запусков на Wide прервалась из-за SIGSEGV в android.display процесса system_server. Результаты карты выше получены при завершённых повторных запусках.
