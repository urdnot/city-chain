# Design

## Context

The review compares commit 9e320fe with the current source. The About screen links to a separate GitHub Pages site via `assets/private-policy/link.xml`. The original policy change also used documentation-only planning.

## Goals / Non-Goals

Explain what survives a game, who can see it and what leaves the device when a player follows a link. Keep the English source ready for publication. Exclude changes to gameplay, hosting, store declarations and the linked URL.

## Decisions

- GameCoordinator finalizes statistics separately from named scores. RoomHighScoresRepository ranks two boards independently. Explain both choices in player terms.
- ChainStatistics and statistics_rules.xml limit only recent lengths to 500. The last session marker prevents duplicate accounting. Milestones and MilestonesTest distinguish the route through catalog cities from device location and preserve a played spelling. Country counts can include repeats across games.
- GameContent and HistoryLink pass a city-specific address to an external handler. AboutDocumentScreen also opens the policy itself. Avoid blanket claims that no information can leave the device.
- AndroidManifest.xml permits backup. Neither backup_rules.xml nor data_extraction_rules.xml explicitly excludes these records. Describe possible restoration without guaranteeing backup or deletion of external copies.
- Retain the original effective date and use the actual edit date for Last updated. The draft assumes adoption on December 7. Preserve the existing public identity and email. Do not invent support retention periods.
- Editorial reference: [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en).

## Risks / Trade-offs

The hosted copy may differ until separately published. Flag that handoff. Confirm the release matches these disclosures before publishing. Recheck the history limit if configuration changes.

## Proposed English source

```markdown
---
title: Privacy Policy
---

# Privacy Policy

**Application:** City Chain

**Developer:** Cosmic Pickle

**Effective Date:** December 1, 2026

**Last updated:** December 7, 2026

## Playing offline

Cosmic Pickle is an independent software development brand. You can play City Chain offline without an account. The game checks your answers against its built-in city catalog, keeps track of moves and calculates scores on your device. It does not send your gameplay records to the developer. It contains no advertising or analytics SDKs.

The game does not request access to your contacts, device location, camera or microphone.

## What the game saves

- **High scores.** You can enter a nickname to save a qualifying score. The general and personal leaderboards are both local to the app. Each keeps up to ten entries. A name and score can appear on either or both boards and stay on each until displaced or deleted.
- **Game statistics.** When you finish a game and return to the menu, the app can update statistics even if you leave without saving a named score. Statistics are shared across names, languages and difficulty levels on this installation.
- **Results history.** The game keeps the lengths of the most recent 500 recorded chains. A chain includes your moves, suggested cities you play and the app’s moves. Older lengths drop out as new games are recorded.
- **Country totals.** The map counts accepted cities you named without a hint. Naming the same city in another game can add to its country’s total again.
- **Personal bests.** The game keeps your longest chain, fastest answer, most countries in one game, highest score, longest city name and greatest route distance. For the longest name it keeps the spelling played, language, letter count and catalog identifier. Distances use the coordinates of cities in the catalog. The game does not track your movements.
- **Settings and layout.** The app remembers your language, difficulty and theme. It saves screen and keyboard measurements to fit the game to your display. A local game identifier helps prevent counting a finished game twice.

Anyone who can open Achievements on your device can see saved names, scores and statistics. You do not need to use your real name.

## Optional links and contact

The About screen can open GeoNames, the Creative Commons license and this policy, hosted on GitHub Pages. A long press on a city name in the move history can open its GeoNames page. That address includes the public GeoNames identifier of the selected city. It does not include your nickname, score or full move history.

Your browser or another external app handles these links. When you visit a page, the site or its host can receive the requested address, your IP address and browser information. Their privacy policies apply to those visits. You can play without opening any links.

If you email the developer, the developer receives your email address and the information you include and can use them to respond to your inquiry.

## Storage, security and deletion

Android restricts access to the app’s private storage. The developer does not keep a server copy of your game records. Country totals and personal bests can remain after a game drops out of the results history. Totals accumulate and better results replace earlier personal bests. Settings and layout values remain until updated or cleared.

To remove local game data, clear City Chain’s storage in Android settings or uninstall the app. This also removes saved names, scores, statistics and preferences from the installation.

Depending on your device and settings, Android may back up app data or transfer it to another device. Restoring a backup can bring records back. Manage backups through your device or backup provider. Clearing the app’s storage does not delete emails you sent or records held by websites you visited.

## Contact Information

For privacy questions about City Chain, email mr.urdnot@gmail.com.
```