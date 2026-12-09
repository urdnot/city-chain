# Design

## Context

The baseline is the December 7 policy in commit 9a2add0. Review included the working tree and archived changes through December 9. Package renaming, catalog corrections and keyboard timing do not themselves add a disclosure. The existing description of the statistics remains relevant.

## Goals / Non-Goals

Give players and parents practical instructions for controlling stored records and optional links. Keep the existing Markdown front matter and contact details. No publication, change to app behavior or claim of legal compliance is planned.

## Decisions

- Explain the brush using the English labels. AchievementResetTest, the score repository and ChainStatistics.reset distinguish the two leaderboards, remove statistics and leave preferences intact.
- HistoryLinks, SharedSettingsRepository and HistoryLinksTest show that only confirming with the box checked saves the preference. It applies across sessions and users of the installation. Cancelling leaves it unchanged. About links have their own behavior.
- The manifest, both XML rule sets and AndroidBackupPolicyTest establish the intended exclusions. [Android documentation](https://developer.android.com/identity/data/autobackup) describes manufacturer differences. Earlier copies may remain.
- [GitHub Pages documentation](https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages) explains IP logging. The support deletion request follows the developer’s stated practice. Avoid assigning an unverified retention period.

## Risks / Trade-offs

The public page may describe more than one installed version. Qualify backup behavior by version. The local revision does not update GitHub Pages automatically. Check the published text against the distributed build separately. Do not invent a controller identity, address, legal basis or retention deadline. The prior privacy audit remains a separate review.

## Proposed English text

Use only the Markdown inside the fence. Replace the revision date if implementation occurs later.

```markdown
---
title: Privacy Policy
---

# Privacy Policy

**Application:** City Chain

**Developer:** Cosmic Pickle

**Effective Date:** December 1, 2026

**Last updated:** December 9, 2026

## Playing offline

Cosmic Pickle is an independent software development brand. You can play City Chain offline without an account. The game checks your answers against its built-in city catalog, keeps track of moves and calculates scores on your device. It does not send your gameplay records to the developer. It contains no advertising or analytics SDKs.

The game does not request access to your contacts, device location, camera or microphone.

## What the game saves

- **High scores.** You can choose a nickname to save a qualifying score. Please use a made-up nickname and leave out your real name, contact details and other personal information. The overall and personal leaderboards are local to the app. Each holds up to ten entries. A nickname and score can appear on either or both boards until displaced or cleared.
- **Game statistics.** Finishing a game can update your statistics even if you leave without saving a score under a nickname. Statistics are shared across nicknames, languages and difficulty levels on this installation.
- **Results history.** The game keeps the lengths of the most recent 500 recorded chains. A chain includes your moves, suggested cities you play and the app’s moves. Older lengths drop out as new games are recorded.
- **Country totals.** The map counts accepted cities you named without a hint. Naming the same city in another game can add to its country’s total again.
- **Personal bests.** The game keeps your longest chain, fastest answer, most countries in one game, highest score, longest city name and greatest route distance. For the longest name it keeps the spelling played, language, letter count and catalog identifier. Distances use city coordinates from the catalog. The game does not track your movements.
- **Settings and layout.** The app remembers your language, difficulty, theme and any saved choice to skip the GeoNames question described below. It saves screen and keyboard measurements to fit the game to your display. A local game identifier helps prevent counting a finished game twice.

Anyone who can open Achievements on your device can see the saved nicknames, scores and statistics.

## Optional links

You can play without opening any links. The About screen has links to GeoNames, the Creative Commons license and this policy.

A long press on a city name in the move history lets you visit its GeoNames page. By default, the game shows the address and asks before opening it. You can cancel without visiting the site. The address contains the public identifier of the city you chose. It does not contain your nickname, score or full move history.

If you check **Don’t ask again** and tap **Open**, the app saves that choice on your device. Future city links from the move history open without asking, including for other people who play on the same installation. Cancelling does not save the choice.

Your browser or another external app handles these links. When you visit a page, the site or its host may receive the requested address, your IP address and information about your browser. Their privacy policies apply. GitHub Pages hosts this policy and logs visitors’ IP addresses for security.

## Keeping and clearing data

Android restricts access to the app’s private storage. The developer does not keep a server copy of your game records. Country totals and personal bests can remain after a game drops out of the results history. Totals accumulate and better results replace earlier personal bests.

**To clear achievements**, open Achievements, tap the brush and confirm. This removes saved player scores and nicknames from both boards. The overall board returns to its ten built-in entries. The personal board, results history, country totals and personal bests are cleared for everyone using this installation. Your settings, including the GeoNames choice, stay in place.

**To remove all local game data**, clear City Chain’s app storage in Android settings or uninstall the app. This also removes preferences and layout measurements. Clearing app storage makes the game ask again before opening city links. There is no separate switch in the game to turn that question back on.

## Backups and moving to another device

The current version of City Chain disables Android app backup and excludes its data from standard Android device transfers. You may lose your records and settings if you clear app storage, uninstall the game or change devices.

Earlier versions allowed Android backups. Updating the game or clearing local data does not delete copies already held by a backup provider. Some device manufacturers or other transfer tools may handle data differently. Check your device or backup provider’s settings to manage any existing copies.

## Contact Information

For privacy questions about City Chain, email mr.urdnot@gmail.com. If you send an email, the developer receives your email address and the information you include and may use them to reply. You can ask the developer to delete your correspondence at the same address.

Clearing game data on your device does not delete emails or information held by websites you visited.
```
