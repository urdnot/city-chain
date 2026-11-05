package com.example.citygame.domain.language

interface LastSymbolPolicy {
    fun lastSymbol(displayName: String): CitySymbolResult
}
