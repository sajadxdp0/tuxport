package io.github.sajadxdp0.tuxport

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID

/** Exercises the app's distro-store layout without importing or modifying a user's rootfs. */
@RunWith(AndroidJUnit4::class)
class RootfsStoreTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val testId = UUID.randomUUID().toString()
    private val testRoot = File(instrumentation.targetContext.cacheDir, "rootfs-store-$testId")
    private val testPreferences: SharedPreferences = instrumentation.targetContext.getSharedPreferences(
        "rootfs-store-$testId",
        Context.MODE_PRIVATE,
    )
    private val context = object : ContextWrapper(instrumentation.targetContext) {
        override fun getFilesDir(): File = testRoot
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = testPreferences
    }

    @After
    fun cleanUp() {
        testRoot.deleteRecursively()
        testPreferences.edit().clear().commit()
    }

    @Test
    fun switchingBetweenThreeDistrosRetainsEachStore() {
        for (distro in Rootfs.Distro.entries) {
            Rootfs.selectDistro(context, distro)
            val store = Rootfs.store(context)
            assertEquals("rootfs-${distro.name.lowercase()}", store.name)
            assertTrue(store.mkdirs() || store.isDirectory)
            File(store, "user-data").writeText("${distro.name} data")
        }

        for (distro in listOf(
            Rootfs.Distro.TERMUX,
            Rootfs.Distro.ALPINE,
            Rootfs.Distro.DEBIAN,
            Rootfs.Distro.TERMUX,
            Rootfs.Distro.DEBIAN,
            Rootfs.Distro.ALPINE,
        )) {
            Rootfs.selectDistro(context, distro)
            assertEquals("${distro.name} data", File(Rootfs.store(context), "user-data").readText())
        }
    }

    @Test
    fun migratesLegacyStoreToThePreviouslySelectedDistro() {
        Rootfs.selectDistro(context, Rootfs.Distro.TERMUX)
        val legacy = File(testRoot, "rootfs").apply { mkdirs() }
        File(legacy, "user-data").writeText("keep me")

        val migrated = Rootfs.store(context)

        assertEquals("rootfs-termux", migrated.name)
        assertFalse(legacy.exists())
        assertEquals("keep me", File(migrated, "user-data").readText())
    }

    @Test
    fun refusesToOverwriteEitherStoreDuringLegacyMigration() {
        Rootfs.selectDistro(context, Rootfs.Distro.ALPINE)
        val legacy = File(testRoot, "rootfs").apply { mkdirs() }
        File(legacy, "legacy-data").writeText("legacy")
        val current = Rootfs.store(context, Rootfs.Distro.ALPINE).apply { mkdirs() }
        File(current, "current-data").writeText("current")

        assertThrows(IOException::class.java) { Rootfs.store(context) }

        assertEquals("legacy", File(legacy, "legacy-data").readText())
        assertEquals("current", File(current, "current-data").readText())
    }

    @Test
    fun resettingOneDistroLeavesTheOtherStoresIntact() {
        for (distro in Rootfs.Distro.entries) {
            Rootfs.selectDistro(context, distro)
            val store = Rootfs.store(context)
            store.mkdirs()
            File(store, "user-data").writeText(distro.name)
        }

        Rootfs.reset(context, Rootfs.Distro.DEBIAN)

        assertFalse(Rootfs.store(context, Rootfs.Distro.DEBIAN).exists())
        for (distro in listOf(Rootfs.Distro.ALPINE, Rootfs.Distro.TERMUX)) {
            assertEquals(
                distro.name,
                File(Rootfs.store(context, distro), "user-data").readText(),
            )
        }
    }
}
