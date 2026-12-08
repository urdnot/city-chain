package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles
import com.cosmicpickle.citychain.catalog.compat.OfflineCatalogLanguages

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.sql.Connection
import java.time.LocalDate
import com.cosmicpickle.citychain.domain.catalog.CatalogLanguages
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.model.GameLanguage

class CatalogTool(private val exclusionsPath: Path = CityExclusions.defaultPath) {
    fun build(cities: Path, names: Path, centers: Path, model: Path, overrides: Path?, version: String, output: Path,
        countryInfo: Path, countryAsOf: LocalDate,
        beforeReport: (Path, Connection) -> Unit = { _, _ -> }): Path {
        val exclusions = CityExclusions.load(exclusionsPath)
        val snapshot = ModelSnapshot.load(model, centers)
        requireVersion(version)
        val report = QualityReport("build")
        return publish(output) { directory ->
            try {
                val countryImport=CountryImport(countryInfo,countryAsOf)
                val imported = Importer(report, OfflineLanguageProfiles.legacyRussian).load(cities, names, overrides,countryImport,exclusions = exclusions)
                val countries=countryImport.finish(imported.cities.map { it.country }.toSet(),imported.hashes.getValue("source_names_sha256"))
                val metadata = baseMetadata(version, snapshot) + exclusions.metadata + imported.hashes + countries.metadata + mapOf(
                    "import_policy_version" to IMPORT_POLICY_VERSION,
                    "source_cities" to "geo-names/cities5000.txt | https://download.geonames.org/export/dump/cities5000.zip",
                    "source_names" to "geo-names/alternateNamesV2.txt | https://download.geonames.org/export/dump/alternateNamesV2.zip",
                    "source_snapshot_date" to "unknown",
                    "license" to "CC BY 4.0 | https://creativecommons.org/licenses/by/4.0/",
                    "attribution" to "GeoNames | https://www.geonames.org/"
                )
                CatalogDatabase.connect(directory.resolve(DB_NAME)).use { connection ->
                    CatalogDatabase.create(connection)
                    CatalogDatabase.write(connection, imported, snapshot.model, metadata)
                    countries.write(connection,directory)
                    CatalogDatabase.validate(connection)
                    exclusions.verifyAndReport(connection, directory)
                    beforeReport(directory, connection)
                    report.write(directory, connection, metadata)
                }
                writeSnapshots(directory, snapshot)
                imported.overridesBytes?.let { Files.write(directory.resolve("name-overrides.tsv"), it) }
            } catch (failure: Exception) {
                try { report.priorityAudit.writePartial(directory) } catch (diagnosticFailure: Exception) { failure.addSuppressed(diagnosticFailure) }
                throw failure
            }
        }
    }

    fun recalculate(input: Path, centers: Path, model: Path, version: String, output: Path, afterUpdate: () -> Unit = {}): Path {
        val snapshot = ModelSnapshot.load(model, centers)
        val envelope = CatalogDatabase.connect(input,true).use(CatalogDatabase::metadata)
        if (envelope["format_version"] != null) {
            val descriptors=OfflineCatalogLanguages.read(envelope)
            require(descriptors.size == 1 && descriptors.single().language == GameLanguage.Russian) { "Mixed catalog requires explicit --languages and profiles" }
            return MultilanguageCatalogTool().recalculate(input,listOf(ImportLanguageProfile(GameLanguageProfiles.russian,snapshot,null,
                LocalDate.parse(descriptors.single().metadata.getValue("country_names_as_of")))),version,output,afterUpdate)
        }
        requireVersion(version)
        val source = input.toRealPath()
        val sourceHash = fileHash(source)
        val report = QualityReport("recalculate")
        return CatalogDatabase.connect(source, true).use { sourceConnection ->
            val previous = CatalogDatabase.validate(sourceConnection)
            require(version != previous["catalog_version"]) { "New catalog_version must differ from parent" }
            publish(output) { directory ->
                val target = directory.resolve(DB_NAME)
                require(source != target.toAbsolutePath().normalize()) { "Input and output must differ" }
                // VACUUM INTO creates a consistent independent snapshot, including an active WAL.
                sourceConnection.prepareStatement("VACUUM INTO ?").use { it.setString(1, target.toString()); it.execute() }
                CatalogDatabase.connect(target).use { connection ->
                    // Use provenance from the copied snapshot if a live source changed between reads.
                    val copiedMetadata = CatalogDatabase.validate(connection)
                    require(version != copiedMetadata["catalog_version"]) { "New catalog_version must differ from parent" }
                    require(fileHash(source) == sourceHash) { "Source catalog changed during copy" }
                    val metadata = copiedMetadata + baseMetadata(version, snapshot) + mapOf(
                        "schema_version" to copiedMetadata.getValue("schema_version"),
                        "parent_catalog_version" to copiedMetadata.getValue("catalog_version"), "source_catalog_sha256" to sourceHash)
                    CatalogDatabase.recalculate(connection, snapshot.model, metadata, afterUpdate)
                    CatalogDatabase.validate(connection)
                    report.write(directory, connection, metadata)
                }
                writeSnapshots(directory, snapshot)
            }
        }
    }

