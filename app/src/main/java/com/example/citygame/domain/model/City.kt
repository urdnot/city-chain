package com.example.citygame.domain.model

data class City(
    val id: String,
    val name: String,
    val country: String? = null,
    val population: Int? = null
)
