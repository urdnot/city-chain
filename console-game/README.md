# Города в консоли

Текущий asset — `multilanguage-foundation-ru-v1` (format2; parent `pplc-bonus-v1`), схема v2. Загрузчик явно поддерживает v1/v2,
для v2 проверяет таблицу country_names и её происхождение. Игровые модели и
отображение консоли прежние; имена стран пока не выводятся. Неизвестная версия
отклоняется. Перед запуском после обновления пересоберите installDist.

Запускать из корня репозитория CityGame. Нужен JDK 21; Android SDK и телефон не нужны.
База по умолчанию — `app/src/main/assets/catalog/cities-ru.sqlite`, профиль — Expert.
`--db <путь>` выбирает другой совместимый файл, `--difficulty easy|medium|hard|expert`
меняет профиль, `--help` выводит справку без загрузки базы. Неверные аргументы дают
код 2; ошибка базы/движка/ввода-вывода — 1; обычное завершение — 0.

```powershell
chcp 65001 > $null
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
[Console]::InputEncoding = [System.Text.Encoding]::GetEncoding(866)
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
./gradlew.bat -PcoreOnly=true :console-game:test :console-game:installDist
./console-game/build/install/console-game/bin/console-game.bat
```

Дополнительные варианты запуска:

```powershell
./console-game/build/install/console-game/bin/console-game.bat --help
./console-game/build/install/console-game/bin/console-game.bat --db 'C:\path with spaces\cities-ru.sqlite' --difficulty medium
./gradlew.bat -PcoreOnly=true :console-game:run --console=plain
```

Относительный `--db` вычисляется от рабочей папки. При запуске установленного
launcher из другой папки укажите абсолютный путь к базе. База отдельно в
дистрибутив не копируется.

В интерактивном Windows-терминале ввод читает Java Console с его кодовой страницей.
Здесь для ввода установлен CP866, а вывод и PowerShell-потоки остаются UTF-8:
на проверенной машине CP65001 для интерактивного ввода Java давал нулевые символы
вместо русских букв. Перенаправленный stdin всегда читается как UTF-8, независимо
от CP866 интерактивного ввода. В другом терминале с рабочим UTF-8 console input
можно использовать InputEncoding=UTF8. Если менять InputEncoding после `chcp`,
следовать порядку команд из примера выше.

## Как играть

Компьютер начинает первым; после приглашения введите русский город на указанную
букву. Принимаются точные совпадения по нормализации ядра, включая алиасы.
Опечатки не исправляются и fuzzy-поиск не запускается. Неизвестный город,
неправильная буква, повторное использование и некорректное название получают
разные сообщения и повторное приглашение без хода AI.

При нескольких точных совпадениях автоматически подтверждается первый кандидат
в порядке движка. Меню выбора нет. Если этот кандидат недоступен, выводится
причина и нужно ввести другое название; остальные кандидаты не перебираются.
Принятый алиас сохраняет свои игровые буквы. Очки выводятся суммарно за партию.

Пример реально проверенного диалога (первые города выбираются случайно):

```text
Компьютер: Лениногорск
Ваш город на «к»: Абракадабра
Такого города нет. Попробуйте ещё раз.
Ваш город на «к»: Казань
Город принят. Очки: 30
Компьютер: Ньюпорт-Ньюс
Ваш город на «с»: /exit
Игра завершена. Итоговый счёт: 30
```

`/exit` или EOF завершает активную партию как выход, не как новую победу.
Если AI исчерпал ходы или добровольно сдался на соответствующем профиле,
выводятся победа человека/итоговый счёт, игра завершается без меню продолжения.
Ctrl+C — обычное прерывание процесса; сохранения партии и рекордов нет.
При ошибке движка цикл прекращается с сообщением в stderr. Уже принятый
человеческий ход не стирается, если следующая AI-команда завершилась ошибкой.

Пример перенаправленного UTF-8 ввода из PowerShell:

```powershell
@('Абракадабра', '/exit') | ./console-game/build/install/console-game/bin/console-game.bat
```

В потоке без терминального эха введённые строки не печатаются заново; соседние
приглашения/сообщения могут стоять на одной строке. EOF не вызывает бесконечного цикла.

## Каталог и движок

JDBC открывает существующий SQLite-файл с `mode=ro` и один раз читает русский
каталог. Проверяются integrity/foreign keys, schema=1, normalization/letter-rules=
`russian-stage2-v1`, algorithm=`fr-v3`/`fr-v4-pplc-bonus`, идентичность городов/имён, canonical,
показатели и сохранённые ключи/диапазоны по правилам ядра. Несовместимые/плохие
данные дают ошибку с путём, не пустой каталог; отсутствующий файл не создаётся.

