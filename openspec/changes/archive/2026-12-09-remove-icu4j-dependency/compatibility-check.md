# Platform comparison before implementation

The same standalone probe used root-locale character BreakIterator, UnicodeSet
mark membership and Normalizer2 on two emulators and the existing JVM library.
These are API observations, not end-to-end application test results.

| Input or operation | ICU4J 76.1 | Android API 24 | Android API 37 |
|---|---:|---:|---:|
| Unicode version | 16 | 8 | 17 |
| 👩‍🚀 clusters | 1 | 2 | 1 |
| 👨‍👩‍👧‍👦 clusters | 1 | 4 | 1 |
| 🧑🏽 clusters | 1 | 2 | 1 |
| क्ष clusters | 1 | 2 | 1 |
| 🇵🇱 clusters | 1 | 1 | 1 |
| U+1E4EC in category M | yes | no | yes |
| NFC of U+105D2 U+0307 | U+105C9 | unchanged | U+105C9 |

With 19 ASCII letters followed by 👩‍🚀, the measured counts imply 20 versus
21 clusters. TopTenPolicy validates stored names again, so a direct swap can
break reading a previously valid board. Handling three subdivision flags alone
cannot resolve this. Exact parity needs versioned Unicode data and algorithms.

Approved decision: allow platform Unicode differences for new submissions
while retaining the limits and safety checks, and separate stored-row integrity
checks from version-dependent input validation. Keep malformed-row protection
and test legacy reads. This changes the proposed parity requirement.

Baseline release 1.1 (2), minSdk 24, minification off, 36,259,779 bytes.
SHA-256 8DB58150F8C5215AF4607923A43473F9DF53A43AD446633FEC1CFD33BAC4CA2D.
Original artifact retained beside the new bundle as app-v1.1-2-before-icu-removal.aab.

## Implementation verification

The signed release 1.1 (2) now measures 23,071,066 bytes, down 13,188,713
bytes (36.37%). SHA-256 EC95E0C8E2F73C13BE1736FB8337AAE97FDF3350A328644A9DFDFB2C62A3136D.
Strict signature verification passed. Gradle releaseRuntimeClasspath has no
icu4j match. All three DEX files lack IBM ICU descriptors and the archive
contains no IBM ICU resources. Minification remains disabled.

The app debug JVM suite passed 207 tests. API 24 and API 37 each passed
20 instrumented checks covering storage, localized completion and upgrade.
For the upgrade, an old debug build wrote two names to both boards in an
isolated Room file, including 20 family emoji. After an in-place APK update,
the new build checked names, scores and order and added another result.
The temporary two-build probe was removed. HighScoresStorageTest retains an
equivalent seeded-row regression. Both emulators ran without persisting changes.

Release lint passed. Full debug lint failed with 149 MissingTranslation
errors in unrelated resources and reported 29 warnings. No API compatibility
errors were reported. No translations or lint suppressions were changed.
New complex nicknames follow the device Unicode version as agreed above.
