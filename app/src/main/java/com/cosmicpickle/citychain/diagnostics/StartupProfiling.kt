package com.cosmicpickle.citychain.diagnostics

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import com.cosmicpickle.citychain.BuildConfig
import org.json.JSONObject
import java.io.Closeable

/** Opt-in diagnostics only: enable with -PprofileSessionStart=true. No per-row logging. */
internal object StartupProfiling {
    val enabled get() = BuildConfig.PROFILE_SESSION_START
    @Volatile private var run = 0L
    fun begin(language: String) {
        if (!enabled) return
        run++
        mark("start_requested", language)
    }
    fun mark(phase: String, detail: String = "") {
        if (!enabled) return
        Log.i("CityStartupProfile", JSONObject().put("run",run).put("phase",phase)
            .put("detail",detail).put("at_ns",SystemClock.elapsedRealtimeNanos()).toString())
    }
    fun <T> measure(phase: String, detail: String = "", block: () -> T): T {
        if (!enabled) return block()
        val wall = SystemClock.elapsedRealtimeNanos()
        val cpu = Debug.threadCpuTimeNanos()
        try { return block() } finally {
            Log.i("CityStartupProfile", JSONObject().put("run",run).put("phase",phase).put("detail",detail)
                .put("at_ns",SystemClock.elapsedRealtimeNanos())
                .put("wall_ns",SystemClock.elapsedRealtimeNanos()-wall)
                .put("cpu_ns",Debug.threadCpuTimeNanos()-cpu).toString())
        }
    }
}

internal fun <T : Closeable, R> T.profiledUse(phase: String, detail: String = "", block: (T) -> R): R =
    StartupProfiling.measure(phase, detail) { use(block) }
