package com.cosmicpickle.citychain.data.scores

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

internal enum class ScoreBoard(val key: String) {
    General("general"), Personal("personal")
}

@Entity(tableName = "high_scores")
internal data class UserScoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playerName: String,
    val score: Long,
    @ColumnInfo(defaultValue = "'general'") val board: String = ScoreBoard.General.key,
) {
    fun asUserScore(): UserScore {
        check(HighScoreValidation.isSafeStoredName(playerName)) { "Invalid stored high score" }
        return UserScore(id, HighScore(playerName, score))
    }
}

@Dao
internal interface HighScoresDao {
    @Query("SELECT * FROM score_receipt WHERE slot = 1")
    suspend fun lastReceipt(): ScoreReceipt?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun record(receipt: ScoreReceipt)

    @Query("DELETE FROM high_scores")
    suspend fun clearBoards()

    @Query("SELECT * FROM high_scores WHERE board = :board ORDER BY score DESC, id ASC")
    suspend fun readAll(board: String = ScoreBoard.General.key): List<UserScoreEntity>

    @Query("SELECT * FROM high_scores WHERE board = :board ORDER BY score DESC, id ASC")
    fun observeAll(board: String): Flow<List<UserScoreEntity>>

    @Insert
    suspend fun insert(score: UserScoreEntity): Long

    @Query("DELETE FROM high_scores WHERE board = :board AND id NOT IN (:keepIds)")
    suspend fun prune(keepIds: List<Long>, board: String = ScoreBoard.General.key)
}

/** Only one party can finish at a time; the latest receipt survives pruning of score rows. */
@Entity(tableName = "score_receipt")
internal data class ScoreReceipt(@PrimaryKey val slot: Int = 1, val sessionId: String, val saved: Boolean)

@Database(entities = [UserScoreEntity::class, ScoreReceipt::class], version = 3, exportSchema = true)
internal abstract class HighScoresDatabase : RoomDatabase() {
    abstract fun scores(): HighScoresDao

    companion object {
        val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE score_receipt (slot INTEGER NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, saved INTEGER NOT NULL)")
            }
        }

        val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE high_scores ADD COLUMN board TEXT NOT NULL DEFAULT 'general'")
            }
        }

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
