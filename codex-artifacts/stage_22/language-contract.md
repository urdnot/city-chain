# English rules contract — stage 22

Profile/normalization version: english-stage22-v1. The same parser is used by runtime input, source names and aliases. Keys use lowercase a–z, collapsed spaces and normalized hyphens. Other punctuation is removed; Latin NFD marks and ł/ø/æ/œ/ß/ð/þ are normalized with original UTF-16 ranges. Other scripts, digits (including Unicode digits), symbols, formatting controls and orphan marks are rejected as whole names.

The first letter includes x. The last letter scans backwards past separators and x, preserving the key; Halifax → a, Bordeaux → u, Phoenix → i. Names without any playable final letter are excluded from the catalog. Expanded letters retain their original glyph range.

Russian parsing and game/AI/search algorithms are unchanged. Production registries contain ru,en; uk/es remain unsupported. English sessions pin their language through Continue Expert and rotation.

## English presentation glossary and checks

Cities; Start; Scores; Easy / Medium / Hard / Expert; Russian / English; City starting with …; Perhaps …?; Well done!; Finish the game?; Enter name; Save and exit; Cancel; Continue; Retry; Exit. The complete strings.xml translation preserves the original format placeholders and all accessibility/completion/error keys. TOP10 remains shared, with Latin letters only and at most 12 characters for a player's name; digits are not accepted. Menu language is independent of system locale.

The API24 platform fallback supplied all 286 distinct display letters in the shipped English names. Original Russo One stays unchanged for RU and is reused by EN. On small landscape height with IME, the existing scroll fallback is expected: content and dialog actions remain reachable through scrolling; the new language does not replace the approved IME/layout policy.