    fun validate(input: Path): Map<String, String> = CatalogDatabase.connect(input, true).use(CatalogDatabase::validate)

    fun enrichCountries(input: Path, info: Path, names: Path, asOf: LocalDate, version: String, output: Path): Path {
        requireVersion(version)
        val source=input.toRealPath()
        val inputHash=fileHash(source)
        return CatalogDatabase.connect(source,true).use { original ->
            val parent=CatalogDatabase.validate(original)
            require(version!=parent["catalog_version"]) { "New catalog_version must differ from parent" }
            publish(output) { directory ->
                val target=directory.resolve(DB_NAME)
                original.prepareStatement("VACUUM INTO ?").use { it.setString(1,target.toString()); it.execute() }
                CatalogDatabase.connect(target).use { c ->
                    val copied=CatalogDatabase.validate(c)
                    require(copied==parent && fileHash(source)==inputHash) { "Source catalog changed during copy" }
                    if(copied["schema_version"]=="1") c.createStatement().use { it.execute(COUNTRY_DDL) }
                    val importer=CountryImport(info,asOf)
                    val namesHash=readSource(names,importer::accept)
                    val countries=importer.finish(countryCodes(c),namesHash)
                    val rawMetadata=copied+countries.metadata+mapOf("schema_version" to SCHEMA_VERSION,"generator_version" to GENERATOR_VERSION,
                        "catalog_version" to version,"parent_catalog_version" to copied.getValue("catalog_version"),"source_catalog_sha256" to inputHash)
                    val metadata=if(copied["format_version"] == "3") {
                        val descriptor=OfflineCatalogLanguages.read(copied).single()
                        require(descriptor.language == GameLanguage.Russian) { "Legacy country command requires RU-only input" }
                        CatalogLanguages.declare(rawMetadata+("generator_version" to "catalog-tool-5"),mapOf(GameLanguage.Russian to descriptor.metadata+countries.metadata))
                    } else rawMetadata
                    CatalogDatabase.transaction(c) { countries.write(c,directory); CatalogDatabase.putMetadata(c,metadata) }
                    if(metadata["format_version"] == "3") CatalogPackage.finish(c,directory)
                    CatalogDatabase.validate(c)
                    // ATTACH uses a read-only URI, then compares SQLite values, not rounded JDBC text.
                    c.prepareStatement("ATTACH DATABASE ? AS original").use { it.setString(1,source.toUri().toString()+"?mode=ro"); it.execute() }
                    for(table in listOf("cities","city_names")) {
                        for((left,right) in listOf("main" to "original","original" to "main")) {
                            require(CatalogDatabase.count(c,"SELECT COUNT(*) FROM (SELECT * FROM $left.$table EXCEPT SELECT * FROM $right.$table)")==0L) { "Game data changed: $table" }
                        }
                    }
                    c.createStatement().use { it.execute("DETACH DATABASE original") }
                    QualityReport("enrich-countries").write(directory,c,metadata)
                    val snapshot=ModelSnapshot.fromBytes(metadata.getValue("model_config").toByteArray(Charsets.UTF_8),metadata.getValue("centers_config").toByteArray(Charsets.UTF_8),metadata.getValue("algorithm_version"))
                    writeSnapshots(directory,snapshot)
                }
                require(fileHash(source)==inputHash) { "Input changed during enrichment" }
            }
        }
    }

    private fun baseMetadata(version: String, snapshot: ModelSnapshot) = mapOf(
        "schema_version" to SCHEMA_VERSION, "catalog_version" to version, "generator_version" to GENERATOR_VERSION,
        "normalization_version" to LANGUAGE_VERSION, "letter_rules_version" to LANGUAGE_VERSION,
        "algorithm_version" to snapshot.model.algorithmVersion, "model_sha256" to digestHex(snapshot.modelBytes), "centers_sha256" to digestHex(snapshot.centerBytes),
        "model_config" to strictUtf8(snapshot.modelBytes), "centers_config" to strictUtf8(snapshot.centerBytes)
    )

    private fun writeSnapshots(directory: Path, snapshot: ModelSnapshot) {
        Files.write(directory.resolve("model.properties"), snapshot.modelBytes)
        Files.write(directory.resolve("cultural-centers.tsv"), snapshot.centerBytes)
        Files.writeString(directory.resolve("database.sha256"), fileHash(directory.resolve(DB_NAME)) + "  $DB_NAME\n")
    }

    private fun requireVersion(version: String) = require(version.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*"))) { "Invalid catalog_version" }

    private fun publish(output: Path, action: (Path) -> Unit): Path {
        val requested = output.toAbsolutePath().normalize()
        require(!Files.exists(requested)) { "Output already exists: $requested" }
        Files.createDirectories(requested.parent)
        val parent = requested.parent.toRealPath()
        val destination = parent.resolve(requested.fileName)
        require(!Files.exists(destination)) { "Output already exists: $destination" }
        val temporary = Files.createTempDirectory(parent, ".${requested.fileName}.incomplete-")
        // On failure retain the clearly marked working directory for diagnostics; never publish it.
        action(temporary)
        Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE)
        return destination.resolve(DB_NAME)
    }

    companion object { const val DB_NAME = "cities-ru.sqlite" }
}
