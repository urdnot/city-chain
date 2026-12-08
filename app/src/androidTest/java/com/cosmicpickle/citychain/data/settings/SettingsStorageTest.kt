package com.cosmicpickle.citychain.data.settings

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class SettingsStorageTest {
    @Test fun productionOwnerUsesApplicationContextAndIsShared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wrapper = object : ContextWrapper(context) {
            override fun getFilesDir(): File = error("Activity-like wrapper must not own settings")
        }
        val first = SettingsStorage.get(wrapper)
        assertSame(first, SettingsStorage.get(context.applicationContext))
        assertSame(first, SettingsStorage.get(wrapper))
        // No read/write: this check does not modify the user's production preferences.
    }

    @Test fun independentOwnerReopensDurableSettingsWithoutGameOrCatalog() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val hashBefore = assetHash()
        val directory = File(context.cacheDir, "settings-${UUID.randomUUID()}")
        val file = File(directory, "datastore/last_game_settings.preferences_pb")
        val firstJob = SupervisorJob()
        try {
            val first = SettingsStorage.create(file, CoroutineScope(firstJob + Dispatchers.IO))
            assertEquals(LastGameSettings(), first.read())
            first.setDifficulty(Difficulty.Hard)
            first.setLanguage(GameLanguage.Russian)
            assertTrue(file.isFile)
            assertTrue(file.canonicalPath.startsWith(directory.canonicalPath + File.separator))
            firstJob.cancelAndJoin()

            val secondJob = SupervisorJob()
            try {
                val reopened = SettingsStorage.create(file, CoroutineScope(secondJob + Dispatchers.IO))
                assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.Russian), reopened.read())
                reopened.setDifficulty(Difficulty.Medium)
                assertEquals(LastGameSettings(Difficulty.Medium, GameLanguage.Russian), reopened.read())
            } finally { secondJob.cancelAndJoin() }
            assertArrayEquals(hashBefore, assetHash())
        } finally {
            firstJob.cancelAndJoin()
            // Only this test's unique directory, after every DataStore scope has stopped.
            directory.deleteRecursively()
        }
    }

    private fun assetHash(): ByteArray {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val digest = MessageDigest.getInstance("SHA-256")
        context.assets.open("catalog/cities-ru.sqlite").use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest()
    }
}
