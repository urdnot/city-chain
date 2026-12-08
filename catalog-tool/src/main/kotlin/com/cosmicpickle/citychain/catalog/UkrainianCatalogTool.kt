package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineCatalogLanguages

import com.cosmicpickle.citychain.domain.catalog.CatalogLanguages
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.model.GameLanguage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/** Publishes a third view without rebuilding or updating any existing language rows. */
class UkrainianCatalogTool(private val exclusionsPath: Path = CityExclusions.defaultPath) {
    fun add(input: Path, cities: Path, names: Path, countries: Path, translations: Path,
        snapshot: ModelSnapshot, version: String, output: Path, asOf: LocalDate = LocalDate.parse("2026-11-12"), overrides: Path? = null): Path {
        val source = input.toRealPath()
        val sourceHash = fileHash(source)
        val destination = output.toAbsolutePath().normalize()
        require(version.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*")) && !Files.exists(destination)) { "Invalid version/existing output" }
        require(snapshot.model.centers.all { it.language=="uk" } && snapshot.model.centers.size==1) { "UK requires one center" }
        Files.createDirectories(destination.parent)
        val work = Files.createTempDirectory(destination.parent,".${destination.fileName}.incomplete-")
        CatalogDatabase.connect(source,true).use { baseline ->
            val previous = CatalogDatabase.validate(baseline)
            val exclusions = CityExclusions.load(exclusionsPath)
            exclusions.checkBaseline(baseline, previous)
            val descriptors = OfflineCatalogLanguages.read(previous)
            require(descriptors.any { it.language==GameLanguage.Russian } && descriptors.none { it.language==GameLanguage.Ukrainian })
            require(version!=previous["catalog_version"])
            val imported = UkrainianImporter(asOf).load(baseline,cities,names,countries,translations,overrides,exclusions)
            val language = GameLanguageProfiles.ukrainian
            val descriptor = mapOf("letter_rules_version" to language.rulesVersion,"normalization_version" to language.normalizationVersion,
                "import_policy_version" to UK_IMPORT_POLICY_VERSION,"algorithm_version" to snapshot.model.algorithmVersion,
                "model_config" to strictUtf8(snapshot.modelBytes),"centers_config" to strictUtf8(snapshot.centerBytes),
                "model_sha256" to digestHex(snapshot.modelBytes),"centers_sha256" to digestHex(snapshot.centerBytes),
                "source_overrides_sha256" to "none") + imported.countries.metadata + imported.provenance + mapOf(
                "source_baseline_sha256" to sourceHash,"source_baseline_version" to previous.getValue("catalog_version"))
            val ukDatabase = work.resolve("uk-view.sqlite")
            CatalogDatabase.connect(ukDatabase).use { uk ->
                CatalogDatabase.create(uk)
                CatalogDatabase.write(uk,imported.imported,snapshot.model,emptyMap(),mapOf("uk" to snapshot.model))
                imported.countries.write(uk,work)
            }
            val target = work.resolve(CatalogTool.DB_NAME)
            baseline.prepareStatement("VACUUM INTO ?").use { it.setString(1,target.toString()); it.execute() }
            CatalogDatabase.connect(target).use { result ->
                fun attach(path: Path,alias: String) = result.prepareStatement("ATTACH DATABASE ? AS $alias").use { it.setString(1,path.toUri().toString()+"?mode=ro");it.execute() }
                attach(ukDatabase,"ukview"); attach(source,"baseline")
                CatalogDatabase.transaction(result) {
                    result.createStatement().use { s ->
                        s.executeUpdate("INSERT INTO main.city_names SELECT * FROM ukview.city_names")
                        s.executeUpdate("INSERT INTO main.country_names SELECT * FROM ukview.country_names")
                    }
                    val metadata = CatalogLanguages.declare(previous + mapOf("catalog_version" to version,"generator_version" to "catalog-tool-uk-v1",
                        "parent_catalog_version" to previous.getValue("catalog_version"),"source_catalog_sha256" to sourceHash) +
                        descriptor.mapKeys { "language.uk.${it.key}" },
                        descriptors.associate { it.language to it.metadata } + (GameLanguage.Ukrainian to descriptor))
                    CatalogDatabase.putMetadata(result,metadata)
                }
                // Bidirectional comparisons include every column, not only counts.
                for((table,condition) in listOf("cities" to "1=1","city_names" to "language!='uk'","country_names" to "languageCode!='uk'")) {
                    val originalCondition = if(table=="cities") "1=1" else condition
                    for((left,right) in listOf("main" to "baseline","baseline" to "main")) {
                        require(CatalogDatabase.count(result,"SELECT COUNT(*) FROM (SELECT * FROM $left.$table WHERE $originalCondition EXCEPT SELECT * FROM $right.$table WHERE $condition)")==0L) { "Preservation failed: $table" }
                    }
                }
                require(CatalogDatabase.count(result,"SELECT COUNT(*) FROM city_names WHERE language='uk' AND cityId NOT IN (SELECT cityId FROM baseline.city_names WHERE language='ru')")==0L)
                result.createStatement().use { it.execute("DETACH DATABASE ukview");it.execute("DETACH DATABASE baseline") }
                exclusions.verifyAndReport(result, work)
                CatalogPackage.finish(result,work)
                val finished = CatalogDatabase.validate(result)
                for(code in descriptors.map { it.language.code }) require(finished.filterKeys { it.startsWith("language.$code.") }==previous.filterKeys { it.startsWith("language.$code.") }) { "Changed $code metadata" }
                val summary = mapOf("baseline_sha256" to sourceHash,"inputs" to imported.provenance,
                    "counts" to CatalogPackage.languageCounts(result,"uk"),"difficulty" to (1..3).associate { level -> level.toString() to CatalogDatabase.count(result,"SELECT COUNT(*) FROM city_names WHERE language='uk' AND isCanonical=1 AND difficulty=$level") },
                    "ru_en_preserved" to true,"priority" to imported.coverage.filter { it[1] in setOf("PPLC","PPLA") }.groupingBy { it.last() }.eachCount())
                Files.writeString(work.resolve("uk-import-summary.json"),json(summary)+"\n")
            }
            Files.delete(ukDatabase)
            writeUkrainianTsv(work.resolve("uk-name-decisions.tsv"),listOf("cityId","source","sourceId","displayName","normalizedKey","decision"),imported.decisions)
            writeUkrainianTsv(work.resolve("uk-city-coverage.tsv"),listOf("cityId","featureCode","population","hasRawUk","source","names","decision"),imported.coverage)
            require(fileHash(source)==sourceHash) { "Baseline changed during import" }
            require(overrides==null || fileHash(overrides)==imported.provenance.getValue("source_overrides_sha256")) { "UK overrides changed during import" }
            require(fileHash(cities)==imported.provenance.getValue("source_cities_sha256") && fileHash(names)==imported.provenance.getValue("source_names_sha256") &&
                fileHash(translations)==imported.provenance.getValue("source_translations_sha256") && fileHash(countries)==imported.countries.metadata.getValue("source_country_info_sha256")) { "Source changed during import" }
        }
        Files.move(work,destination,StandardCopyOption.ATOMIC_MOVE)
        return destination.resolve(CatalogTool.DB_NAME)
    }
}
