package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles
import com.cosmicpickle.citychain.catalog.compat.OfflineCatalogLanguages

import com.cosmicpickle.citychain.domain.catalog.CatalogLanguages
import com.cosmicpickle.citychain.domain.language.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDate

data class ImportLanguageProfile(val game: GameLanguageProfile, val snapshot: ModelSnapshot,
    val overrides: Path?, val countryAsOf: LocalDate,
    val importPolicyVersion: String = importPolicy(game),
    val minPopulation: Long = 0, val supplementalNames: Path? = null) {
    init {
        require(minPopulation >= 0 && (game.language.code == "en" || minPopulation == 0L)) { "Invalid language minPopulation" }
        require(snapshot.model.centers.any { it.language == game.language.code }) { "Missing language centers" }
        // EN has its own admission/identity policy; existing profiles retain their original policy.
        require(importPolicyVersion == importPolicy(game)) { "Unsupported name import policy" }
        require(supplementalNames == null || importPolicyVersion == RU_IMPORT_POLICY_VERSION) { "Supplemental names require current RU policy" }
    }
}

class MultilanguageCatalogTool(private val profiles: GameLanguageRegistry = OfflineLanguageProfiles.registry,
    private val exclusionsPath: Path = CityExclusions.defaultPath) {
    private fun checkedInput(path: Path, exclusions: CityExclusions) = CatalogDatabase.connect(path, true).use { db ->
        CatalogDatabase.validate(db, profiles).also { exclusions.checkBaseline(db, it) }
    }

    /** Rebuild the RU view while retaining every EN value and its provenance. */
    fun replaceRussian(input: Path, russianInput: Path, version: String, output: Path): Path {
        val source=input.toRealPath();val russian=russianInput.toRealPath()
        val sourceHash=fileHash(source);val russianHash=fileHash(russian)
        val exclusions = CityExclusions.load(exclusionsPath)
        val previous = checkedInput(source, exclusions)
        val replacement = checkedInput(russian, exclusions)
        require(previous["format_version"]=="3" && replacement["format_version"]=="3")
        val old=OfflineCatalogLanguages.read(previous).associateBy { it.language.code }
        val fresh=OfflineCatalogLanguages.read(replacement)
        require(old.keys==setOf("ru","en") && fresh.size==1 && fresh.single().language.code=="ru")
        val descriptor=fresh.single()
        require(descriptor.rulesVersion==GameLanguageProfiles.RUSSIAN_VERSION && descriptor.normalizationVersion==GameLanguageProfiles.RUSSIAN_VERSION &&
            descriptor.metadata["import_policy_version"]==RU_IMPORT_POLICY_VERSION)
        require(version!=previous["catalog_version"] && version!=replacement["catalog_version"])
        val compatible=listOf("source_cities_sha256","source_names_sha256","source_country_info_sha256","country_names_source_sha256") +
            CatalogLanguages.fields.filter { it !in setOf("letter_rules_version","normalization_version","import_policy_version") }.map { "language.ru.$it" }
        compatible.forEach { key -> require(previous[key]==replacement[key]) { "RU replacement compatibility mismatch: $key" } }
        return publish(output,version) { directory ->
            val target=directory.resolve(CatalogTool.DB_NAME)
            CatalogDatabase.connect(source,true).use { c -> c.prepareStatement("VACUUM INTO ?").use { it.setString(1,target.toString());it.execute() } }
            CatalogDatabase.connect(target).use { c ->
                fun attach(path:Path,alias:String)=c.prepareStatement("ATTACH DATABASE ? AS $alias").use { it.setString(1,path.toUri().toString()+"?mode=ro");it.execute() }
                fun execute(sql:String)=c.createStatement().use { it.executeUpdate(sql) }
                attach(source,"baseline");attach(russian,"incoming")
                CatalogDatabase.transaction(c) {
                    require(CatalogDatabase.count(c,"SELECT COUNT(*) FROM (SELECT i.* FROM incoming.cities i JOIN main.cities b ON b.id=i.id EXCEPT SELECT b.* FROM main.cities b JOIN incoming.cities i ON i.id=b.id)")==0L) { "Conflicting city attributes" }
                    execute("DELETE FROM main.city_names WHERE language='ru'")
                    execute("DELETE FROM main.country_names WHERE languageCode='ru'")
                    execute("INSERT INTO main.cities SELECT * FROM incoming.cities WHERE id NOT IN (SELECT id FROM main.cities)")
                    execute("INSERT INTO main.city_names SELECT * FROM incoming.city_names")
                    execute("INSERT INTO main.country_names SELECT * FROM incoming.country_names")
                    execute("DELETE FROM main.cities WHERE id NOT IN (SELECT cityId FROM main.city_names)")
                    val primary=replacement.filterKeys { !it.startsWith("language.") && it !in setOf("languages","catalog_version","generator_version","parent_catalog_version","source_catalog_sha256") }
                    val metadata=CatalogLanguages.declare(previous+primary+replacement.filterKeys { it.startsWith("language.ru.") }+mapOf(
                        "catalog_version" to version,"generator_version" to "catalog-tool-5","parent_catalog_version" to previous.getValue("catalog_version"),
                        "source_catalog_sha256" to sourceHash,"replacement_ru_catalog_version" to replacement.getValue("catalog_version"),"replacement_ru_catalog_sha256" to russianHash),
                        old.values.associate { it.language to if(it.language.code=="ru") descriptor.metadata else it.metadata })
                    CatalogDatabase.putMetadata(c,metadata)
                    for(table in listOf("city_names","country_names","cities")) {
                        val where=when(table) { "city_names" -> "language='en'";"country_names" -> "languageCode='en'";else -> "id IN (SELECT cityId FROM baseline.city_names WHERE language='en')" }
                        for((left,right) in listOf("main" to "baseline","baseline" to "main"))
                            require(CatalogDatabase.count(c,"SELECT COUNT(*) FROM (SELECT * FROM $left.$table WHERE $where EXCEPT SELECT * FROM $right.$table WHERE $where)")==0L) { "Replacement changed EN $table" }
                    }
                }
                execute("DETACH DATABASE incoming");execute("DETACH DATABASE baseline")
                exclusions.verifyAndReport(c, directory)
                CatalogPackage.finish(c,directory);CatalogDatabase.validate(c,profiles)
                require(CatalogDatabase.metadata(c).filterKeys { it.startsWith("language.en.") }==previous.filterKeys { it.startsWith("language.en.") })
            }
            require(fileHash(source)==sourceHash && fileHash(russian)==russianHash) { "Input changed during RU replacement" }
        }
    }

    /** Replace only EN; the source identities and RU storage semantics are preserved. */
    fun replaceEnglish(input: Path, englishInput: Path, version: String, output: Path): Path {
        val source = input.toRealPath()
        val english = englishInput.toRealPath()
        val sourceHash = fileHash(source)
        val englishHash = fileHash(english)
        val exclusions = CityExclusions.load(exclusionsPath)
        val previous = checkedInput(source, exclusions)
        val replacement = checkedInput(english, exclusions)
        require(previous["format_version"] == "3" && replacement["format_version"] == "3")
        val oldLanguages = OfflineCatalogLanguages.read(previous).associateBy { it.language.code }
        val newLanguages = OfflineCatalogLanguages.read(replacement)
        require(oldLanguages.keys == setOf("ru", "en") && newLanguages.size == 1 && newLanguages.single().language.code == "en")
        val descriptor = newLanguages.single()
        require(descriptor.rulesVersion == GameLanguageProfiles.ENGLISH_VERSION && descriptor.normalizationVersion == GameLanguageProfiles.ENGLISH_VERSION)
        require(version != previous["catalog_version"] && version != replacement["catalog_version"])
        val compatibility = listOf("source_cities_sha256", "source_names_sha256") + previous.keys.filter {
            it.contains("sha256") && it.contains("countr")
        } + listOf("language.en.name_as_of", "language.en.min_population", "language.en.population_policy_version",
            "language.en.feature_policy_version", "language.en.allowed_feature_codes") + CatalogLanguages.fields.filter {
                it !in setOf("letter_rules_version", "normalization_version")
            }.map { "language.en.$it" }
        compatibility.forEach { key -> require(previous[key] == replacement[key]) { "EN replacement compatibility mismatch: $key" } }
        return publish(output, version) { directory ->
            val target = directory.resolve(CatalogTool.DB_NAME)
            CatalogDatabase.connect(source, true).use { c -> c.prepareStatement("VACUUM INTO ?").use {
                it.setString(1, target.toString()); it.execute()
            } }
            CatalogDatabase.connect(target).use { c ->
                fun attach(path: Path, alias: String) = c.prepareStatement("ATTACH DATABASE ? AS $alias").use {
                    it.setString(1, path.toUri().toString() + "?mode=ro"); it.execute()
                }
                attach(source, "baseline"); attach(english, "incoming")
                fun execute(sql: String) = c.createStatement().use { it.executeUpdate(sql) }
                CatalogDatabase.transaction(c) {
                    require(CatalogDatabase.count(c, "SELECT COUNT(*) FROM (SELECT i.* FROM incoming.cities i JOIN main.cities b ON b.id=i.id EXCEPT SELECT b.* FROM main.cities b JOIN incoming.cities i ON i.id=b.id)") == 0L) { "Conflicting city attributes" }
                    execute("DELETE FROM main.city_names WHERE language='en'")
                    execute("DELETE FROM main.country_names WHERE languageCode='en'")
                    execute("INSERT INTO main.cities SELECT * FROM incoming.cities WHERE id NOT IN (SELECT id FROM main.cities)")
                    execute("INSERT INTO main.city_names SELECT * FROM incoming.city_names")
                    execute("INSERT INTO main.country_names SELECT * FROM incoming.country_names")
                    execute("DELETE FROM main.cities WHERE id NOT IN (SELECT cityId FROM main.city_names)")
                    val languages = oldLanguages.values.associate { old -> old.language to
                        if (old.language.code == "en") descriptor.metadata else old.metadata }
                    val metadata = CatalogLanguages.declare(previous + mapOf("catalog_version" to version,
                        "generator_version" to "catalog-tool-5", "parent_catalog_version" to previous.getValue("catalog_version"),
                        "source_catalog_sha256" to sourceHash, "replacement_en_catalog_version" to replacement.getValue("catalog_version"),
                        "replacement_en_catalog_sha256" to englishHash), languages)
                    CatalogDatabase.putMetadata(c, metadata)
                    for (table in listOf("city_names", "country_names", "cities")) {
                        val where = when (table) {
                            "city_names" -> "language='ru'"
                            "country_names" -> "languageCode='ru'"
                            else -> "id IN (SELECT cityId FROM baseline.city_names WHERE language='ru')"
                        }
                        for ((left,right) in listOf("main" to "baseline", "baseline" to "main"))
                            require(CatalogDatabase.count(c,"SELECT COUNT(*) FROM (SELECT * FROM $left.$table WHERE $where EXCEPT SELECT * FROM $right.$table WHERE $where)") == 0L) { "Replacement changed RU $table" }
                    }
                }
                execute("DETACH DATABASE incoming"); execute("DETACH DATABASE baseline")
                exclusions.verifyAndReport(c, directory)
                CatalogPackage.finish(c, directory)
                CatalogDatabase.validate(c, profiles)
                require(CatalogDatabase.metadata(c).filterKeys { it.startsWith("language.ru.") } == previous.filterKeys { it.startsWith("language.ru.") })
            }
            require(fileHash(source) == sourceHash && fileHash(english) == englishHash) { "Input changed during replacement" }
        }
    }

    fun repack(input: Path, version: String, output: Path): Path {
        val source = input.toRealPath(); val hash = fileHash(source)
        return CatalogDatabase.connect(source,true).use { original ->
            val previous = CatalogDatabase.validate(original,profiles)
            val languages = OfflineCatalogLanguages.read(previous).associate { it.language to it.metadata }
            require(version != previous["catalog_version"])
            publish(output,version) { directory ->
                val target = directory.resolve(CatalogTool.DB_NAME)
                original.prepareStatement("VACUUM INTO ?").use { it.setString(1,target.toString()); it.execute() }
                CatalogDatabase.connect(target).use { c ->
                    require(CatalogDatabase.metadata(c) == previous && fileHash(source) == hash)
                    CatalogDatabase.putMetadata(c,CatalogLanguages.declare(previous + mapOf("catalog_version" to version,
                        "generator_version" to "catalog-tool-5", "parent_catalog_version" to previous.getValue("catalog_version"),
                        "source_catalog_sha256" to hash),languages))
                    CatalogPackage.finish(c,directory); CatalogDatabase.validate(c,profiles)
                    c.prepareStatement("ATTACH DATABASE ? AS original").use { it.setString(1,source.toUri().toString()+"?mode=ro"); it.execute() }
                    for(table in listOf("cities","city_names","country_names")) for((left,right) in listOf("main" to "original","original" to "main"))
                        require(CatalogDatabase.count(c,"SELECT COUNT(*) FROM (SELECT * FROM $left.$table EXCEPT SELECT * FROM $right.$table)") == 0L) { "Repack changed $table" }
                    c.createStatement().use { it.execute("DETACH DATABASE original") }
                }
                require(fileHash(source) == hash)
            }
        }
    }
    fun build(cities: Path, names: Path, countryInfo: Path, languages: List<ImportLanguageProfile>,
        version: String, output: Path): Path {
        val exclusions = CityExclusions.load(exclusionsPath)
        checkProfiles(languages)
        return publish(output, version) { directory ->
            val routed = languages.associate { it.game.language.code to directory.resolve("source-${it.game.language.code}.tsv") }
            val writers = routed.mapValues { Files.newBufferedWriter(it.value) }
            val sourceLines = routed.mapValues { mutableListOf<Long>() }
            val cityIds = hashSetOf<Long>()
            readSource(cities) { _, f -> f.firstOrNull()?.toLongOrNull()?.let(cityIds::add) }
            val namesHash = try {
                readSource(names) { line, fields ->
                    require(fields.size == 10) { "Invalid alternateNames structure at $line" }
                    for ((code, writer) in writers) if (fields[2] == code || code == "en" && fields[1].toLongOrNull() in cityIds) {
                        writer.appendLine(fields.joinToString("\t")); sourceLines.getValue(code).add(line)
                    }
                }
            } finally { writers.values.forEach { it.close() } }
            val reports = languages.associate { it.game.language.code to QualityReport("build", it.game.language.code) }
            val countryImports = languages.associate { it.game.language.code to CountryImport(countryInfo, it.countryAsOf, it.game.language.code) }
            try {
            val imported = languages.associate { p ->
                val code = p.game.language.code
                val reportDir = Files.createDirectory(directory.resolve(code))
                code to if (p.importPolicyVersion == EN_IMPORT_POLICY_VERSION) EnglishImporter(reports.getValue(code), p.game, p.countryAsOf, reportDir, p.minPopulation, p.snapshot.model)
                    .load(cities, routed.getValue(code), countryImports.getValue(code), names, sourceLines.getValue(code), exclusions)
                else Importer(reports.getValue(code), p.game, p.importPolicyVersion, reportDir)
                    .load(cities, routed.getValue(code), p.overrides, countryImports.getValue(code),names,sourceLines.getValue(code),p.supplementalNames,exclusions)
            }
            val union = imported.values.flatMap { it.cities }.associateBy { it.id }.values.sortedBy { it.id }
            val allNames = imported.values.flatMap { it.names }.sortedBy { it.id }
            require(allNames.map { it.id }.distinct().size == allNames.size) { "Duplicate cross-language nameId" }
            val countries = countryImports.mapValues { (code, collector) -> collector.finish(imported.getValue(code).cities.map { it.country }.toSet(), namesHash) }
            val descriptors = languages.associate { p ->
                p.game.language to languageMetadata(p) + countries.getValue(p.game.language.code).metadata
            }
            val primary = descriptors.values.first()
            val ruPolicy = languages.singleOrNull { it.importPolicyVersion == RU_IMPORT_POLICY_VERSION }?.let { p -> mapOf(
                "language.ru.feature_policy_version" to RU_FEATURE_POLICY_VERSION, "language.ru.allowed_feature_codes" to RU_ALLOWED_FEATURE_CODES,
                "language.ru.manual_names_policy_version" to RU_MANUAL_POLICY_VERSION,
                "language.ru.source_supplemental_names_sha256" to (p.supplementalNames?.let(::fileHash) ?: "none")) }.orEmpty()
            val metadata = CatalogLanguages.declare(primary + exclusions.metadata + imported.values.first().hashes + ruPolicy + mapOf(
                "source_names_sha256" to namesHash, "schema_version" to "3", "catalog_version" to version,
                "language.en.name_as_of" to languages.find { it.importPolicyVersion == EN_IMPORT_POLICY_VERSION }?.countryAsOf?.toString().orEmpty(),
                "generator_version" to "catalog-tool-5", "source_snapshot_date" to "unknown",
                "source_cities" to "geo-names/cities5000.txt | https://download.geonames.org/export/dump/cities5000.zip",
                "source_names" to "geo-names/alternateNamesV2.txt | https://download.geonames.org/export/dump/alternateNamesV2.zip",
                "license" to "CC BY 4.0 | https://creativecommons.org/licenses/by/4.0/",
                "attribution" to "GeoNames | https://www.geonames.org/") +
                if (languages.any { it.importPolicyVersion == EN_IMPORT_POLICY_VERSION }) mapOf(
                    "language.en.min_population" to languages.single { it.game.language.code == "en" }.minPopulation.toString(),
                    "language.en.population_policy_version" to EN_POPULATION_POLICY_VERSION,
                    "language.en.feature_policy_version" to EN_FEATURE_POLICY_VERSION,
                    "language.en.allowed_feature_codes" to EN_ALLOWED_FEATURE_CODES) else emptyMap(), descriptors)
            CatalogDatabase.connect(directory.resolve(CatalogTool.DB_NAME)).use { c ->
                CatalogDatabase.create(c)
                CatalogDatabase.write(c, ImportedCatalog(union, allNames, emptyMap(), null), languages.first().snapshot.model,
                    metadata, languages.associate { it.game.language.code to it.snapshot.model })
                languages.forEach { p ->
                    val code = p.game.language.code
                    val reportDir = directory.resolve(code)
                    countries.getValue(code).write(c, reportDir)
                    Files.write(reportDir.resolve("model.properties"), p.snapshot.modelBytes)
                    Files.write(reportDir.resolve("cultural-centers.tsv"), p.snapshot.centerBytes)
                    p.overrides?.let { Files.copy(it, reportDir.resolve("name-overrides.tsv")) }
                }
                exclusions.verifyAndReport(c, directory)
                CatalogPackage.finish(c, directory)
                CatalogDatabase.validate(c, profiles)
                languages.forEach { p -> reports.getValue(p.game.language.code).write(directory.resolve(p.game.language.code), c, CatalogDatabase.metadata(c)) }
            }
            routed.values.forEach(Files::delete)
            } catch (failure: Exception) {
                reports.forEach { (code,report) ->
                    try { report.priorityAudit.writePartial(Files.createDirectories(directory.resolve(code))) }
                    catch (diagnosticFailure: Exception) { failure.addSuppressed(diagnosticFailure) }
                }
                throw failure
            }
        }
    }

    fun recalculate(input: Path, languages: List<ImportLanguageProfile>, version: String, output: Path,
        afterUpdate: () -> Unit = {}): Path {
        checkProfiles(languages)
        val source = input.toRealPath(); val before = fileHash(source)
        return CatalogDatabase.connect(source, true).use { original ->
            val previous = CatalogDatabase.validate(original, profiles)
            val existing = OfflineCatalogLanguages.read(previous).associateBy { it.language }
            require(languages.all { it.game.language in existing }) { "Recalculation language missing from catalog" }
            if ((previous["language.en.min_population"]?.toLong() ?: 0L) > 0L) languages.filter { it.game.language.code == "en" }.forEach { p ->
                val old = existing.getValue(p.game.language).metadata
                require(old["model_sha256"] == digestHex(p.snapshot.modelBytes) && old["centers_sha256"] == digestHex(p.snapshot.centerBytes)) {
                    "EN population eligibility depends on ranking: model/centers changes require a full rebuild from sources"
                }
            }
            require(version != previous["catalog_version"])
            publish(output, version) { directory ->
                val target = directory.resolve(CatalogTool.DB_NAME)
                original.prepareStatement("VACUUM INTO ?").use { it.setString(1,target.toString()); it.execute() }
                CatalogDatabase.connect(target).use { c ->
                    require(CatalogDatabase.metadata(c) == previous && fileHash(source) == before)
                    CatalogDatabase.transaction(c) {
                        languages.forEach { p ->
                            val code = p.game.language.code
                            c.prepareStatement("SELECT DISTINCT c.* FROM cities c JOIN city_names n ON n.cityId=c.id WHERE n.language=?").use { s ->
                                s.setString(1,code)
                                s.executeQuery().use { rows ->
                                    c.prepareStatement("UPDATE city_names SET familiarityRank=?,difficulty=? WHERE cityId=? AND language=?").use { update ->
                                        while(rows.next()) {
                                            val ranking = p.snapshot.model.calculate(SourceCity(rows.getLong("id"),rows.getString("countryCode"),rows.getString("featureCode"),rows.getDouble("latitude"),rows.getDouble("longitude"),rows.getLong("population")),code)
                                            update.setDouble(1,ranking.rank); update.setInt(2,ranking.difficulty)
                                            update.setLong(3,rows.getLong("id")); update.setString(4,code); update.executeUpdate(); afterUpdate()
                                        }
                                    }
                                }
                            }
                        }
                        val descriptors = existing.mapValues { (language, descriptor) ->
                            languages.find { it.game.language == language }?.let { descriptor.metadata + languageMetadata(it).filterKeys { key ->
                                key in setOf("algorithm_version","model_config","centers_config","model_sha256","centers_sha256")
                            } } ?: descriptor.metadata
                        }
                        CatalogDatabase.putMetadata(c, CatalogLanguages.declare(previous + mapOf("catalog_version" to version,
                            "generator_version" to "catalog-tool-5", "parent_catalog_version" to previous.getValue("catalog_version"),
                            "source_catalog_sha256" to before), descriptors))
                    }
                    CatalogPackage.finish(c,directory); CatalogDatabase.validate(c,profiles)
                }
                require(fileHash(source) == before) { "Source catalog changed" }
            }
        }
    }

    private fun checkProfiles(languages: List<ImportLanguageProfile>) {
        require(languages.isNotEmpty() && languages.map { it.game.language }.distinct().size == languages.size)
        languages.forEach { profiles.require(it.game.language,it.game.rulesVersion,it.game.normalizationVersion) }
    }

    private fun languageMetadata(p: ImportLanguageProfile) = mapOf(
        "letter_rules_version" to p.game.rulesVersion, "normalization_version" to p.game.normalizationVersion,
        "import_policy_version" to p.importPolicyVersion, "algorithm_version" to p.snapshot.model.algorithmVersion,
        "model_config" to strictUtf8(p.snapshot.modelBytes), "centers_config" to strictUtf8(p.snapshot.centerBytes),
        "model_sha256" to digestHex(p.snapshot.modelBytes), "centers_sha256" to digestHex(p.snapshot.centerBytes),
        "source_overrides_sha256" to (p.overrides?.let(::fileHash) ?: "none"))

    private fun publish(output: Path, version: String, action: (Path) -> Unit): Path {
        require(version.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*")))
        val destination = output.toAbsolutePath().normalize()
        require(!Files.exists(destination)) { "Output already exists" }
        Files.createDirectories(destination.parent)
        val work = Files.createTempDirectory(destination.parent,".${destination.fileName}.incomplete-")
        action(work)
        Files.move(work,destination,StandardCopyOption.ATOMIC_MOVE)
        return destination.resolve(CatalogTool.DB_NAME)
    }
}
