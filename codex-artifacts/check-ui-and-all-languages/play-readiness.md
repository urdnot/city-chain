# Google Play preparation — local audit

Status: Pending. No Play Console access, upload, keys or production configuration changes performed.

| Item | Result |
|---|---|
| Application name / package | City Chain / com.example.citygame (final ID decision required) |
| Versions | versionCode 1, versionName 1.0; confirm intended first publication/update strategy |
| SDK | min24 / target36; meets current ordinary Android target API36 requirement as verified 2026-11-26 |
| Release flags | DEBUG=false, PROFILE_SESSION_START=false; no application-debuggable badging |
| Signature | Locally QA/debug signed; production signing/upload key and Play App Signing not prepared |
| AAB | Built app-release.aab; not production signed or uploaded |
| Languages | RU/UK/EN assets packaged; language split disabled |
| Catalog | Packaged database + manifest byte-identical to source; full read-only integrity/FK checks pass |
| Permissions | Own signature-level dynamic receiver permission; no INTERNET permission in release badging |
| Native dependencies | graphics.path and datastore_shared_counter, ARM32/ARM64/x86/x86_64; static alignment results below |
| Privacy / Data safety | Declaration and privacy policy still require preparation; offline operation does not remove this requirement |
| Store listing | Final localized descriptions/screenshots, icon/banner choice, support contact, audience/rating, countries and monetization require stage25 review |
| Licenses | GeoNames attribution exists in About; font license and final distribution notices require explicit inventory |
| Store delivery | Not checked; local APK install is not Play delivery acceptance |

Official sources checked 2026-11-26: [target API](https://developer.android.com/google/play/requirements/target-sdk), [16 KB support](https://developer.android.com/guide/practices/page-sizes), [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469). Recheck at publication. The 16 KB guide currently describes February 1, 2027 enforcement for updates; static ELF/ZIP checks do not replace a real 16 KB runtime check.

## Static native alignment

ZIP alignment command exit=0. ELF results:

```json
[
  {
    "library": "lib/arm64-v8a/libandroidx.graphics.path.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/arm64-v8a/libdatastore_shared_counter.so",
    "load_alignments": [
      16384,
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/armeabi-v7a/libandroidx.graphics.path.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/armeabi-v7a/libdatastore_shared_counter.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/x86/libandroidx.graphics.path.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/x86/libdatastore_shared_counter.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/x86_64/libandroidx.graphics.path.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  },
  {
    "library": "lib/x86_64/libdatastore_shared_counter.so",
    "load_alignments": [
      16384,
      16384,
      16384
    ],
    "elf_16kb_alignment": true
  }
]
```

## Resource and notice inspection

Legacy launcher PNGs exist for mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi; adaptive icon XML exists for API26 and themed monochrome API33. Russo One OFL notice is included as res/raw/russo_one_license.txt. Three About files link GeoNames; the final license/attribution wording should be reviewed during store preparation. Privacy policy is not present in the About text. Release manifest exposes only the launcher MainActivity; no debug prototype activities. allowBackup=true and backup XML are present; backup handling must be considered when preparing privacy disclosures. No account/Play Console declarations were inferred from offline behavior.
