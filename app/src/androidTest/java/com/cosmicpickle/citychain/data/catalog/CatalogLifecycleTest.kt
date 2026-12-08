package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger

internal class TestCatalogSource(private val file: File, var info: CatalogManifest) : CatalogAssetSource {
    val opens = AtomicInteger()
    var beforeOpen: () -> Unit = {}
    var transform: (InputStream) -> InputStream = { it }
    override fun manifest() = info
    override fun open(): InputStream {
        opens.incrementAndGet(); beforeOpen()
        return transform(file.inputStream())
    }
}

internal fun withProvider(action: (AndroidCatalogProvider, TestCatalogSource, File) -> Unit) = SmallCatalog.withFile { file, manifest ->
    val directory = File(file.parentFile, "catalog-owner-${java.util.UUID.randomUUID()}")
    val source = TestCatalogSource(file, manifest)
    val provider = AndroidCatalogProvider(CatalogInstaller(directory, source))
    try { action(provider, source, directory) }
    finally {
        // Each test owns this unique cache directory; never touches the production catalog directory.
        directory.listFiles()?.forEach { it.delete() }
        directory.delete()
    }
}

class CatalogLifecycleTest {
    @Test fun v1CachedCopyDoesNotReplaceV2OrTouchOtherStorage() = SmallCatalog.withFile { file,manifest ->
        val dir=File(file.parentFile,"upgrade-${System.nanoTime()}").apply { mkdirs() }
        val old=File(dir,"old.sqlite"); file.copyTo(old)
        SQLiteDatabase.openDatabase(old.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            db.execSQL("DROP TABLE country_names")
            db.execSQL("UPDATE catalog_metadata SET value='1' WHERE key='schema_version'")
        }
        val oldHash=fileHash(old,null)
        val cached=File(dir,"cities-$oldHash.sqlite"); check(old.renameTo(cached))
        val settings=File(dir,"settings.preferences_pb").apply { writeText("settings-sentinel") }
        val scores=File(dir,"scores.sqlite").apply { writeText("records-sentinel") }
        try {
            val source=TestCatalogSource(file,manifest)
            val installed=CatalogInstaller(dir,source).install(null)
            installed.database.use { db ->
                assertNotEquals(cached,installed.file)
                assertEquals(oldHash,fileHash(cached,null))
                db.rawQuery("SELECT COUNT(*) FROM country_names",null).use { r -> assertTrue(r.moveToFirst()) }
                assertEquals("settings-sentinel",settings.readText()); assertEquals("records-sentinel",scores.readText())
            }
        } finally { check(dir.canonicalPath.startsWith(file.parentFile!!.canonicalPath+File.separator)); dir.deleteRecursively() }
    }
    @Test fun reviewedAssetRetainsLivePreviousFixture() = withProvider { provider, source, dir ->
        // Give the small fixture a distinct, internally consistent previous release identity.
        SmallCatalog.withFile { previousFile, previousManifest ->
            val legacyMetadata = previousManifest.metadata + ("catalog_version" to "previous-fixture")
            SQLiteDatabase.openDatabase(previousFile.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                legacyMetadata.forEach { (key,value) -> it.execSQL("UPDATE catalog_metadata SET value=? WHERE key=?",arrayOf(value,key)) }
            }
            source.info = previousManifest.copy(sha256 = fileHash(previousFile, null), sizeBytes = previousFile.length(),
                metadata = legacyMetadata)
            source.transform = { it.close(); previousFile.inputStream() }
            val old = provider.getOrOpen()
            try {
                val oldHash = fileHash(old.databaseFile, null)
                val settings = File(dir,"settings.preferences_pb").apply { writeText("settings-sentinel") }
                val scores = File(dir,"scores.sqlite").apply { writeText("records-sentinel") }
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                val nextProvider = AndroidCatalogProvider(CatalogInstaller(dir, BundledCatalogSource(context)))
                nextProvider.getOrOpen().use { newer ->
                    assertEquals("ru-en-uk-no-districts-v1", newer.catalogVersion)
                    assertEquals("49284c020a92a4856b98e2b53149db7469f885e468f64891cfdd844490e5310a", newer.catalogSha256)
                    assertEquals("34609", newer.metadata.getValue("language.ru.count.cities"))
                    assertNotEquals(old.databaseFile, newer.databaseFile)
                    assertEquals(oldHash, fileHash(old.databaseFile, null))
                    assertEquals("previous-fixture", old.catalogVersion)
                    assertEquals(2, old.playerLookup.findExact("москва").size)
                    assertEquals("616052", newer.playerLookup.findExact("ереван").single().name.cityId)
                    assertSame(old, provider.getOrOpen())
                    assertEquals("settings-sentinel",settings.readText())
                    assertEquals("records-sentinel",scores.readText())
                }
            } finally { old.close() }
        }
    }

    @Test fun installCacheInterruptedTempAndCorruptRecovery() = withProvider { provider, source, dir ->
        dir.mkdirs()
        File(dir, "install-old.tmp").writeText("interrupted")
        val unrelated = File(dir, "keep.txt").apply { writeText("keep") }
        val first = provider.getOrOpen()
        assertEquals(source.info.sha256, fileHash(first.databaseFile, null))
        assertSame(first, provider.getOrOpen())
        assertEquals(1, source.opens.get())
        assertFalse(File(dir, "install-old.tmp").exists())
        first.close()
        first.databaseFile.writeText("corrupt")
        val recovered = provider.getOrOpen()
        assertNotSame(first, recovered)
        assertEquals(2, source.opens.get())
        assertEquals("keep", unrelated.readText())
        recovered.close()
        val reopened = provider.getOrOpen()
        assertEquals(2, source.opens.get())
        assertNotSame(recovered, reopened)
        reopened.close()
    }

