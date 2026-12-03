# catalog-memory-free-issue — implementation report

## Scope and implementation

Production change is limited to AndroidCatalogProvider.kt. AndroidCatalogBundle now owns Installed/snapshot/connection through a single nullable payload slot; successful close closes SQLite and releases that slot and its notification. Small immutable metadata (language, versions, file, hash, timings) stays available. Closed adapters/runtime reference only the light shell. Busy close preserves the payload; subsequent operations through closed owners fail with CatalogClosedException.

Provider removes closed instances by object identity, dispatches close notifications outside the bundle gate, and purges closed entries before any new preparation. A delayed old notification cannot evict its replacement; independent open views are retained. Current runtime disposal already delegates to bundle.close and coordinator clears runtime on success; no production coordinator/factory changes were necessary. Read guards, cancellation, single-flight and file cache policies are unchanged. No System.gc in production, largeHeap, swallowed OOM, snapshot/index optimization or new dependency.

Compiled field inspection (javap) confirms the heavy Installed object is held only in payload, with no hidden constructor capture. Internal ownsPayload/retainedViewCount boolean/count seams and controllable close dispatch support deterministic tests without exposing/retaining snapshots in diagnostics.

## Verification completed

- Grouped debug/release/test builds, lintRelease and the 21 GameCoordinatorTest JVM tests passed (build/catalog-memory-free-issue/build.log). Lint: 0 errors, 25 existing warnings.
- On the original SM-A256B/API36 phone, the addressed lifecycle/multilanguage/adapter pack ran 15 tests. All new release/ownership/race/runtime tests and the existing cancellation/concurrency/adapter cases passed. One existing reviewedAssetRetainsLivePreviousFixture test had stale pre-stage22 catalog version/SHA expectations; only those two pins were updated to the accepted english-stage22-v1 pair, and only that test was rerun: 1 passed in 9.932 s. Evidence: lifecycle-tests.log, pin-retest.log.
- Structural coverage: retained shells/adapters, payload gone after close, cached count zero, metadata preserved, busy/duplicate close, all closed operations including old runtime, failure/cancel/retry, delayed close notification outside gate and identity-safe eviction, EN reopen and independent RU/EN views. Small fixtures and barriers are used; no GC timing is used as a pass criterion.

## Real-catalog qualification

One fresh instrumentation process, one provider/factory, same runtime disposal path. Sequence EN→EN→RU→EN→RU, each session closed before the next. Closed runtimes, shells and search adapters remain referenced intentionally; no full snapshot/City collection is retained by the measurement code. No forced GC between openings; a single optional GC sample occurs only after the complete chain.

Phone max heap is confirmed as 268435456 bytes. Per-phase heap, open/preparation time, AI query result count and payload/cache state are saved incrementally to qualification.json. Exact query + real engine Start and AI candidate visit run in each view. Qualification passed: 1 test, 0 failures, 141.531 s. The full five-opening sequence completed on the original phone, with five retained closed shells/runtimes and no OOM. Results are preserved in evidence/qualification.json. After every close ownsPayload=false and retainedViewCount=0.

## Catalog and user data

SQLite/manifest hashes were captured before/after the code change and match. SQLite SHA256 remains 9d3fb6b60a77c4c7fc601b882e5335c3ffe2081419476e86e0fed730bae65e78. No source import, catalog model/rank/difficulty/content or game-core change. APK updates use install -r without uninstall/clear. Tests use isolated fixtures or read the production catalog; settings, records, phone animation/timeout/IME settings are not modified. No screenshot/UI matrix, extra emulator run or benchmark80.

## Limitation

This fixes ownership of closed data, not the size/CPU cost of one newly prepared English index. A 256 MiB cold-start OOM would remain a separate acceptance blocker requiring a separately agreed preparation optimization; no such exception may be silently reported as fixed.

### Measured phases (debug instrumentation, original phone/API36)

| Phase | Open seconds | Managed heap at open, MiB | Owned payload/cache entries after close |
|---|---:|---:|---|
| EN first |43.58|170.4|false / 0|
| EN repeat |40.85|165.5|false / 0|
| RU |8.30|56.6|false / 0|
| EN after RU |40.60|165.4|false / 0|
| RU after EN |7.91|51.3|false / 0|

Max heap: 256 MiB. Post-chain diagnostic GC sample: 2.37 MiB with all five closed shells/runtimes still retained. GC was not forced between the five openings; the pass criteria were released ownership and correct live operations, not immediate heap reduction after close. The crash buffer after the run contains no new application crash compared with the captured pre-run buffer. No claim is made that a single English preparation became faster: its costly new-index construction remains unchanged.

## Outcome

The confirmed closed-payload/cache ownership defect is fixed and qualified on the original 256 MiB phone. All targeted checks have completed successfully (14 initial lifecycle cases, the corrected stale asset-pin case on retry, 21 coordinator JVM cases, and one real five-phase qualification). Only the stale two-pin assertion needed a test repeat; the real catalog sequence was run once. There were no extra device/UI/performance campaigns or data imports. Build logs, field inspection, original crash evidence and hash captures remain under build/catalog-memory-free-issue; the compact real-run result is included under evidence.

APK: build/catalog-memory-free-issue/app-release-qa.apk, signed with the existing local Android QA/debug certificate for installation. This is a release build (debuggable=false), not production Google Play signing. Review the change before archiving. Startup-speed optimization remains separate.

Installed the fixed release APK over the existing phone application with install -r; package flags confirm DEBUGGABLE is absent. SHA256 CD5F392594008FAFF980206EE5482F9FA959493A5969064C8C5D0A6D182FC868. User settings and scores were not cleared. SQLite and manifest hashes are unchanged from the before-run captures. All five tracked implementation tasks are complete; no required check was deferred.
