# Proposed benchmark test compilation correction (not applied)

Current failure: compiling benchmarkAndroidTest includes design/UI tests referencing debug-only GamePrototypeActivity and CompletionPrototypeActivity. Non-debug benchmark deliberately has no such hosts. Original log: build/acceptance/stage_24/candidate-01/logs/benchmark-build.log.

Proposed scope: app/build.gradle.kts, inside the existing androidTest source-set declaration, only when stage7Benchmark=true, exclude com/example/citygame/design/** and com/example/citygame/ui/** from that test compilation. Keep catalog tests and shared fixtures; exclude further debug-dependent session test files only if compile evidence shows they need debug hosts. Debug tests and release sources remain unchanged. Never package debug hosts into the benchmark or relax its p95 thresholds.

Pending user answer before modifying build configuration. Repeat only benchmark build and intended CatalogPerformanceTest.

## Resolution

Historical proposal above was approved by the user and superseded by the verified implementation: only with stage7Benchmark=true, androidTest Kotlin roots are data tests plus shared fixtures, Java roots cleared. This also excludes debug-dependent session hosts. Default debug sources unchanged. Build and physical CatalogPerformanceTest passed; see defects.md ACC24-003 and runtime-report.md.
