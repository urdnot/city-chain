# Города по странам

## Расчёт и хранение

Пройдены 183 теста app и 183 теста game-core. Gradle использовал актуальный результат неизменённого game-core. Собраны debug APK и тестовый APK. CountryScaleTest проверяет нормализацию, рост лидера, пропорциональный рост, цвета тем и округление до Long.MAX_VALUE. Проверки хранилища охватывают старые данные, накопление, повторное открытие и откат. Формат данных и учёт повторов между партиями сохранены.

## Экран и жесты

На каждом эмуляторе API 24 без сети прошли пять проверок в портрете и повторная проверка карты в альбомной ориентации. Использовались HighScoresPresentationTest (карта, геометрия и независимые состояния чтения) и CountrySessionTest (сохранение партии). Проверены семантика Compose, смена языка, темы и данных, прокрутка и перелистывание. Ручное прослушивание TalkBack не проводилось.

Снимки получены на тестовых данных. Для максимума 500 под градиентом видны 1, 31, 125, 281 и 500. В украинском варианте масштаб шрифта 160%. Если меткам требуется больше двух строк, остаются границы. Экранный диктор получает видимые значения. При M = 1 единица остаётся справа.

| Экран | Светлая EN | Тёмная RU | Тетрадь UK | Пусто | Один ответ | Лидер без контура | Long.MAX_VALUE | Крупный шрифт |
|---|---|---|---|---|---|---|---|---|
| compact-portrait | [PNG](compact-portrait/en.png) | [PNG](compact-portrait/ru.png) | [PNG](compact-portrait/uk.png) | [PNG](compact-portrait/empty.png) | [PNG](compact-portrait/one.png) | [PNG](compact-portrait/unmapped.png) | [PNG](compact-portrait/long.png) | [PNG](compact-portrait/large-font.png) |
| compact-landscape | [PNG](compact-landscape/en.png) | [PNG](compact-landscape/ru.png) | [PNG](compact-landscape/uk.png) | [PNG](compact-landscape/empty.png) | [PNG](compact-landscape/one.png) | [PNG](compact-landscape/unmapped.png) | [PNG](compact-landscape/long.png) | [PNG](compact-landscape/large-font.png) |
| wide-portrait | [PNG](wide-portrait/en.png) | [PNG](wide-portrait/ru.png) | [PNG](wide-portrait/uk.png) | [PNG](wide-portrait/empty.png) | [PNG](wide-portrait/one.png) | [PNG](wide-portrait/unmapped.png) | [PNG](wide-portrait/long.png) | [PNG](wide-portrait/large-font.png) |
| wide-landscape | [PNG](wide-landscape/en.png) | [PNG](wide-landscape/ru.png) | [PNG](wide-landscape/uk.png) | [PNG](wide-landscape/empty.png) | [PNG](wide-landscape/one.png) | [PNG](wide-landscape/unmapped.png) | [PNG](wide-landscape/long.png) | [PNG](wide-landscape/large-font.png) |

На Compact (720 × 1280, 320 dpi) и Wide (960 × 1600, 240 dpi) проверены оба положения экрана. В паре снимков «Один ответ» и «Лидер без контура» Австралия сохраняет один ответ. При добавлении тестового кода ZZ с 16 ответами её интенсивность падает с 1 до 0,25. На светлой карте Compact заливка меняется с #08459B на #87B3E6.

## Порядок синхронизации

Строгая валидация проходит. При проверке основная спецификация country-statistics ещё отсутствовала. Сначала синхронизировать или архивировать statistics-country-histogram с переносом требований. Перед архивированием этого изменения проверить в openspec/specs/country-statistics/spec.md наличие Static offline world map и Fixed logarithmic color scale. Затем применить текущую дельту. Обратный порядок не поддерживается.
