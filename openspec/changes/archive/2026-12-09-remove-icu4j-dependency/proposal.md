## Why

ICU4J 76.1 adds 10.26 MiB of compressed data alone to release 1.1 for nickname validation. Android already supplies ICU at the project's minimum API 24, but its Unicode behavior varies by release.

## What Changes

- Replace bundled ICU4J with Android ICU using the Unicode version supplied by each device.
- Keep validation limits, error categories and readable legacy scores. Allow platform differences for complex text.
- Verify the rules on API 24 and a recent Android version and measure the release bundle reduction. Keep R8 disabled.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `score-player-names` specifies cross-version compatibility and use of platform Unicode support without shipping ICU4J.

## Impact

Affects app dependencies, HighScoreValidation, its JVM and device tests and release verification. No UI, scoring, database schema, minimum SDK, signing or publishing changes.
