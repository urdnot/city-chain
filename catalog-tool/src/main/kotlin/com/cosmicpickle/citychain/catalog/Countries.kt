package com.cosmicpickle.citychain.catalog

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.text.Normalizer
import java.time.LocalDate
import java.time.YearMonth

const val COUNTRY_POLICY = "country-names-v1"
const val COUNTRY_DDL = "CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))"
val COUNTRY_METADATA = listOf("country_import_policy_version", "source_country_info", "source_country_info_sha256",
    "country_names_source_sha256", "country_names_as_of")

data class CountryCandidate(val id: Long, val geoId: Long, val raw: String, val name: String,
    val flags: List<String>, val from: String, val to: String, val rejection: String?)
data class CountrySelection(val codes: Set<String>, val mapping: Map<String, Long>,
    val candidates: List<CountryCandidate>, val selected: Map<String, CountryCandidate>, val metadata: Map<String, String>, val language: String = "ru") {
    fun write(connection: Connection, directory: Path) {
        connection.prepareStatement("DELETE FROM country_names WHERE languageCode=?").use { it.setString(1,language); it.executeUpdate() }
        connection.prepareStatement("INSERT INTO country_names VALUES (?,?,?)").use { s ->
            selected.toSortedMap().forEach { (code, n) -> s.setString(1,code); s.setString(2,language); s.setString(3,n.name); s.addBatch() }; s.executeBatch()
        }
        fun tsv(file: String, header: List<String>, rows: List<List<String>>) {
            Files.newBufferedWriter(directory.resolve(file), Charsets.UTF_8).use { w ->
                w.appendLine(header.joinToString("\t"))
                rows.forEach { row -> w.appendLine(row.joinToString("\t") { it.replace("\t","\\t").replace("\r","\\r").replace("\n","\\n").replace("\u0000","\\0") }) }
            }
        }
        tsv("country-names-coverage.tsv", listOf("countryCode","geonameid","status","alternateNameId","name"), codes.sorted().map { code ->
            val n=selected[code]
            listOf(code,mapping[code]?.toString().orEmpty(), if(n!=null) "selected" else if(code !in mapping) "no_country_mapping" else "no_eligible_${language}_name",n?.id?.toString().orEmpty(),n?.name.orEmpty())
        })
        tsv("country-name-candidates.tsv", listOf("countryCode","geonameid","alternateNameId","rawName","name","preferred","short","colloquial","historic","from","to","decision"),
            codes.sorted().flatMap { code -> candidates.filter { it.geoId==mapping[code] }.sortedBy { it.id }.map { n ->
                listOf(code,n.geoId.toString(),n.id.toString(),n.raw,n.name)+n.flags+listOf(n.from,n.to,
                    n.rejection ?: if(selected[code]?.id==n.id) "selected" else "lower_priority")
            } })
    }
}

/** Small country mapping/candidate set only; never retains the full alternateNames dump. */
class CountryImport(private val info: Path, private val asOf: LocalDate, private val language: String = "ru") {
    private val mapping = sortedMapOf<String,Long>()
    private val candidates = mutableListOf<CountryCandidate>()
    private val ids = hashSetOf<Long>()
    private val infoHash = readSource(info) { line,f ->
        if (f.all { it.isEmpty() } || f[0].startsWith('#')) return@readSource
        require(f.size==19 && f[0].matches(Regex("[A-Z]{2}"))) { "Invalid countryInfo row $line" }
        val id = f[16].toLongOrNull()?.takeIf { it>0 } ?: error("Invalid country geonameid at $line")
        require(mapping.putIfAbsent(f[0],id)==null) { "Duplicate countryCode ${f[0]} at $line" }
    }
    private val geoIds = mapping.values.toSet()

