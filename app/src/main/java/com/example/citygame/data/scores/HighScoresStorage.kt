package com.example.citygame.data.scores

import android.content.Context
import androidx.room.Room
import java.io.File

/** One lazy owner per application process; never depends on a game or the city catalog. */
object HighScoresStorage {
    @Volatile private var repository: HighScoresRepository? = null

    fun get(context: Context): HighScoresRepository = repository ?: synchronized(this) {
        repository ?: context.applicationContext.let { app ->
            RoomHighScoresRepository(openDatabase(app, app.getDatabasePath("high_scores.sqlite")))
        }.also { repository = it }
    }

    /** Isolated files for tests. Close the returned database before reopening or deleting its file. */
    internal fun openDatabase(context: Context, file: File): HighScoresDatabase =
        Room.databaseBuilder(context.applicationContext, HighScoresDatabase::class.java, file.absolutePath)
            .addMigrations(HighScoresDatabase.migration1To2)
            .addCallback(HighScoresDatabase.constraints)
            .build()
}
