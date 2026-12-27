# Design

## Context

`Difficulty` currently contains Easy, Medium, Hard. `DifficultyProfile` uses this enum for maximum city difficulty; `GameEngine.makeAiMove` checks `ScoreTargets` before selecting AI's answer. `GameEngine.acceptHuman` already constructs a trusted `Move` with played name, game letter, city identity, country and final reward including multiplier. `GameSession` owns its immutable accepted history. `GameCoordinator` owns active time, serialized commands, lifecycle and durable checkpoints, while `PartyCodec` currently uses version 4. Medium already has a deadline, lives, wildcard and terminal defeat. Those are the reuse points for Battle.

## Goals / Non-Goals

**Goals:** Integrate the battle state into the normal session transitions, preserve genuine accepted move accounting, reuse timed life mechanics and keep the new visual information accessible in both orientations.

**Non-Goals:** New city-catalog imports, new action resource types, changing base reward formula, granting additional lives, enabling XP or implementing result-screen content beyond the existing completion contract.

## Decisions

### Mode identity and rules configuration

Keep `Difficulty.Hard` for the third selected Android session mode, including catalog access and stable keys. Add an explicit Battle rules selection to immutable `SessionConfig`, supplied by the Android runtime for a newly started Hard session and persisted in v5. It is valid only for Hard. Select Battle mechanics by this original session configuration, never by effective AI difficulty. The original Hard threshold `victory_hard_score=16500` becomes inapplicable to Android Battle sessions. The console client `ConsoleGame` currently has a documented score-goal interface and no timer UI, and `ConsoleScoreTargets` reads the same XML resource, so preserve the legacy score-goal Hard configuration for the console and existing terminal checkpoints. Keep the existing threshold available to those callers. Add the new victory reason to the console's exhaustive event handling. Android user-facing English/Russian/Ukrainian labels use Battle/Сражение/Битва. Reuse the trophy-and-flags mode card and established completion artwork.

Add a validated immutable `BattleRules` and load its Android values from `game_rules.xml` near the existing survival, action and multiplier configuration. Defaults:

| Parameter | Value |
|---|---:|
| Minimum / maximum shield count | 1 / 3 |
| Shield value / health gate spacing | 1500 |
| Minimum / maximum encounter budget | 20000 / 22000 |
| Health selection step | 100 |
| Initial attack endings | 2 |
| Extra attack endings per broken shield | 1 |
| Ending series | 3 |
| Long-name variants | 2 × 7+ letters, 1 × 13+ letters |
| Country series | 3 |

Reuse survival rules for initial 3/maximum 5 lives, 25 seconds at full ×1, 1–9 second urgency and the existing multiplier parameters. Validate all positive bounds, step-compatible budget ranges, gates below initial health, option count against allowed language alphabet, and arithmetic limits. Use domain defaults for headless tests and console, with Android configuration injected by the existing factory. Snapshot actual generated parameters so a resumed battle keeps its original rules even when developer configuration changes.

### Encounter generation and state

Use the existing injected `RandomSource` with bounded discrete uniform draws. First choose N from 1–3, then choose total budget B from all multiples of 100 between 20000 and 22000 inclusive; H = B − 1500 × N. With the defaults this produces exactly the required per-N uniform ranges. If edited configuration makes those multiples incompatible, generate directly from the legal health values or report invalid rules. Draw shield types independently and uniformly from the three categories, and draw the two length variants equally often within length type. Use `languageProfile.playableEndings()` to pick an ending without using the UI locale or an additional catalog search. Country is chosen by the player's first accepted answer, not by the generator. Attack options use a draw without replacement from the same pool; reserve a maximum of five options visually.

Introduce an immutable state owned by `GameSession` with initial/current health, all ordered shield conditions, removed count or stable shield identities, active progress and country code, current attack letters and rule values needed for validation. Only sessions configured for Battle receive a Battle state. Assign each shield its original health threshold by remaining-count position from left to right (`N×1500` through `1500`); the leftmost remaining is the only one with progress. Keep generated random fields within accepted checkpoints, use actual sampled values for rendering, and validate restored state ranges, thresholds, option uniqueness and consistency with removal count. A failed initialization must not expose a partially generated session. Relevant invariant: `currentHealth >= activeShieldCount × shieldValue` and currentHealth ≤ initialHealth; health 0 requires no remaining shields. An independent AI-exhaustion victory may keep positive health and active shields.

### Transition order and scoring

Apply the accepted turn in the following order within one engine command:

