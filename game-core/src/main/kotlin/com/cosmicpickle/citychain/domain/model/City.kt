package com.cosmicpickle.citychain.domain.model

import java.util.Collections

class CityNames(val canonicalName: String, aliases: List<String> = emptyList()) {
    val aliases: List<String> = Collections.unmodifiableList(ArrayList(aliases))

    init {
        require(canonicalName.isNotBlank()) { "canonicalName must not be blank" }
        require(this.aliases.all { it.isNotBlank() }) { "aliases must not contain blank names" }
    }

    override fun equals(other: Any?): Boolean =
        other is CityNames && canonicalName == other.canonicalName && aliases == other.aliases

    override fun hashCode(): Int = 31 * canonicalName.hashCode() + aliases.hashCode()
}

data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude.isFinite() && latitude in -90.0..90.0) { "latitude must be finite and within [-90,90]" }
        require(longitude.isFinite() && longitude in -180.0..180.0) { "longitude must be finite and within [-180,180]" }
    }
}

class City(
    val id: String,
    names: Map<GameLanguage, CityNames>,
    val countryCode: String? = null,
    val region: String? = null,
    val population: Long? = null,
    val location: GeoPoint? = null,
    countryNames: Map<String, String> = emptyMap(),
    val featureCode: String? = null,
) {
    val names: Map<GameLanguage, CityNames> = Collections.unmodifiableMap(LinkedHashMap(names))
    /** Optional presentation metadata; it does not participate in move selection or scoring. */
    val countryNames: Map<String, String> = Collections.unmodifiableMap(LinkedHashMap(countryNames))

    init {
        require(id.isNotBlank()) { "city id must not be blank" }
        require(this.names.isNotEmpty()) { "city must have at least one localized name" }
        require(population == null || population >= 0) { "population must not be negative" }
        require(this.countryNames.all { (language, name) -> language.isNotBlank() && name.isNotBlank() }) {
            "country translations must have nonblank language codes and names"
        }
    }

    override fun equals(other: Any?): Boolean = other is City &&
        id == other.id && names == other.names && countryCode == other.countryCode &&
        region == other.region && population == other.population && location == other.location &&
        countryNames == other.countryNames && featureCode == other.featureCode

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + names.hashCode()
        result = 31 * result + (countryCode?.hashCode() ?: 0)
        result = 31 * result + (region?.hashCode() ?: 0)
        result = 31 * result + (population?.hashCode() ?: 0)
        result = 31 * result + (location?.hashCode() ?: 0)
        result = 31 * result + countryNames.hashCode()
        return 31 * result + (featureCode?.hashCode() ?: 0)
    }
}
