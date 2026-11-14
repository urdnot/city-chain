# Этап 18 — интеграция утверждённых диалогов

Дата: 14 ноября 2026. Пользователь утвердил последнюю итерацию после замены основного
CTA ошибок на «Повторить» и разрешил подключение. Эталоны и запись утверждения:
ui-design/approved/stage_18/iteration-001/. Штатный CompletionDialog теперь тонкий
адаптер того же CompletionDialogPresentation, которое использует debug-прототип.

## Итоговое поведение

Exit, LevelWin и FullWin оформлены в MenuDesignTheme/Russo One, с адаптивной строкой
имени/счёта, доступными действиями и прокруткой при нехватке высоты. Empty name,
латинский фильтр 12 code points, first-Back IME, сценарный outside/Back и продолжение
Expert сохранены. В ошибках основной CTA — единственный «Повторить», отдельно «Выйти».
Она не повторяет save/команду, сохраняет committed рекорд и уходит по исходной цели,
даже если best-effort cleanup вернул exception. В FinalizeFailed имя заблокировано и
IME штатно закрывается; фактическое состояние принято с утверждённой итерацией.

## Проверки

- :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease — успешны.
  Новое приватное Compose Preview перенесено в debug source set; после этого повторно
  успешны :app:assembleDebug :app:assembleRelease. Логи build/stage18-integrated-build.txt,
  stage18-integrated-test-build.txt, stage18-final-build.txt.
- Две связанные UI-группы CompletionActivityTest и CompletionDialogPresentationTest:
  19 тестов, 0 ошибок, OK (19 tests). Лог build/stage18-integrated-ui.txt. Проверены
  имя/очистка/recreation, доступность фаз/действий, first-Back и outside трёх окон,
  Expert, реальная Room-запись, receipt/однократность, выход из ошибок и сохранность
  durable settings. Две ориентации возврата из Exit сохраняют ту же session/history/
  score/draft, редактор работает после возврата; модальные размеры не меняют IME-кэш.
- Проверки выполнялись на выделенном emulator-5564, standard API24, 393×852 dp,
  fontScale 1, обычная русская AOSP IME 7.0. Крупный шрифт 2 и реальные открытые/закрытые
  IME-состояния дополнительно сняты в ограниченной матрице прототипа.
- Реальная MainActivity с настоящим каталогом запущена, новая партия открыта,
  в production-exit.xml подтверждён completion-dialog. PNG и XML находятся в
  build/design-previews/stage_18/integrated/. Интеграционные тесты также сохранили
  реальные PNG с IME в портрете/ландшафте в integrated/stage18-integrated/.
- Тесные состояния fontScale 2 после интеграции повторно сняты в iteration-001:
  level-long portrait/landscape с открытой IME и full-finalize-failed с закрытой IME.
  Они не являются новым визуальным вариантом: представление то же, действия актуальные.
- Release manifest и все classes*.dex проверены: отсутствуют CompletionPrototypeActivity,
  CompletionDialogPreviewKt, GamePrototypeActivity и debug GameFixtures. Результат
  manifest в build/stage18-release-manifest.txt. SHA256 debug/release —
  build/stage18-final-artifacts.json. Release APK unsigned; настройка публикационной
  подписи не относится к этому этапу.
- Изменений в игровой геометрии/IME-политике и данных settings/catalog нет.
  Изменение координатора ограничено ранее согласованной кнопкой выхода из ошибок.

## Ограничения и завершение

Проверка API24 не заявляется полной приёмкой современных API/телефона (этап 19).
Телефон и прежний emulator-5554 не адресовались. TalkBack отсутствует на выбранном
AVD: реальное озвучивание не проверено; проверены semantics/targets/контраст.
Полный JVM/UI-набор проекта, бенчмарки и ручная матрица 17 не запускались.
Временные системные параметры восстановлены. Выделенный standard AVD штатно
выключен без сохранения snapshots. Прототип доступен только в debug, инструкция
обновлена. Этапы после 18 не реализовывались, изменение не архивировалось.