    @Test fun sameLengthCorruptionIsRecoveredBeforeUse() = withProvider { provider, source, dir ->
        val sentinel = File(dir, "keep.txt").apply { parentFile?.mkdirs(); writeText("keep") }
        val first = provider.getOrOpen()
        val file = first.databaseFile
        first.close()
        val length = file.length()
        RandomAccessFile(file, "rw").use {
            val offset = length - 1
            it.seek(offset); val value = it.readUnsignedByte()
            it.seek(offset); it.writeByte(value xor 1)
        }
        assertEquals(length, file.length())
        assertNotEquals(source.info.sha256, fileHash(file, null))
        provider.getOrOpen().use { recovered ->
            assertEquals(source.info.sha256, fileHash(recovered.databaseFile, null))
            assertEquals(2, source.opens.get())
            assertEquals("keep", sentinel.readText())
        }
        provider.getOrOpen().use { assertEquals(2, source.opens.get()) }
    }

    @Test fun badAssetIoCancellationAndRetry() = withProvider { provider, source, dir ->
        val original = source.info
        source.info = original.copy(sha256 = "0".repeat(64))
        try { provider.getOrOpen(); fail("Bad asset accepted") } catch (_: IllegalArgumentException) { }
        assertEquals("A bad asset is copied once, not retried automatically", 1, source.opens.get())
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        source.info = original
        source.beforeOpen = { throw IOException("injected IO") }
        try { provider.getOrOpen(); fail("IO ignored") } catch (_: IOException) { }
        source.beforeOpen = {}
        val signal = CancellationSignal()
        source.transform = { input -> object : FilterInputStream(input) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { signal.cancel() }
        } }
        try { provider.getOrOpen(signal); fail("Cancel ignored") } catch (_: CancellationException) { }
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        source.transform = { it }
        provider.getOrOpen().close()
    }

    @Test fun newVersionRetainsLiveOldSnapshot() = withProvider { provider, source, dir ->
        val old = provider.getOrOpen()
        SmallCatalog.withFile { nextFile, nextManifest ->
            SQLiteDatabase.openDatabase(nextFile.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                it.execSQL("UPDATE catalog_metadata SET value='next-release' WHERE key='catalog_version'")
            }
            val next = nextManifest.copy(sha256 = fileHash(nextFile, null), sizeBytes = nextFile.length(),
                metadata = nextManifest.metadata + ("catalog_version" to "next-release"))
            val newProvider = AndroidCatalogProvider(CatalogInstaller(dir, TestCatalogSource(nextFile, next)))
            val newer = newProvider.getOrOpen()
            assertEquals("next-release", newer.catalogVersion)
            assertEquals(source.info.metadata.getValue("catalog_version"), old.catalogVersion)
            assertEquals(2, old.playerLookup.findExact("москва").size)
            assertNotEquals(old.databaseFile, newer.databaseFile)
            assertTrue(old.databaseFile.exists())
            newer.close()
        }
        old.close()
    }

    @Test fun concurrentSingleFlightAndCancelledWaiter() = withProvider { provider, source, _ ->
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        source.beforeOpen = { started.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
        val executor = Executors.newFixedThreadPool(3)
        try {
            val first = executor.submit<AndroidCatalogBundle> { provider.getOrOpen() }
            assertTrue(started.await(10, TimeUnit.SECONDS))
            val signal = CancellationSignal()
            val cancelled = executor.submit<AndroidCatalogBundle> { provider.getOrOpen(signal) }
            signal.cancel()
            try { cancelled.get(5, TimeUnit.SECONDS); fail("Waiter not cancelled") }
            catch (expected: ExecutionException) { assertTrue(expected.cause is CancellationException) }
            val second = executor.submit<AndroidCatalogBundle> { provider.getOrOpen() }
            release.countDown()
            val bundle = first.get(10, TimeUnit.SECONDS)
            assertSame(bundle, second.get(10, TimeUnit.SECONDS))
            assertEquals(1, source.opens.get())
            // Opener's signal has not become the shared bundle's signal.
            assertEquals(2, bundle.playerLookup.findExact("москва").size)
            bundle.close()
        } finally { release.countDown(); executor.shutdownNow() }
    }

    @Test fun busyClosedNestedSignalAndMainThreadGuards() = withProvider { provider, source, _ ->
        val openerSignal = CancellationSignal()
        val bundle = provider.getOrOpen(openerSignal)
        openerSignal.cancel()
        assertEquals(2, bundle.playerLookup.findExact("москва").size)
        val outer = CancellationSignal()
        bundle.read(outer) {
            val inner = CancellationSignal().apply { cancel() }
            try { bundle.read(inner) { fail("Cancelled nested read") } } catch (_: CancellationException) { }
            assertEquals(2, bundle.playerLookup.findExact("москва").size)
            try { bundle.close(); fail("Closed while active") } catch (_: CatalogBusyException) { }
        }
        try { bundle.read { throw IOException("scope failure") } } catch (_: IOException) { }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for (action in listOf<() -> Unit>({ provider.getOrOpen() }, { bundle.playerLookup.findExact("москва") }, { bundle.close() })) {
                try { action(); fail("Main thread accepted") } catch (_: IllegalStateException) { }
            }
        }
        bundle.close(); bundle.close()
        try { bundle.gameplayLookup.find("1"); fail("Closed returned cached data") } catch (_: CatalogClosedException) { }
        assertEquals(1, source.opens.get())
        provider.getOrOpen().close()
    }
}
