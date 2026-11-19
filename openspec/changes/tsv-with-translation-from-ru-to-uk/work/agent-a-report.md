# Agent A draft preparation

Completed selection rows **6001–11700 inclusive**, exactly **5700** proposals in **19 batches of 300**. All statuses are `draft`. All source IDs and Russian display strings were copied literally from selection.

Every proposal was explicitly authored by the model from the per-row country/name context. No mass letter replacement, external MT, external dataset upload or external reference queries were used. The compact review used RU names, country codes, ASCII names and adjacent aliases; coordinate and original-language reference verification was not performed. These are plausible draft Ukrainian transcriptions/exonyms, not linguistically approved records.

Each saved batch passed `translation_tool.validate_rows(rows, selection, partial=True)`. Combined coverage was checked against exactly `selection[6000:11700]`; missing/extra sources in this assigned range: zero; duplicate source pairs: zero; empty/unplayable names: zero. Combined same-city normalized-key collisions: 58; all source aliases retained.

Final audit corrected the Nishiwaki spelling and obvious malformed source/context cases including Beshariq, Iba, Xinyang, Tumen. Source/context conflicts, historical aliases, transliteration choices and descriptors requiring review are recorded in `agent-a-notes.json` (117 flagged records, plus general limitations). Flags are examples requiring attention and do not imply remaining records are reference-verified.

The JSON contains batch hashes and exact validation result. No shared files, runtime code or catalog were changed.
