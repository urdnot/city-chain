package com.cosmicpickle.citychain.data.scores

import android.content.Context
import android.content.res.Resources
import com.cosmicpickle.citychain.R
import java.util.Collections
import androidx.room.Room
import java.io.File

/** One lazy owner per application process; never depends on a game or the city catalog. */
object HighScoresStorage {
    @Volatile private var repository: HighScoresRepository? = null

    fun get(context: Context): HighScoresRepository = repository ?: synchronized(this) {
        repository ?: context.applicationContext.let { app ->
            val starters = starters(app.resources)
            RoomHighScoresRepository(openDatabase(app, app.getDatabasePath("high_scores.sqlite")), starters)
        }.also { repository = it }
    }

    internal fun starters(resources: Resources) = starterRecords(
        resources.getStringArray(R.array.general_record_names),
        resources.getIntArray(R.array.general_record_scores),
    )

    internal fun starterRecords(names: Array<String>, scores: IntArray): List<HighScore> {
        require(names.size == TopTenPolicy.LIMIT && names.none { it.isBlank() }) {
            "general_record_names must contain ten nonblank names"
        }
        require(scores.size == TopTenPolicy.LIMIT && scores.all { it > 0 }) {
            "general_record_scores must contain ten positive scores"
        }
        return Collections.unmodifiableList(names.mapIndexed { i, name -> HighScore(name, scores[i].toLong()) })
    }

    /** Isolated files for tests. Close the returned database before reopening or deleting its file. */
    internal fun openDatabase(context: Context, file: File): HighScoresDatabase =
        Room.databaseBuilder(context.applicationContext, HighScoresDatabase::class.java, file.absolutePath)
            .addMigrations(HighScoresDatabase.migration1To2, HighScoresDatabase.migration2To3)
            .addCallback(HighScoresDatabase.constraints)
            .build()
}
