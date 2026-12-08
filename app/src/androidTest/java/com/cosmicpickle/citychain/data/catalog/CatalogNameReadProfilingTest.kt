package com.cosmicpickle.citychain.data.catalog

import android.database.AbstractWindowedCursor
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Isolated SQL diagnostic: does not change the application query or installed catalog. */
class CatalogNameReadProfilingTest {
    @Test fun compareEnglishCursorPlans() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("name-read-profile-", ".sqlite", context.cacheDir)
        try {
            context.assets.open("catalog/cities-ru.sqlite").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            SQLiteDatabase.openDatabase(file.path, null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                var reference: Map<Long, Long>? = null
                // Reverse the order on the second pass to expose warm-cache bias.
                for ((pass, variants) in listOf(listOf(false, true), listOf(true, false)).withIndex()) {
                    for (keyOrder in variants) {
                        val sql = "SELECT * FROM city_names WHERE language=? ORDER BY ${if (keyOrder) "normalizedKey" else "nameId"}"
                        val plan = JSONArray()
                        val planLines = ArrayList<String>()
                        db.rawQuery("EXPLAIN QUERY PLAN $sql", arrayOf("en")).use { cursor ->
                            while (cursor.moveToNext()) {
                                val line = cursor.getString(3)
                                plan.put(line)
                                planLines.add(line)
                            }
                        }
                        if (keyOrder) assertFalse("Unexpected ORDER BY sort: $planLines", planLines.any {
                            it.contains("TEMP B-TREE", ignoreCase = true) && it.contains("ORDER BY", ignoreCase = true)
                        })
                        val start = System.nanoTime()
                        val cursor = db.rawQuery(sql, arrayOf("en"))
                        val queryNs = System.nanoTime() - start
                        var moveNs = 0L
                        var rows = 0
                        val content = HashMap<Long, Long>()
                        var windowStart = -1
                        val windows = JSONArray()
                        cursor.use {
                            while (true) {
                                val moveStart = System.nanoTime()
                                val hasRow = cursor.moveToNext()
                                val elapsed = System.nanoTime() - moveStart
                                moveNs += elapsed
                                if (!hasRow) break
                                val window = (cursor as AbstractWindowedCursor).window
                                if (window.startPosition != windowStart) {
                                    windowStart = window.startPosition
                                    windows.put(JSONObject().put("row", rows).put("move_ns", elapsed))
                                }
                                // Timings include field reads, per-row hashes and map construction for BOTH variants.
                                // Keying by nameId makes the comparison independent of SQL row order.
                                var fingerprint = 1L
                                for (column in 0 until cursor.columnCount) {
                                    fingerprint = fingerprint * 31 + (cursor.getString(column)?.hashCode() ?: 0)
                                }
                                assertNull(content.put(cursor.getLong(0), fingerprint))
                                rows++
                            }
                        }
                        val totalNs = System.nanoTime() - start
                        assertEquals(97199, rows)
                        if (reference == null) reference = content else assertEquals(reference, content)
                        Log.i("NameSqlProbe", JSONObject().put("pass", pass + 1)
                            .put("variant", if (keyOrder) "normalized_key" else "original")
                            .put("rows", rows).put("content_map_hash", content.hashCode())
                            .put("query_ns", queryNs).put("move_ns", moveNs).put("total_ns", totalNs)
                            .put("query_plan", plan).put("windows", windows).toString())
                    }
                }
            }
        } finally { file.delete() }
    }
}
