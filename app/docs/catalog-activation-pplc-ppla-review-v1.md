# Подключение pplc-ppla-review-v1

Дата: 8 ноября 2026. Изменение OpenSpec: connect-new-database.

Общий активный файл Android, консоли, бенчмарка и catalogSanityTest:
`app/src/main/assets/catalog/cities-ru.sqlite`. Он скопирован без изменения
из `catalog-tool/build/catalog/pplc-ppla-review-v1/cities-ru.sqlite`.
Повторного импорта и пересчёта не было. Android поставляет его в APK;
остальные программы читают общий файл по умолчанию. Явные `--db` и
`-PcatalogDb` позволяют проверить другой выпуск.

| Параметр | Предыдущий выпуск | Активный выпуск |
|---|---|---|
| catalog_version | stage3-difficulty-v1 | pplc-ppla-review-v1 |
| SHA-256 | 96ae16677e03906cb5052a2a8f0535464ec1a832624bc3c47e1c3d4a3df89211 | 44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412 |
| Байт | 7823360 | 7946240 |
| Города / canonical | 33391 | 33401 |
| Имена / алиасы | 34403 / 1012 | 34428 / 1027 |
| Ключи омонимов | 1716 | 1718 |
| difficulty 1/2/3/4 | 595/2400/10000/20396 | 597/2406/10002/20396 |

Схема 1, модель fr-v3, normalization/letter-rules russian-stage2-v1 прежние.
Манифест заменён целиком: generator_version=catalog-tool-2,
import_policy_version=pplc-ppla-current-v1; parent_catalog_version отсутствует,
как и в metadata самого нового файла. Hashes исходников/модели сохранены.

## Данные и ограничения

Точный поиск находит Ереван (616052), Астану (1526273), Мурманск (524305),
алиас Питер (498817), Хельсинки (658225) и Вену (2761369).
Исторические Эривань и Нур-Султан исключены. Требуемая буква хода и запрет
повторного города продолжают действовать, даже если имя найдено точно.

Покрытие PPLC 238/241 и PPLA 3221/3476; отсутствуют 258 городов:
206 без русских вариантов, 52 с отклонёнными русскими вариантами.
PM/Сен-Пьер 3424934 по-прежнему отсутствует, искусственный алиас не добавлен.
Полный исторический [review и причины исключений](../../codex-artifacts/reimport-cities5000-with-less-strict-rules/review-v1/README.md)
сохранены без изменения. Его пометка «не подключена» описывает состояние на момент review.
[Измерения этапа 7](stage7-catalog-performance.md) и сырые файлы
stage7-measurements относятся к старому SHA; это не измерения нового выпуска.

## Проверки

Среда: Windows, Android Studio JBR 21.0.10. Проверка существующей утилитой:
`catalog-tool.bat validate --input catalog-tool/build/catalog/pplc-ppla-review-v1/cities-ru.sqlite`
дала `VALID: pplc-ppla-review-v1`. SHA сверён с database.sha256 и review verification.json.
Прежняя пара сохранена в ignored
`catalog-tool/build/catalog/activation-backup-stage3-difficulty-v1/`, SHA подтверждён.

Из корня проекта, PowerShell с
`$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`:

```powershell
.\gradlew.bat -PcoreOnly=true :game-core:test :console-game:test :catalog-tool:test :console-game:installDist --console=plain
.\gradlew.bat -p benchmarks/exact-and-fuzzy-search test run --console=plain --args='--warmup 0 --iterations 1'
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest --console=plain
.\gradlew.bat -PcoreOnly=true :catalog-tool:catalogSanityTest '-PcatalogDb=catalog-tool/build/catalog/stage3-difficulty-v1/cities-ru.sqlite' --console=plain
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:connectedDebugAndroidTest --console=plain
```

- JVM: 139 тестов ядра, 18 консоли, 35 catalog-tool — без ошибок;
  console installDist собран. После добавления проверки диалога консольные
  тесты повторены успешно.
- Отдельный benchmark: 11 тестов без ошибок; smoke warmup=0/iterations=1
  напечатал новый путь, версию, SHA и уровни 597/2406/10002/20396.
  В точной фазе найдены все 80/80 выбранных городов.
  Это функциональная проверка, не повторная приёмка производительности.
- Sanity: три теста, по 50 верхних/нижних строк каждого уровня 1–3,
  новый SHA и версия. Повтор с явным -PcatalogDb успешно прочитал старый
  stage3-difficulty-v1 и напечатал его SHA; параметры не перекрыты default.
- Launcher с UTF-8 pipeline `Ереван`, `Астана`, `/exit`: exit=0,
  ни одного «Такого города нет». В этом запуске требовалась другая первая
  буква; оба ввода получили обычное приглашение повторить ход на нужную букву.
- APK: SQLite 7946240 байт, SHA совпал с проверенным review; текст manifest
  внутри APK побайтно совпал с исходным UTF-8 manifest.
- Android: CityGame_API_24, Android 7.0/API 24, x86_64. Assemble/lint и
  connectedDebugAndroidTest успешны: 20 тестов, 19 passed, 1 skipped,
  0 failures/errors. Пропущено штатное измерение скорости для benchmark build;
  проверки реального asset и сосуществования старого fixture/нового bundle прошли.
  Итоговый повтор после уточнения исторического ключа дал тот же результат.

`openspec validate connect-new-database --strict` и `git diff --check` успешны.
В рамках этой активации не изменялись исторические отчёты/review, исходные TSV,
game-core, алгоритмы импорта или формулы; прежние незакоммиченные изменения
других этапов сохранены.

Первоначальный параллельный запуск nested benchmark и Android-сборки столкнулся
с общим incremental-кэшем game-core. Последовательный повтор успешен;
код и настройки компилятора ради этого не менялись. Выполнять эти сборки
последовательно, поскольку они используют одну папку game-core/build.
Физическое устройство и новые измерения скорости не использовались.
Локальные логи проверки сохранены в catalog-tool/build/activation-*.log (ignored).

## Обновление и откат

Консоль нужно перезапустить. Android получает базу при установке нового APK
и новом открытии provider/перезапуске приложения. Installer создаёт
`noBackupFilesDir/catalog/cities-<sha>.sqlite`; старый файл и открытый bundle
не перезаписываются. Существующая партия не меняет снимок посреди хода.
Очищать пользовательские данные не требуется.

Для отката из корня проекта восстановить сохранённую пару:

```powershell
$backup = 'catalog-tool/build/catalog/activation-backup-stage3-difficulty-v1'
Copy-Item -LiteralPath "$backup/cities-ru.sqlite","$backup/catalog-manifest.json" -Destination 'app/src/main/assets/catalog'
```

Сверить SHA/размер с восстановленным манифестом, вернуть expectations полного
asset и текущую документацию к старой версии, пересобрать APK/перезапустить
консоль. Историческая база также сохранена в stage3-difficulty-v1. Не удалять
старые внутренние SHA-файлы или пользовательские данные. Сам общий путь не меняется.
