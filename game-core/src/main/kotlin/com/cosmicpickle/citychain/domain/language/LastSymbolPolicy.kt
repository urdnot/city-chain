package com.cosmicpickle.citychain.domain.language

interface LastSymbolPolicy {
    fun lastSymbol(displayName: String): CitySymbolResult
}
