# Catalog runtime qualification

Read-only SQLite integrity_check=ok; foreign_key_check empty. Manifest SHA/size and both packaged assets match exactly. No import/download or catalog changes.

| Language | Cities | Names | Difficulty (level,count) | Countries |
|---|---:|---:|---|---:|
| ru | 34831 | 35837 | [[1, 375], [2, 2645], [3, 10835], [4, 20976]] | 244 |
| uk | 34831 | 35176 | [[1, 318], [2, 2082], [3, 10558], [4, 21873]] | 244 |
| en | 31717 | 97734 | [[1, 315], [2, 2435], [3, 13593], [4, 15374]] | 244 |

Index definitions and reproducible canonical/alias/apostrophe/ambiguity corpus: `build/acceptance/check-ui-and-all-languages/candidate-01/catalog-package-report.json`. Runtime rule/search/performance results will be appended after instrumentation; SQL integrity alone does not prove language normalization.

## Physical non-debug on-demand benchmark

Separate QA benchmark package, same catalog/backend; not substituted for release UI. One bounded test across all three languages passed. Existing exact p95<=50 ms / fuzzy<=200 ms budgets unchanged. First query and each raw sample retained in performance/on-demand-*.json.

```json
{
  "ru": {
    "first_ms": 3.742731,
    "exact_p95_ms": 1.033231,
    "fuzzy_p95_ms": 7.460385
  },
  "uk": {
    "first_ms": 2.685077,
    "exact_p95_ms": 0.820885,
    "fuzzy_p95_ms": 8.052423
  },
  "en": {
    "first_ms": 4.299808,
    "exact_p95_ms": 1.200115,
    "fuzzy_p95_ms": 25.72123
  }
}
```

## Memory qualification

Standard API24, 256 MiB managed heap: repeated real-catalog starts completed with retained closed shells/runtimes. Sequence EN/EN/RU/EN/RU/UK/EN/RU/EN/UK includes required RU→UK→EN→RU→EN→UK. All ten closed phases report ownsPayload=false and cached_views_after_close=0; report complete=true. Raw report: performance/memory-256m.json. No forced GC enables the chain; final GC is diagnostic only. Old full-name-read profiler and legacy prepared-catalog AI benchmark are not production on-demand measurements; percentile goldens ran separately.
