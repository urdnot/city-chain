# Spec Delta

## MODIFIED Requirements

### Requirement: GeoNames data attribution

Экран «Об игре» SHALL во всех трёх языковых версиях указывать GeoNames со ссылкой на источник, лицензию исходных данных, выполненный для игры отбор данных и оговорку GeoNames о точности, актуальности и полноте. Обозначение «CC BY 4.0» SHALL быть подчёркнутой ссылкой, доступной для активации так же, как GeoNames. Полный URL лицензии SHALL использоваться только как адрес назначения.

#### Scenario: Read attribution offline

- **WHEN** игрок открывает экран на русском, английском или украинском языке без сети
- **THEN** видны обозначения GeoNames и CC BY 4.0, сведения об отборе данных и гарантиях источника, а полный URL лицензии и служебная разметка скрыты

#### Scenario: Activate either attribution link

- **WHEN** игрок активирует CC BY 4.0 или GeoNames
- **THEN** внешний обработчик получает соответственно `https://creativecommons.org/licenses/by/4.0/` или `https://www.geonames.org/` ровно один раз

#### Scenario: No external handler

- **WHEN** на устройстве отсутствует обработчик для открытия лицензии
- **THEN** экран «Об игре» остаётся доступен для чтения и навигации.
