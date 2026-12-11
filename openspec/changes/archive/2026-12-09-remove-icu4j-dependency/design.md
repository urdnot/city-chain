## Context

Android ICU is available from API 24. See compatibility-check.md for measured Unicode differences. The approved simplification accepts platform-dependent results for new input.

## Goals / Non-Goals

Keep validation small. No bundled Unicode tables, exact ICU4J emulation, schema changes, R8 or changes to release settings.

## Decisions

Use platform normalization, character properties and grapheme boundaries. Recognize the three valid subdivision flags for validation without API 34 string properties. Preserve the submitted normalized text. Run actual Unicode tests on Android and keep ranking and coordinator tests independent of Android stubs.

Validate new input fully. On read retain structural and unsafe-text checks without reapplying input limits or rewriting names. A saved emoji name can exceed the local grapheme limit after an update.

## Risks / Trade-offs

Android versions may count or normalize newer characters differently. Test limits with stable examples, record observed differences separately and verify a populated upgrade on API 24 and a recent emulator.

## Migration Plan

No migration. Preserve the signed baseline, compare builds and revert the implementation together if needed.