    fun accept(line: Long, f: List<String>) {
        require(f.size==10) { "Invalid alternateNames structure at $line" }
        val geo = f[1].toLongOrNull()
        if (geo !in geoIds || f[2]!=language) return
        val id=f[0].toLongOrNull()?.takeIf { it>0 } ?: error("Invalid country alternateNameId at $line")
        require(ids.add(id)) { "Duplicate country alternateNameId $id" }
        val text=Normalizer.normalize(f[3].trim(),Normalizer.Form.NFC)
        val rejection=when {
            f.subList(4,8).any { it !in setOf("","0","1") } -> "invalid_flags"
            f[7]=="1" -> "historic"
            text.isEmpty() || f[3].any { Character.isISOControl(it) } -> "invalid_name"
            else -> try {
                val from=boundary(f[8],false); val to=boundary(f[9],true)
                when { from!=null && to!=null && from>to -> "invalid_period"
                    from!=null && asOf<from || to!=null && asOf>to -> "outside_period"
                    else -> null }
            } catch (_: IllegalArgumentException) { "invalid_period" }
              catch (_: java.time.DateTimeException) { "invalid_period" }
        }
        candidates.add(CountryCandidate(id,geo!!,f[3],text,f.subList(4,8).toList(),f[8],f[9],rejection))
    }

    fun finish(codes: Set<String>, namesHash: String): CountrySelection {
        val comparator=compareByDescending<CountryCandidate> { it.flags[0]=="1" }
            .thenByDescending { it.flags[1]=="1" }.thenBy { it.flags[2]=="1" }.thenBy { it.id }
        val winners=candidates.filter { it.rejection==null }.groupBy { it.geoId }.mapValues { it.value.minWith(comparator) }
        return CountrySelection(codes.toSortedSet(),mapping.toMap(),candidates.toList(),
            codes.sorted().mapNotNull { code -> winners[mapping[code]]?.let { code to it } }.toMap(),
            mapOf("country_import_policy_version" to COUNTRY_POLICY,"source_country_info" to info.toString(),
                "source_country_info_sha256" to infoHash,"country_names_source_sha256" to namesHash,"country_names_as_of" to asOf.toString()), language)
    }

    companion object {
        /** Inclusive partial periods: from year/month starts there, to year/month ends there. */
        fun boundary(value: String, end: Boolean): LocalDate? = when {
            value.isEmpty() -> null
            value.matches(Regex("[0-9]{4}")) -> value.toInt().let { require(it>0); LocalDate.of(it,if(end)12 else 1,if(end)31 else 1) }
            value.matches(Regex("[0-9]{4}-[0-9]{2}")) -> YearMonth.parse(value).let { require(it.year>0); if(end)it.atEndOfMonth() else it.atDay(1) }
            value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) -> LocalDate.parse(value).also { require(it.year>0) }
            else -> throw IllegalArgumentException("Unsupported date $value")
        }
    }
}

fun countryCodes(c: Connection): Set<String> = c.createStatement().use { s -> s.executeQuery("SELECT DISTINCT countryCode FROM cities ORDER BY countryCode").use { r -> buildSet { while(r.next()) add(r.getString(1)) } } }
fun validateCountries(c: Connection, metadata: Map<String,String>, languages: Set<String> = setOf("ru")) {
    require(COUNTRY_METADATA.all { !metadata[it].isNullOrBlank() } && metadata["country_import_policy_version"]==COUNTRY_POLICY) { "Missing/unsupported country provenance" }
    LocalDate.parse(metadata.getValue("country_names_as_of"))
    for(key in listOf("source_country_info_sha256","country_names_source_sha256")) require(metadata.getValue(key).matches(Regex("[0-9a-f]{64}")))
    val codes=countryCodes(c)
    c.createStatement().use { s -> s.executeQuery("SELECT * FROM country_names").use { r -> while(r.next()) {
        val name=r.getString("name")
        require(r.getString("countryCode") in codes && r.getString("languageCode") in languages && name.isNotBlank() && !name.any { Character.isISOControl(it) }) { "Invalid country translation" }
    } } }
}
