> Актуализация кандидат02: исходные измерения/проверки ниже относятся к кандидат01 (SHA256 2a25c0fc69bcfb6157c3ef32d61e2ea4ff76a67b628b808c99cd176e8adab812). Каталог/manifest побайтно равны кандидат02; его APK SHA256 098db58252e8e9a7ee35dd8d1a34590b40ef00f6d6a838ec7ce90d8b11d205de, размер23 073 629 байт. Для неизменённых подсистем результат перенесён с обоснованием в candidate.md; времена не выдаются за новые измерения.

# Stage24 runtime report

## Physical signed release startup

Candidate01 APK SHA256 2a25c0fc69bcfb6157c3ef32d61e2ea4ff76a67b628b808c99cd176e8adab812. SM-A256B/API36. Process-cold means new application process with installed catalog intact, not empty OS page cache or clean app data. Host interval: native Start tap through first UI dump containing editable city field. UI polling/ADB overhead included; internal preparation phases cannot be inferred from this interval. Three samples/language only: no startup p95 or new SLA.

| Language | New process ms | Reopen1 ms | Reopen2 ms | Median ms |
|---|---:|---:|---:|---:|
| ru | 9140.200 | 9181.777 | 9142.777 | 9142.777 |
| uk | 9246.889 | 9696.870 | 9577.625 | 9577.625 |
| en | 16154.070 | 15944.504 | 15806.336 | 15944.504 |

Raw samples and27 dumpsys meminfo points: phone-timings/. Before/ready/closed snapshots are not absolute memory peaks. Dalvik heap Alloc and TOTAL PSS units KiB, parsed inventory/phone-memory-summary.json. No forced GC in physical samples.

## Controlled ownership and heap

Original heap268435456 bytes/256MiB; EN→EN→RU→EN→RU with five retained shells/runtimes: every payload_owned_after_close=false and cached_views_after_close=0. Existing closed-runtime/adapter rejection tests passed. Diagnostic final GC is not the proof. UK sequence RU→UK→EN→UK also passed; raw open_ms in inventory/uk-lifetime.json. These are debug API24 evidence, not release startup SLA.

## RU-only physical Android benchmark

Non-debug .benchmark package, same catalog SHA, 2400 calls/operation. Exact p95=0.072500ms (budget50ms); fuzzy p95=6.195462ms (budget200ms): Passed. Build/test roots were corrected with user approval; debug UI hosts were not added to release or benchmark.

Fresh isolated install total=6.058s, reopen same process=5.283s. Full per-phase ns, raw.csv, corpus.json in ru-android-benchmark/. Copy/validation/preparation are separately recorded there. Sampled peak heap/PSS=180650720/345556992 bytes includes reference catalog, corpus and report buffers, not pure production memory. This RU run is not UK/EN Android budget evidence.

## JVM comparative search

Same host/JDK, seed42,warmup1,iterations3,20 canonical cities/difficulty. Preparation excluded. Per-query min/median/max printed by original program reconstruct the unordered three samples; original call order unavailable. Raw console and160-row corpora/language retained. p95 uses nearest rank. fuzzyExecuted is wrong for EN/some UK due Russian normalizer in the old reporter; group by actual resolver status instead. No code/algorithm changed for this reporting limitation.

| Language | Preparation total ms | Exact p95 us | Typo phase p95 us | Fuzzy-status-only p95 us | Intended target |
|---|---:|---:|---:|---:|---|
| ru | 1421.953 | 21.4 | 4226.1 | 4302.5 | 61/80 |
| uk | 1826.843 | 32.3 | 4917.0 | 5004.0 | 65/80 |
| en | 2675.519 | 14.3 | 11330.6 | 11396.6 | 63/80 |

Typo phase includes successful Fuzzy, NoMatch/other statuses and length limits; intended target need not be returned100%. Exact found80/80 for each language. JVM figures are not UI latency/SQL lookup per query or a physical Android performance gate.

## Size comparison

| Artifact | Historical RU stage19 bytes | Current three-language bytes |
|---|---:|---:|
| Signed APK | 12669789 | 23073629 |
| DB on disk | 7614464 | 28880896 |
| DB compressed entry | 3557925 | 13886234 |

Historical APK SHA256 c8db86deb7e3a8af9834f9fd147823df477d9be6c2c91db5ab9a29814d2d08d3. Historical app/data differ from current, so this is an observed release comparison, not isolated language-only overhead. Manifest current 13936 bytes. Current DB/manifest hashes unchanged; raw source TSV not downloaded or imported.

## Limitations and outcome

No product OOM/ANR/crash established in completed runs. Slow visible startup is measured but no numeric SLA is approved; optimization not part of stage24. Visual defect ACC24-005 independently blocks Ready. AVD svc wifi commands failed with shell CHANGE_WIFI_STATE SecurityException (not game crash); offline verification used root eth0-down on own AVD, main routing table empty, then eth0 restored. ConnectivityService still reported cached default network100; do not claim it reported none. Three fresh-process offline games succeeded under transport-down conditions.
