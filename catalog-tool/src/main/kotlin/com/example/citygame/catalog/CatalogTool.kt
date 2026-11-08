package com.example.citygame.catalog

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.sql.Connection

class CatalogTool {
    fun build(cities: Path, names: Path, centers: Path, model: Path, overrides: Path?, version: String, output: Path,
        beforeReport: (Path, Connection) -> Unit = { _, _ -> }): Path {
        val snapshot = ModelSnapshot.load(model, centers)
        requireVersion(version)
        val report = QualityReport("build")
        return publish(output) { directory ->
            try {
                val imported = Importer(report).load(cities, names, overrides)
                val metadata = baseMetadata(version, snapshot) + imported.hashes + mapOf(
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
                    CatalogDatabase.validate(connection)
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
        requireVersion(version)
        val source = input.toRealPath()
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
                    val metadata = copiedMetadata + baseMetadata(version, snapshot) + ("parent_catalog_version" to copiedMetadata.getValue("catalog_version"))
                    CatalogDatabase.recalculate(connection, snapshot.model, metadata, afterUpdate)
                    CatalogDatabase.validate(connection)
                    report.write(directory, connection, metadata)
                }
                writeSnapshots(directory, snapshot)
            }
        }
    }

    fun validate(input: Path): Map<String, String> = CatalogDatabase.connect(input, true).use(CatalogDatabase::validate)

    private fun baseMetadata(version: String, snapshot: ModelSnapshot) = mapOf(
        "schema_version" to SCHEMA_VERSION, "catalog_version" to version, "generator_version" to GENERATOR_VERSION,
        "normalization_version" to LANGUAGE_VERSION, "letter_rules_version" to LANGUAGE_VERSION,
        "algorithm_version" to ALGORITHM_VERSION, "model_sha256" to digestHex(snapshot.modelBytes), "centers_sha256" to digestHex(snapshot.centerBytes),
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
