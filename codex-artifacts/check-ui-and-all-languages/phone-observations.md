# Физический release: SM-A256B, Android API36

Кандидат01 установлен совместимым `install -r`, затем APK выгружен и его SHA совпал с `62ceac42df5a839c6f85b4659f6d639342caa1ea6a13326841650fe472f9f4d1`. Подпись QA/debug совместима с прежней. Реальные пользовательские клавиатуры; пользователь сам выполнял повороты и при необходимости менял раскладку. Системные настройки телефона агентом не изменялись.

Проверены шесть сочетаний. Недостающие fuzzy-сценарии добавлены отдельными короткими партиями, а не приписаны задним числом первоначальной истории. Темы указаны фактически; это не утверждение, что все сочетания языков/тем проверены на физическом телефоне.

| Сочетание | Действия/наблюдение | Свидетельство в raw ui/RZCY1034EGR/ |
|---|---|---|
| RU portrait Easy / Notebook | Астана → Анапа → Аккра, 50 очков. `астрахнь` → подсказка Астрахань → отдельное подтверждение, 80 очков/ожидание AI. | ru-portrait-game, ru-portrait-accepted, ru-fuzzy-hint, ru-hint-inserted, ru-second-accepted, ru-exit |
| EN portrait Easy / Notebook | `seoul` принято. `amterdam` дало подсказку Amsterdam, вставка и отдельное подтверждение. | phone-en-portrait-0-result, -1-result, -hint-inserted, -hint-confirmed, -menu; phone-en-portrait-results.json |
| UK portrait Easy / Light; дополнительный Notebook | Воронеж → Житомир → Рабат, 30 очков. В отдельной партии `Варшва` → Варшава → Асунсьйон, 20 очков; пользователь подтвердил весь цикл подсказки. | uk-accepted, uk-exit; uk-fuzzy-start, uk-portrait-fuzzy-accepted |
| UK landscape Expert / Dark; дополнительный Notebook | Бута → Анапа → Амман, 50 очков. В дополнительной партии Суец → `Цюих` → Цюрих → Хамманскраал, 40 очков; пользователь подтвердил подсказку и отдельный Submit. | uk-land-accepted; uk-fuzzy-land-start, uk-land-fuzzy-accepted |
| EN landscape Expert / Dark | Точные ходы, в том числе Kinshasa; `amterdam` → Amsterdam с отдельным подтверждением. При C поле очков/подсказка вне текущего viewport; скрытие IME вернуло их, это не NoMatch. | phone-en-landscape-recheck-0-score-without-ime, en-land-fuzzy-closed, en-land-hint-inserted, en-land-accepted, en-land-exit |
| RU landscape Expert / Dark; дополнительный Notebook | Паншан → Нижний Новгород, 30 очков. Дополнительная партия Алька → `Астрахнь` → Астрахань → Нанитон, 30 очков; пользователь подтвердил весь fuzzy-цикл. | ru-land-exit; ru-land-fuzzy-start, ru-land-fuzzy-accepted |

Дополнительные проверки: имя рекорда оставалось пустым, записи не создавались; выходы в меню/диалоги и отмена проверялись. До/после основного прогона полностью совпали десять имён/значений/порядок TOP10. После последних fuzzy-партий восстановлены RU/Easy/Notebook, меню подтверждено `phone-final-ru-easy-notebook`.

Реальный крестик меню удалил активный task5852 из публичных Recent entries. `mHiddenTasks` — отдельный системный список старых записей; наличие там имени пакета не означает наличие активной карточки. Логи `phone-recents-before-cross.txt` и `phone-recents-after-cross.txt`. После крестика выполнен новый запуск с меню (`phone-restored-after-cross`).

Исходные release-запуски/замеры18 образцов и сравнение установленного APK сохранены отдельно. Исторический OOM18.11 в буфере logcat не относится к текущему прогону26.11. Партии не восстанавливались после закрытия процесса. Контрольные seed/update/failure-рекорды создавались только на disposable AVD.
