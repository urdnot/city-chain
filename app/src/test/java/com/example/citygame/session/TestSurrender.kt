package com.example.citygame.session

import com.example.citygame.domain.ai.AISurrenderPolicy
import com.example.citygame.domain.ai.SurrenderThresholds

internal val testSurrender = AISurrenderPolicy(
    SurrenderThresholds(6600, 17),
    SurrenderThresholds(9900, 25),
    SurrenderThresholds(16500, 41),
)
