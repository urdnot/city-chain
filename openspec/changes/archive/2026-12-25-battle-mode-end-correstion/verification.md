# Проверка

Прошли 479 JVM-тестов: 210 в `game-core`, 245 в `app`, 24 в `console-game`.

На эмуляторе `emulator-5566` (API 37) прошли пять целевых инструментальных тестов.

| Тест | Что подтверждено |
|---|---|
| `battleFinalDamageOffersContinuationWithoutAiReply` | При нулевом здоровье показан диалог с кубком. Системная кнопка «Назад» продолжает игру. До решения игрока приложение не делает ход. |
| `battleVictoryWaitsForImeAndUsesLocalizedTitle` | Диалог появляется после скрытия клавиатуры. Проверены строки на русском, английском и украинском. |
| `doubledPopupFitsNarrowWidthAndMovesAtTwiceTheSpeedAcrossThemes` | При начислении 600 очков появляются `+300` и `x2` одинакового размера. `x2` перемещается вдвое быстрее и темнее основного текста во всех трёх темах. Оба спрайта помещаются в узкой области. |
| `battleVictoryAppliesTheModeMultiplierOnTheResultsAndProgressScreens` | При выходе сразу после победы с 100 очками итоги и прогресс учитывают единую награду 150 XP. |
| `continuedBattleAwardsOrdinaryAndDoublePointsAndShowsFinalExperience` | Проверены диалог в портретной и альбомной ориентациях, продолжение касанием за пределами диалога, обычный и удвоенный ходы, поворот без повторного начисления и переход на итоги. Карточки XP и страница «Прогресс» совпали с расчётом награды. |

`openspec validate battle-mode-end-correstion --strict` прошла.
