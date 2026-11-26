# Кандидат02 — 26.11.2026

Новый кандидат после согласованного исправления QA-001. Предыдущий паспорт сохранён в candidate-01/initial-results/reports-before-qa001-fix/.

Единственная продуктовая правка: разделение эффектов записи кэша и прокрутки в StableImeLayout.kt; cache.ready перезапускает только запись.

## Артефакты

- `app-release-qa.apk`: 23164165 bytes, SHA256 `02f0331035655c88f68ac2182003f3b5127df59fa9294ed245b21a3f0f5e81bb`.
- `app-release-qa.apk.idsig`: 189827 bytes, SHA256 `cf910a2f3af270f688f52f03e29ac96a249f04a662af3806d60ab4c5dcac80fc`.
- `app-release-unsigned.apk`: 23143986 bytes, SHA256 `0188cb446a6bc3a3d571d5d02168f16efef76c3694307bccb8ac40c0345cbaa5`.
- `app-release.aab`: 22700050 bytes, SHA256 `28e0ae60d2c4b967b927bea2c2c996cfab55a44c65b8202c1bd06b06b4b20eda`.
- `phone-current.apk`: 23164165 bytes, SHA256 `02f0331035655c88f68ac2182003f3b5127df59fa9294ed245b21a3f0f5e81bb`.

Установленный на телефоне APK вытянут обратно и совпадает по SHA с C2. install-r совместим, данные не очищались. Сертификат QA/debug SHA256 `05c68f5bcccd3b7cf85547759b014df933f12c79e2a0112ea6444adcc7dabff2`. Это не production signing.

applicationId=com.example.citygame; versionCode1/name1.0; min24/target36; DEBUG=false, PROFILE_SESSION_START=false, прежняя release-конфигурация. Проверки упаковки: package-verification.json, logs/signature.txt, logs/badging.txt, logs/zipalign-16kb.txt. SQLite/manifest и все8 native .so побайтно совпадают с C1 и AAB; их прежние функциональные/ELF проверки применимы. 16KB runtime отдельно не проверялся.

## Происхождение результатов

C1: полный JVM262/lint, полный Android baseline, 18 UI-сочетаний, 12 release-партий, Compact/Large/Wide, offline/update, память/поиск, cold/warm запуски. C2: 11 адресных IME-тестов и финальный портретный smoke RU/UK/EN с настоящим runtime, exact/fuzzy/подтверждением/AI/очками/выходом и About/scores. Не заявляется повтор полной матрицы или телефонных партий на C2. Перенос независимых результатов обусловлен ограниченной правкой общего эффекта кэша; языки/каталог/ядро/хранилища/меню/темы не менялись.

JDK/Gradle/SDK и исходные среды: C1 environment.json. Системные настройки телефона не менялись, ручной TalkBack исключён. PlayPreparation Pending.
