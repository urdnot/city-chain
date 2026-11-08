package com.example.citygame.data.scores

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "high_scores")
internal data class UserScoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playerName: String,
    val score: Long,
) {
    fun asUserScore() = UserScore(id, HighScore(playerName, score))
}

@Dao
internal interface HighScoresDao {
    @Query("SELECT * FROM high_scores ORDER BY score DESC, id ASC")
    suspend fun readAll(): List<UserScoreEntity>

    @Query("SELECT * FROM high_scores ORDER BY score DESC, id ASC")
    fun observeAll(): Flow<List<UserScoreEntity>>

    @Insert
    suspend fun insert(score: UserScoreEntity): Long

    @Query("DELETE FROM high_scores WHERE id NOT IN (:keepIds)")
    suspend fun prune(keepIds: List<Long>)
}

@Database(entities = [UserScoreEntity::class], version = 1, exportSchema = true)
internal abstract class HighScoresDatabase : RoomDatabase() {
    abstract fun scores(): HighScoresDao

    companion object {
        val constraints = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                for (operation in listOf("INSERT", "UPDATE")) {
                    db.execSQL("""CREATE TRIGGER high_scores_nonnegative_${operation.lowercase()}
                        BEFORE $operation ON high_scores WHEN NEW.score < 0
                        BEGIN SELECT RAISE(ABORT, 'Score must be nonnegative'); END""".trimIndent())
                }
            }
        }
    }
}