ID сохраняются как десятичные Long-строки, region=null, страна/население/координаты
читаются в City. Canonical/алиасы не объединяют разные cityId омонимов.
CityGameplayData получает готовые difficulty/familiarityRank, без пересчёта.
После подготовки Connection/Statement/ResultSet закрыты; поиск, показатели и AI
используют готовые in-memory источники game-core. Все ходы/очки/победа принадлежат
GameEngine, стандартные RandomSource и профили AI не меняются.

Предыдущий asset pplc-ppla-review-v1: 33 401 город, 1 027 алиасов; canonical по уровням —
597/2406/10002/20396. Файл не изменяется. Нет импорта TSV, новых индексов,
зависимости от ignored catalog-tool/build, Android runtime или benchmark-модуля.

## Проверка реализации

Проверено 7 ноября 2026 года на Windows, JDK 21.0.10:

- `./gradlew.bat -PcoreOnly=true :game-core:test :console-game:test :console-game:installDist`:
  17 консольных тестов и 139 тестов ядра, без ошибок; launcher собран.
- Реальный интерактивный launcher с исходным asset: первый город/ожидание,
  неизвестное имя/повтор, Казань/30 очков, ответ AI и `/exit` — диалог выше.
- Launcher с UTF-8 pipeline: `@('Абракадабра','/exit') | ...console-game.bat`:
  сообщение об отсутствии, повтор приглашения и exit=0. Пустая строка с последующим
  EOF: сообщение о некорректном вводе, затем выход с кодом 0.
- `@('Абракадабра','/exit') | ./gradlew.bat -PcoreOnly=true :console-game:run --console=plain`:
  ввод передаётся игре, работает повторное приглашение, процесс завершается успешно.
- `--help`: код 0 без базы; `--difficulty impossible`: код 2.
- Малые SQLite-фикстуры проверяют плохие данные и освобождение файлов на Windows;
  настоящий asset — счётчики, композицию движка, начисление очков и неизменность SHA.
- Transcript-тесты проверяют автоматический выбор первого омонима, отмену
  недоступного выбора, отсутствие fuzzy, EOF, сдачу AI и ошибки без ложной победы.

Исходный SHA-256 asset:
`96ae16677e03906cb5052a2a8f0535464ec1a832624bc3c47e1c3d4a3df89211`.

С 8 ноября 2026 активен новый выпуск: [активация и откат](../app/docs/catalog-activation-pplc-ppla-review-v1.md). Для загрузки новых данных перезапустите консоль. Приведённые выше результаты 7 ноября и исходный SHA относятся к прежнему выпуску.
## Выбор языка каталога — этап20

Опция `--language ru` явная; по умолчанию ru. Известный неподготовленный язык отклоняется. Поддерживаются прежние RU schema1/schema2 и новый format2 со scoped metadata. Загрузчик готовит выбранные имена/показатели и пакетно читает переводы стран; имя другого языка не подставляется. Production-профиль только русский; сценарий игры и формат консольных сообщений прежние. Контракт: [catalog-format.md](../codex-artifacts/stage_20/catalog-format.md).

## Apostrophe compatibility

The loader validates stored name keys/letters/ranges with the exact profile declared by
the catalog, then builds the working lookup with the current RU/EN apostrophe profile.
The session uses that working profile. Display names, city IDs, indicators and SQLite bytes
are retained; an old English stored key johns can therefore have the working key john's.
No implicit alias without the apostrophe is added. See codex-artifacts/apostrophe_normalization_rules.md.

Текущий asset: english-apostrophe-v2. EN reimport сохраняет апостроф в disk key
и восстанавливает source aliases; RU view и ranking не изменены. Loader поддерживает
независимые legacy/current storage descriptors, runtime обоих языков использует v2.

Separator profiles v3 удаляют крайние разделители и схлопывают повторы каждого вида.
Loader валидирует v1/v2 persisted значения точными профилями, затем строит один current
lookup. Совпавшие рабочие ключи старых canonical/aliases сохраняют обе display identities.

Последняя подключённая поставка: english-separators-v3. EN31717 городов/97734 имени,
RU33401/34428; RU persisted данные сохранены, рабочие правила обоих языков v3.

Последняя поставка: ru-feature-manual-names-v1. RU34831 город/35837 имён, EN31717/97734.
Ручные RU имена приходят через тот же lookup; непригодные варианты не исправляются.
