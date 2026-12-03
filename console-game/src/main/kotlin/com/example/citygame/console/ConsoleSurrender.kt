package com.example.citygame.console

import com.example.citygame.domain.ai.AISurrenderPolicy
import com.example.citygame.domain.ai.SurrenderThresholds
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

internal val consoleSurrender by lazy {
    val document = requireNotNull(AISurrenderPolicy::class.java.getResourceAsStream("/game_rules.xml")).use {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
    }
    val nodes = document.getElementsByTagName("integer")
    val values = (0 until nodes.length).map { nodes.item(it) as Element }
        .associate { it.getAttribute("name") to it.textContent.trim().toInt() }
    fun pair(mode: String) = SurrenderThresholds(
        values.getValue("victory_${mode}_score").toLong(),
        values.getValue("victory_${mode}_moves"),
    )
    AISurrenderPolicy(pair("easy"), pair("medium"), pair("hard"))
}
