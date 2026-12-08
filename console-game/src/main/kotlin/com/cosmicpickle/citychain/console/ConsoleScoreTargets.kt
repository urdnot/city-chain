package com.cosmicpickle.citychain.console

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

internal val consoleScoreTargets by lazy {
    val document = requireNotNull(ScoreTargets::class.java.getResourceAsStream("/game_rules.xml")).use {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
    }
    val nodes = document.getElementsByTagName("integer")
    val values = (0 until nodes.length).map { nodes.item(it) as Element }
        .associate { it.getAttribute("name") to it.textContent.trim().toInt() }
    fun target(mode: String) = values.getValue("victory_${mode}_score").toLong()
    ScoreTargets(target("easy"), target("medium"), target("hard"))
}
