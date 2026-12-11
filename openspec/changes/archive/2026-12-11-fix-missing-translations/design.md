## Context

The current debug report flags 120 entries in strings.xml, 16 in statistics.xml and 13 in milestones.xml. All 149 keys (146 strings and three plural resources) exist in values, values-en and values-uk. The sole values-ru entry is app_name. EnglishResourcesTest currently compares only Russian and English strings.xml.

## Goals / Non-Goals

Provide a complete English fallback, keep existing translations and retain meaningful lint checks. Leave unrelated resources, game rules, catalogs, language selection, release settings and archived specifications untouched. Verification runs entirely on the host.

## Decisions

1. Capture the effective language maps from the working tree before replacing files. Copy the three Russian resource sets to values-ru, retaining its existing Города label exactly once. Copy their English counterparts to values, retaining City Chain. Remove the superseded values-en files. Keep values-uk and Міста intact. Compare each language against its snapshot including XML escapes, whitespace, quantities and arguments.
2. Keep GameStrings scoped to the selected language and language splitting disabled. Android fallback changes only the unqualified text. Historical Russian-only scenarios in localized-game-presentation describe stage 20. This change targets the current three-language build and preserves the separate app-name-localization change.
3. Extend the existing XML JVM test to compare typed keys and nonempty content across all three files and locales. Detect duplicates before indexing. Match format argument positions and types while allowing reordered positional arguments. Validate each plural branch using language-specific quantities (one/other for English and one/few/many/other for Russian and Ukrainian). Check representative translated text and all launcher labels to catch swapped locales.
4. Use debug resource processing, JVM tests and full debug lint. Inspect fresh XML findings by issue ID. Suppressions, baselines and marking translated keys non-translatable would hide future regressions.

## Risks / Trade-offs

Overwriting values-ru/strings.xml wholesale would replace the Russian launcher label. Explicit assertions protect it. Static checks do not exercise device rendering. No emulator or instrumentation runs are planned.

## Migration Plan

Ship the resource moves and test changes together. Rollback restores the previous resource layout and test assumptions together. No user data migration is needed.
