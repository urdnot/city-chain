package com.cosmicpickle.citychain.console

import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val input = System.console()?.reader() ?: System.`in`.reader(Charsets.UTF_8)
    val output = System.out.writer(Charsets.UTF_8).buffered()
    val error = System.err.writer(Charsets.UTF_8).buffered()
    val code = runApplication(args, output, error) { options ->
        val catalog = ConsoleCatalogLoader.load(options.database, options.language)
        ConsoleGame(catalog.newEngine(), catalog.playerLookup, catalog.config(options.difficulty), input, output).run()
    }
    output.flush(); error.flush()
    exitProcess(code)
}