1. Validate candidate normally, using the existing canonical/alias and used-city checks. Build `Move` using the captured multiplier and existing paid-hint equality semantics.
2. Evaluate the leftmost shield against that accepted move. For ending use `gameLetter`; for length count Unicode letters in the normalized played spelling (NFC, ignoring nonletter separators); for country use normalized two-letter `countryCode` from accepted city metadata. For a country mismatch, the newly valid country starts its own series at 1. An interrupted or hinted accepted turn resets the current series. A completed series removes exactly one shield, including one-city length variant, and the completing move cannot advance the newly exposed shield.
3. If independent and its ending matches the pre-move attack set, compute `damage = min(move.points, currentHealth − remainingShieldCount × shieldValue)`, otherwise zero. Debit health by damage. At the gate there is no deferred damage. Ordinary `humanScore`, reward stocks and booster update use the full accepted `Move.points`, even if attack is blocked.
4. If health is zero, publish immediate terminal Battle victory, with the accepted move, reward, shield removal and result in one revision. Do not select or pace another AI answer. Otherwise draw the next distinct attack set from the playable endings with size `initial + removedCount`, publish `AppTurn`, and commit before AI lookup. On a skip, reset the active series, draw next attack set, leave health and score unchanged, and commit the pending AI turn. A loss of life resets progress but keeps current attack options and health since the player's turn has not completed.

Use dedicated typed events or derived old/new battle state only where needed for UI. No shield removal, health damage, RNG refresh or streak change for rejected/failed input, cancelled letter dialogs, repeated command IDs, text hint search or paid-hint purchase. Only acceptance of a purchased hint resets a progress series. A paid hint that is edited to another independent valid city continues to be eligible. The old attack set is used for the completing shield move, preventing a new random letter from retroactively qualifying an attack. No artificial AI attack is added: life loss is the existing timer penalty. On valid AI exhaustion still use the existing `AiNoMoves` outcome and leave actual health/shields as facts for statistics or eventual summaries.

Examples with three shields and H=16000: after damage brings health to 4500, another attack of 600 gives 600 points and zero damage. If the next accepted attack of 600 completes the leftmost shield, the floor becomes 3000 before that attack, so health becomes 3900. If health is 3200 and the gate remains 3000, damage 600 is capped to 200 but 600 score is credited. If a final shield is removed at health 1500 by a move awarding 900 that matches the old attack set, health becomes 600. A later attack at least 600 ends the session. A nonattacking valid move can remove a shield with no health change. The sum of shield values is a generation budget and a damage barrier, not a separate reward.

### Timer, checkpoints and completion

Reuse `SurvivalState`/`SurvivalRules`, `LoseLife`, the `ScoreBooster` time profile, `GameCoordinator` deadline ownership and `HistoryActionOrigin.LifeLost` for both timed modes. Generalize the existing Medium-only checks in the domain, Android UI and serialization to the original timed mode. Avoid copying another timer or maintaining a second mutable life counter. Keep all current pause, validation, hint-search, AI, dialog, background and deadline concurrency behavior. Preserve existing penalty floor and urgent heartbeat semantics. Timer and life loss work independently of Compose; data transitions occur immediately under session ownership.

Add a `HumanVictoryReason` and `CompletionReason` representing opponent health depletion. `GameSession` invariants must allow a terminal win directly after an accepted human move and reject contradictory combinations of result, health, shields and mode. `GameCoordinator` currently maps terminal wins to FullWin and automatic defeat by life loss to Results; extend that path, including any branch that assumes success always precedes an AI reply. Save the terminal snapshot before enabling completion actions. Preserve score animations where existing completion gates allow them, state loss prevention and transactional statistics. No continuation for Battle; Easy/Survival continued AI uses Hard profile without becoming Battle.

Bump `PartyCodec` to version 5, serialize actual Battle state and the shared life state for new Hard snapshots, keep readers for v1–v4. Old Easy stays restorable. Before exposing the Continue button, atomically clear old-format Medium/Hard snapshots that represent unfinished, unconfirmed games, including a nonterminal victory decision; do not make a new battle from that history or finalize it. Preserve an already terminal snapshot or confirmed completion intent until its historical result is finalized using old rules. Migration only applies to old formats, not newly written Medium/Hard saves. Retain all other DataStore keys and statistics/progress. Restore pending AI work and purchased hint effects from committed data, never reroll shields/letters after process death. Preserve post-victory statistics consistency and handle failures with existing retry routes.

### Health and shield presentation

Introduce a thematic Compose battle status component and a separate compact presentation sharing the same immutable battle data. Reuse the existing track, number grouping, theme and animation infrastructure where the target is identical; fill direction changes to right-aligned red with edge at `x = W × (1 − currentHealth/H)`. The visible edge is straight, bounds and theme outline/shape remain fixed. Use the existing themed critical red color or a dedicated theme token for health, with accessible ink on the filled and empty parts. Display `remaining / maximum` inside the track at left, `Points N` localized above on the left, and player hearts below on the left. The existing score sprite is unchanged as a preliminary presentation decision. Health alone animates its boundary to the exact new fraction in 400 ms, with system motion settings and no extra score sprite. Use a single animation source for ordinary and compact views so switching branch does not replay a hit.

