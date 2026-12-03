# Agent B completed draft range

- Selection rows: **11701–17400 inclusive**, Python slice `[11700:17400]`.
- Completed: **5700 proposals**, all `draft`, in 12 TSV batches (11 × 500 + 200).
- Exact source IDs and RU text copied from selection without edits. No missing or extra assigned pairs; no duplicate source pairs.
- Each batch validated with imported `translation_tool.validate_rows(rows, selection, partial=True)` before saving. Combined assigned range revalidated after contextual corrections.
- Combined result: 5700 valid rows; 64 same-city normalized-key collisions retained with both source links. The validator reports 17364 missing relative to the entire selection, which are outside this assigned range.

## Linguistic scope and limits

All 5700 candidates were manually proposed using model linguistic knowledge with the country and ASCII geographic name shown alongside each RU source. Python only copied source fields, assembled TSV, and validated; it did not transliterate or translate. No external machine translation or source reference service was used. Candidates are proposals, not user approvals or reference-verified exonyms.

An additional contextual spotcheck inspected 44 selected records including French, Dutch, German, Czech, Italian, Albanian, Portuguese, English Caribbean, Spanish Mexican, Haitian, and South American examples. It covered short names, aliases, compound names, source qualifiers, apostrophes, and malformed source translations. It led to 16 explicit contextual corrections. This extra spotcheck is separate from proposing each candidate and does not establish full independent linguistic verification.

`agent-b-notes.json` records 31 specific uncertainties/contextual decisions plus general regional pronunciation concerns. In particular, the RU name Неукен is attached to contextual Venado Tuerto; the proposal follows the geographic identity and requires source review. Semantic calques such as Черногория for Brazilian Montenegro and Кавказ for Colombian Caucasia were replaced using context. Source aliases remain separate even where UK keys coincide.

No catalog, runtime, shared selection, source rules, or other agent files were modified.
