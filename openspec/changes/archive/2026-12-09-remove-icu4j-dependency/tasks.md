## 1. Baseline
- [x] 1.1 Preserve signed baseline and seed both boards with the old validator on API 24 and a recent emulator.
- [x] 1.2 Document measured Unicode differences and the agreed platform behavior.

## 2. Implementation
- [x] 2.1 Replace ICU4J with platform validation, keep input limits and protect legacy reads.
- [x] 2.2 Cover boundaries, flags, unsafe input and legacy rows on Android. Retain JVM coverage for ranking and session behavior.
- [x] 2.3 Run JVM tests and Android lint, checking API compatibility.

## 3. Verification
- [x] 3.1 Verify upgrade, storage and completion on both emulators.
- [x] 3.2 Inspect release dependencies, DEX and resources, sign and verify a comparable AAB without R8.
- [x] 3.3 Report measured savings, test results and limitations.