Create scalable vectors in `app/src/main/res/drawable` for crossed swords and the flag/geometry as appropriate; draw the parallelogram, dynamic text and progress circles in Compose (Canvas or measured text layout with theme colors). This avoids a separate bitmap/vector per letter, progress count or language. Shield backgrounds use a solid high-contrast themed ink and contrasting symbols. Each shield is anchored to its logical health boundary: bottom-left x = `W × (1 − threshold/H)`, the projection for a 1500 health interval defines the horizontal spacing; slant and internal padding are proportional to the available width. With three shields the leftmost is nearest the red fill edge as damage moves right. Keep all remaining positions fixed after a removal. In portrait use a wider, shorter parallelogram with the reference aspect ratio near 1.1:1, the slant near 22% of its width, and a slight symmetric protrusion above and below the bar. Extend each shield horizontally by at most 8% of its health interval, capped at 3 dp, to retain a visible gap between adjacent parallelograms. Reserve 3 dp at the right for the upper-edge overhang so the lower-left logical anchor never shifts. Limit badge height to 34 dp and adapt to the measured health interval while maintaining equal dimensions for all shields on a bar. In ordinary landscape shield height remains approximately twice the bar height. Include the actual protrusion in layout and reserve clear space for score and hearts. For compact mode align the top side of the parallelogram to the top of the health bar; use measured adaptive size so symbols/points remain legible and avoid covering numeric health. No redraw of city/score state based on measured pixel geometry.

Render the symbols according to the supplied reference: `...А`, `7+`/`13+`, or `1` and a flag; a row of 1/2/3 circles filled from left to right. Expose one semantic description per shield (type, criterion, progress), health as one progress indicator, lives and attack set with localized descriptions; shield decorative visuals have no actions. Color/ink contrast consistent with existing accessibility skill. Use common drawing metrics so Compact and ordinary show the same conditions. The order and threshold position matter even on narrow screens; adapt labels, gaps, slant and font size with actual measurements. At high font scale use full semantic descriptions and visible fallback in scrollable content when needed; avoid allowing input or controls to overlap.

### Header and IME adaptation

In portrait and ordinary landscape, reuse `CitiesTopAppBar.titleContent` for one centered crossed-swords icon plus `...a, ...b` style options (lowercase as in user's example). Keep existing Back, pause and theme buttons. Ordinary landscape retains 40/60 split and actual height measurements. At high font scale, reserve stable width for up to five letters and use the measured available title area.

Preliminary compact layout, to be verified and approved visually:

```text
Points N       Last city / action       ⚔ a, b, c
remaining / max  ━━━━━━━━━━━━━━━╱shield╱shield╱
♡ ♡ ♡ [reserve]       Game feedback        (timer)
```

Use the existing 80% visibility decision on the ordinary layout after opening IME and settling scroll. Battle also requires the health, shields and timer to remain visible: if the measured ordinary arrangement requires scrolling with IME open, compact the status even if the last city remains visible. Wide at 240 dpi demonstrated that its last city could fit while the timed ring was clipped. Compute the measured top-bar height once and share it with ordinary viewport calculation. The compact Battle panel retains its 72 dp toolbar height, centering a 20 dp upper row, a 13 dp health bar, and a 24 dp lower row starting 2 dp below the bar. Reserve 28 dp on the right for the multiplier, whose vertical center coincides with the health bar center. Compact shields are 18 dp tall, aligned to the top of the bar and ending before the visible hearts and message. The lower row aligns the hearts and message vertically and keeps the message centered under the history. The panel must leave the entire editor and confirmation available with the actual IME. Keep control hit areas, the five-heart reserve of 97 dp and click semantics, avoid a second ring or health bar in the body. The last entry retains its protected game-letter suffix and special action icon, full text accessible. Message is centered with respect to the history where space allows, with the same full-text fallback and clickable correction as current compact summary. The action matrix remains in the scrollable body. On transition, keep focus, selection, draft, timers and existing layout A/C state. Existing Survival layout remains 72 dp and continues its currently approved horizontal/vertical alignment. Use the `compose-ui`, `cities-light-minimal`, `android-accessibility` and `android-emulator-skill` workflows during implementation to capture and approve isolated debug fixtures on real emulators before activating production UI.

## Risks / Trade-offs

- Exact shield anchor positions and readable labels can compete on narrow screens → test N=3, health bounds and font scale, size the shield projection and internal text from measured width, preserve all condition descriptions.
- Random rare ending conditions may take many turns → use existing valid language endings, allow the normal change-letter/Joker resources and independently configurable parameters; test representative catalog data and do not silently reroll a persistent encounter.
- An attack may remove a shield and finish the game on the same command → compute in a single owner before publishing events and use tests with exact and overflow damage at boundaries.
- A restored Battle must not duplicate RNG effects or stats → store all battle state with command/revision, use existing durable coordinator and explicit completion reasons.
- Old Medium/Hard migration removes local in-progress sessions by user choice → limit deletion to old formats and unconfirmed nonterminal state, preserve Easy and all accumulated history/statistics and pending confirmed completion.

## Migration Plan

Implement domain and codec changes first, verify compatibility and mode isolation, then connect common timed logic and terminal routing. Generate UI assets and isolated previews, obtain approval, connect approved UI and run targeted verification including real IME and release build. Before syncing or archiving, apply the existing open specification changes in dependency order: `end-session-dialogs`, `progress-page`, `survival-mode`, `survival-ui-correction`, `survival-mode-ui-correction`, then `battle-mode`.
