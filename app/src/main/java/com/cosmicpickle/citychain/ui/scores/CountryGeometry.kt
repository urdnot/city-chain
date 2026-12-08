package com.cosmicpickle.citychain.ui.scores

import android.content.res.AssetManager
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class CountryShape(val code: String?, val path: Path)

/** Published paths are read-only. Only successful loads are cached, so failures can be retried. */
internal object CountryGeometry {
    private val lock = Mutex()
    private var cached: List<CountryShape>? = null

    suspend fun load(assets: AssetManager): List<CountryShape> = withContext(Dispatchers.IO) {
        lock.withLock {
            cached ?: assets.open("maps/countries.geojson").bufferedReader().use {
                parse(JSONObject(it.readText())).also { shapes -> cached = shapes }
            }
        }
    }

    internal fun parse(root: JSONObject): List<CountryShape> {
        require(root.getString("type") == "FeatureCollection")
        val features = root.getJSONArray("features")
        require(features.length() > 0)
        return List(features.length()) { i ->
            val feature = features.getJSONObject(i)
            val properties = feature.getJSONObject("properties")
            val code = if (properties.isNull("code")) null else properties.getString("code")
            val geometry = feature.getJSONObject("geometry")
            val polygons = geometry.getJSONArray("coordinates")
            require(geometry.getString("type") == "MultiPolygon" && polygons.length() > 0)
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                for (p in 0 until polygons.length()) {
                    val rings = polygons.getJSONArray(p)
                    require(rings.length() > 0)
                    for (r in 0 until rings.length()) addRing(rings.getJSONArray(r))
                }
            }
            CountryShape(code, path)
        }
    }

    private fun Path.addRing(ring: JSONArray) {
        require(ring.length() >= 4)
        for (i in 0 until ring.length()) {
            val point = ring.getJSONArray(i)
            val x = point.getDouble(0).toFloat() + 180f
            val y = 90f - point.getDouble(1).toFloat()
            require(x in 0f..360f && y in 0f..180f)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
