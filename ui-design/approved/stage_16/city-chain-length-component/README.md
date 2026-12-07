# Счётчик длины цепочки. Итерация 1

Отдельный экран GamePrototypeActivity с тестовой историей из 123 записей, русским интерфейсом и темой школьной тетради. Для обеих ориентаций сохранены исходные PNG до и после открытия системной клавиатуры.

| API 24 | Портрет | Портрет с IME | Альбом | Альбом с IME |
|---|---|---|---|---|
| Compact, 720 × 1280, 320 dpi | [PNG](compact/portrait-closed.png) | [PNG](compact/portrait-open.png) | [PNG](compact/landscape-closed.png) | [PNG](compact/landscape-open.png) |
| Wide, 960 × 1600, 240 dpi | [PNG](wide/portrait-closed.png) | [PNG](wide/portrait-open.png) | [PNG](wide/landscape-closed.png) | [PNG](wide/landscape-open.png) |

При нехватке высоты экран прокручивается к вводу. В альбомной ориентации с IME на Compact строка уходит вверх, а на Wide закреплённая шкала частично закрывает кольцо.

На обоих эмуляторах прошли четыре проверки прототипа. MessagePresentationTest проверяет центрирование, разрядность, исправление и отсутствие множителя. GameFeedbackAccessibilityTest проверяет описания EN/RU/UK, действие исправления и узкий экран при масштабе шрифта 200%.
