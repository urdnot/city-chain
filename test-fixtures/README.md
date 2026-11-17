# Test-only synthetic catalog

`catalog/synthetic-mixed.sqlite` and its manifest are produced by `MultilanguageCatalogTest.unionAndIndependentNamesCountriesAndMetadata` in catalog-tool. That test exports fresh files to `catalog-tool/build/test-fixtures/catalog`; copy them here together when deliberately regenerating the fixture. The manifest file field retains the production envelope's allowed `cities-ru.sqlite`; these fixture asset filenames are test-specific.

The same bytes exercise Android, console and standalone benchmark readers. The artificial second profile uses q/x/z, with a deliberate Qzzq → москва key collision across languages. It is not an implementation of English. City 2 is shared, city 3 has no RU name. Countries have two translations. Profiles are compiled only into test source sets; catalog assets are included only in AndroidTest assets. Nothing in this directory enables another production language.

Regenerate with `:catalog-tool:test --tests '*MultilanguageCatalogTest.unionAndIndependentNamesCountriesAndMetadata'`. Compare all three reader tests after replacing both files. Provenance paths and package SHA may change on regeneration; semantic expectations are explicit in the tests.
