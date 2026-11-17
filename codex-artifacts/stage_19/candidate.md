# Проверяемый кандидат и среды

Исходная ревизия a72d791cad7aba610a46c4b84dd150ce09d4a57d; текущий HEAD89fc1ec0d1bca184701caf81a00f3bcefa6a4688 содержит ACC001/002. Изменения рабочего дерева: AppTaskExitTest (ACC003), GameInputActivityTest (ACC004), отдельно одобренные три LiveRegion.Polite в GameContent и GameFeedbackAccessibilityTest (ACC005); адресная native-C проверка добавлена в StableImePresentationTest, отдельно одобренная правка ACC006 — в CorrectionPresentationTest. Игровые правила/каталог/баланс не менялись. Diff и SHA каждого исходного файла — build/acceptance/stage_19/inventory/final-*.

Текущий release QA: C8DB86DEB7E3A8AF9834F9FD147823DF477D9BE6C2C91DB5AB9A29814D2D08D3. Debug ACC005:408E8911969B32DB7C9C70A2A30389E32E7B188ACAB64C3E000CC201DC072FDA. APK/подпись/manifest/DEX — apk/release-acc005-* и apk/acc005-dex-assets.txt. Существующий QA-сертификат SHA256 05c68f5bcccd3b7cf85547759b014df933f12c79e2a0112ea6444adcc7dabff2 не заменяет будущую production signing-процедуру; полный certificate digest сохранён в signature-логе. Старый QA5280F423… отделён в строках матрицы как незатронутый кандидат.

Каталог cities-ru.sqlite: pplc-bonus-v1 / fr-v4-pplc-bonus / catalog-tool-4, SHA25680f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9. 33401 город,34428 имён,244 страны; difficulty375/2674/9956/20396. Поставляемый asset совпадает с проверенным исходником.

| Среда | Фактически проверенная базовая геометрия | Доказательство |
|---|---|---|
| Compact API24 |720×1280px/320dpi=360×640dp, font1.0|inventory/compact-baseline, compact-manual; прежние360dpi/font1.3 отделены как variant|
| Standard API24 |786×1704px/320dpi=393×852dp, font1.0|inventory/standard, standard-manual, logs native frames|
| Large API24 |824×1830px/320dpi=412×915dp, font1.0|inventory/large-current, large-manual|
| Wide API24 |960×1600px/320dpi=480×800dp, font1.0|inventory/wide-current, wide-manual, wide-native-frames|
| Landscape-A API24 |1440×2304px/320dpi; реальный landscape2304×1440px=1152×720dp, font1.0|inventory/landscape-a-current/window.txt, landscape-a-manual PNG/XML; wm size сообщает физический портретный размер, metadata.orientation этого старого helper не является ориентацией screenshot|
| SM-A256B API36 |1080×2340px/450dpi=384×832dp, font1.0; обе ориентации|inventory/RZCY1034EGR-baseline.txt, phone/, phone-gestures/; три кнопки→жесты→три кнопки переключал пользователь|

AVD запускались последовательно на собственном5560/grpc8556. Ранее открытый emulator5554 не изменялся. Перед изоляцией сохранены original snapshots и способы восстановления; отсутствие stage17cold не выдаётся за выполненный прогон. У landscape-A старый cold не загрузился, свежий original успешно проверен и только после этого данные игры на этом собственном AVD очищены; затем original восстанавливается. Телефон не очищался/не переустанавливался с потерей данных, его настройки автоматически не записывались.

Применимые утверждения: ui-design/approved/stage_14, stage_15, stage_18/iteration-001; для игры — последующие main-game-screen-ime-resize-issues-2, main-game-screen-landscape-orientation/iteration-002, dummy-text-in-history-carousel и specs добавления реальных стран. Более позднее main-game-screen-dialogs задаёт70%/fallback/IME gate. Сверка и отличия сред — visual-review.md; новые эталоны не утверждаются.
