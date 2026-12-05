# Проверка выбора городов на модельных данных

Stage5PolicySimulationTest дважды выполняет серию выборов с фиксированными
начальными значениями генератора для каждой сложности. Тест проверяет
воспроизводимость, исключение использованных городов и исчерпание выборки.
Распределение первых букв относится к синтетическому набору.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :game-core:test --tests '*Stage5PolicySimulationTest' --offline
```

Результаты находятся в XML теста в game-core/build/test-results/test.
Победу по очкам и расширение поиска проверяют EngineVictoryTest и EngineReplyTest.
