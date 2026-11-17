# Catalog activation — multilanguage foundation

Active package: `multilanguage-foundation-ru-v1`, manifest format2, SQLite schema2, generator catalog-tool-5, algorithm fr-v4-pplc-bonus. Enabled data/profile/presentation language remains ru. Parent: pplc-bonus-v1.

SQLite SHA-256: `533ec948352a0bfe4b1e090341a556bfdbe5bbd104102123d75f10276469d9f0`; size 7,524,352 bytes. Asset pair: app/src/main/assets/catalog/cities-ru.sqlite and catalog-manifest.json. The build checks the pair's checksum/size and the RU-only declaration before packaging.

Data are unchanged: 33,401 cities,33,401 canonical names,1,027 aliases,34,428 total names,244 country translations; difficulty counts375/2674/9956/20396. Repack compared SQLite EXCEPT in both directions for cities/city_names/country_names before publication. An independent generic full import also produced byte-for-byte equal sorted JSON rows for these tables. See codex-artifacts/stage_20/implementation-report.md and the semantic comparison script.

Installation validates a separate SHA-named file. Existing verified releases/live views are not overwritten, and DataStore/TOP10/height cache are not migrated or cleared. No session restoration was added. A new application owner reads the new asset, while an already-open old reader retains its original file until close.

For local rollback during this review, the original pair is preserved in build/stage_20/baseline. SQLite has SHA80f6c0b8ffce37c3419c85979d165d4477e55438b92bbdbfeb364202a9a3fbb9. Its original manifest was recovered and SHA-checked from the accepted stage19 QA APK. Keep these build artifacts before cleaning build directories. Restore both files together, rebuild and reinstall with `-r`; never uninstall/clear application data for a catalog rollback. The new readers explicitly support the old RU envelope. Pinned expected version/SHA assertions must then be deliberately changed to the selected package.

```powershell
# Optional rollback only; not executed as part of activation:
Copy-Item build/stage_20/baseline/cities-ru.sqlite app/src/main/assets/catalog/cities-ru.sqlite
Copy-Item build/stage_20/baseline/catalog-manifest.json app/src/main/assets/catalog/catalog-manifest.json
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleRelease --max-workers=2
```

No source-policy changes, city/country name corrections or difficulty rebalancing are part of this release. Existing GeoNames coverage limitations remain.
