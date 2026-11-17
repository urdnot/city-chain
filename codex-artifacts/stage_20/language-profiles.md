# Языковые профили

GameLanguage.code — стабильный внешний ru/uk/en/es; fromCode разбирает только точные коды и не использует ordinal/name. Наличие enum-значения не является готовностью игры.

GameLanguageRegistry хранит явно установленные GameLanguageProfile и стабильный порядок. require отвергает неподдержанный язык и несовместимые версии, не подставляет ru. Production registry содержит только GameLanguageProfiles.russian. Полная доступность интерфейса дополнительно зависит от presentation и поставляемого manifest; синтетические профили находятся только в тестах.

Профиль объединяет нормализатор, CityLetterRules (first/last), rulesVersion и normalizationVersion. Общие resolver/lookup/AI получают профиль по языку данных; default ru в старых удобных конструкторах остаётся лишь явным значением входного параметра. Передача иного code без установленного профиля ошибочна. Русские классы и их точные алгоритмы сохранены.

GameLanguageProfilesTest проверяет коды, независимость availability, порядок, дубликаты и версии. Начальный core-only прогон после введения контракта: BUILD SUCCESSFUL, прежние146 и новые2 теста; лог build/stage_20/logs/core-profiles.log. Дальнейшие synthetic/engine проверки фиксируются отдельно.

## Поиск и движок

InMemoryPlayerCitiesLookup принимает profile (default выбран по language), фильтрует union-набор без имени выбранного языка. InMemoryAICitiesStore и CityNameResolver используют переданные rules/normalizer и отвергают другой язык профиля. @JvmOverloads сохраняет трёхаргументный JVM-конструктор lookup для существующих JVM-потребителей.

GameEngine принимает languageProfile последним параметром; по умолчанию он выбирается registry по языку lookup. Config/rulesVersion сверяются с профилем до старта. Изолированные старые fixtures с искусственной версией rules/engine-rules теперь явно передают RU-profile.copy(rulesVersion=...). Production-версии не ослаблены и не переименованы; именно такой явный профиль должен передавать адаптер после валидации metadata.

Полный core-only набор:151 тест,0 failures/errors/skips; build/stage_20/logs/core-final.log. Synthetic q/x/z профиль существует только в test: exact/fuzzy/alias ranges, пропуск ru-only города, required-first-letter, собственное последнее исключение z, mismatch, цепочка и Continue→Expert с прежним language/version. Начальный новый тест ошибочно предположил, что reservoir draw0 выбирает первого: это исправлено в управляемом random теста, AI-код не менялся; исходный отказ сохранён в core-selected-language.log.
