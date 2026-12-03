# Tasks

## 1. История на Compact

- [x] 1.1 На русском каталоге Compact API 24 записать границы списка и строки, состояние внешней прокрутки и наличие последнего хода в основном списке перед и после исходного перехода к индексу 0. Отметить, на каком уровне строка скрыта или когда индекс изменился.
- [x] 1.2 Синхронизировать GameRealCatalogTest с завершением показа ответа и прокрутить внешний контейнер к истории перед выбором индекса. Подтвердить видимость move-0 и подписи страны и сохранение проверок последующих ходов в трёх независимых прогонах Compact.

## 2. Восстановление кеша IME

- [x] 2.1 В ImeCacheIntegrationTest проверить завершение и результат записи до закрытия владельца. Для нового владельца дождаться готовности или ошибки с тайм-аутом и проверить точную пару из первого завершённого снимка, сложность и геометрию после запуска игры.
- [x] 2.2 Выполнить по пять независимых запусков на Compact и Landscape A API 24. Сохранить результаты каждого запуска, при отказе указать стадию и состояние ready/pending/error, ожидаемые и фактические высоты.

## Результаты проверки

До исправления на Compact внешний скролл оставался на отметке 185/185 px. После перехода к индексу 0 первая строка находилась на высоте 9–136 px, а верх видимой области был на 178 px. [Замеры до и после прокрутки](../../../build/verification/compact-history-ime/geometry.log).

Каждый номер ниже ведёт к журналу отдельного запуска AndroidJUnitRunner.

- Compact API 24, GameRealCatalogTest, успешно 3/3. [1](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-GameRealCatalogTest-1.log) · [2](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-GameRealCatalogTest-2.log) · [3](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-GameRealCatalogTest-3.log)
- Compact API 24, ImeCacheIntegrationTest, успешно 5/5. [1](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-ImeCacheIntegrationTest-1.log) · [2](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-ImeCacheIntegrationTest-2.log) · [3](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-ImeCacheIntegrationTest-3.log) · [4](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-ImeCacheIntegrationTest-4.log) · [5](../../../build/verification/compact-history-ime/CityGame_Manual_Compact_API24-ImeCacheIntegrationTest-5.log)
- Landscape A API 24, ImeCacheIntegrationTest, успешно 5/5. [1](../../../build/verification/compact-history-ime/CityGame_Manual_Landscape_A_API24-ImeCacheIntegrationTest-1.log) · [2](../../../build/verification/compact-history-ime/CityGame_Manual_Landscape_A_API24-ImeCacheIntegrationTest-2.log) · [3](../../../build/verification/compact-history-ime/CityGame_Manual_Landscape_A_API24-ImeCacheIntegrationTest-3.log) · [4](../../../build/verification/compact-history-ime/CityGame_Manual_Landscape_A_API24-ImeCacheIntegrationTest-4.log) · [5](../../../build/verification/compact-history-ime/CityGame_Manual_Landscape_A_API24-ImeCacheIntegrationTest-5.log)
