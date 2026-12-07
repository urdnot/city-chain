# Proposal

## Why

The English policy was last changed on December 1, 2026 (9e320fe). Since then City Chain has added a second local leaderboard, persistent statistics and links from individual moves. The current wording could lead players to expect that leaving without saving a score discards all results, or that opening a city reveals nothing about the selected city.

## What Changes

- Revise `assets/private-policy/content.md` using the English draft in design.md.
- Explain local use, visibility on shared devices, retention, deletion and Android backups.
- Describe optional external links, including the public city identifier, and distinguish website requests from offline gameplay.
- Preserve the developer, contact, page metadata and original effective date. Date the revision when the text is updated.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None. This documentation change leaves the About link and all application behavior intact.

## Impact

Only the repository policy source changes during implementation. Publishing to GitHub Pages and reviewing the Play Console listing are separate release actions. No runtime, permission, storage, translation or dependency changes.