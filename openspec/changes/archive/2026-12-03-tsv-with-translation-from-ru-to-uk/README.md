# Подготовка и проверка предложений RU → UK

Инструмент изолирован от приложения и не изменяет SQLite. Он выполняет отбор и проверку данных, не перевод.

Из корня проекта в PowerShell:

```powershell
$translationPython = 'C:/Users/urdno/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe'
$translationHome = 'openspec/changes/tsv-with-translation-from-ru-to-uk'
& $translationPython -X utf8 "$translationHome/translation_tool.py" prepare
& $translationPython -X utf8 -m unittest discover -s $translationHome -p test_translation_tool.py -v
```

`work/selection.json` хранит точные RU-записи с контекстом, `work/summary.json` — счётчики, версию и хеши. Повторная подготовка не перезаписывает изменившийся снимок. Для нового baseline нужна отдельная рабочая папка `--work`.

Каждая заполненная партия — TSV не более 500 строк в `work/batches/`, с теми же пятью колонками, что у итогового файла. RU ID/имя копируются буквально из selection, UK-вариант предлагается отдельно, статус — draft до проверки пользователем. Подготовленный перевод не является результатом проверки алфавита.

```powershell
& $translationPython -X utf8 "$translationHome/translation_tool.py" validate "$translationHome/work/batches/001.tsv" --partial
& $translationPython -X utf8 "$translationHome/translation_tool.py" assemble
& $translationPython -X utf8 "$translationHome/translation_tool.py" validate 'codex-artifacts/uk-catalog-correction-missed-populated-cities.tsv'
```

Валидация повторно сверяет хеши всех источников. Без `--partial` неполный набор не проходит. Сборка не заменяет существующий отличающийся итоговый TSV, чтобы не затереть ручные правки; одинаковый набор сохранённых решений даёт одинаковые байты/хеш. Одобрение пользователя инструмент не выдаёт и не генерирует.

Приложение, каталог, правила, Gradle и эмуляторы не затрагиваются. Состояние подготовки и лингвистические ограничения отражаются в implementation-report.md.
