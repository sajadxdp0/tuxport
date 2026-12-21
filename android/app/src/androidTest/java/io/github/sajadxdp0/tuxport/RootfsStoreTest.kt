package io.github.sajadxdp0.tuxport

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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

    /** Recreate the stock account files and cached Bionic marker shipped in 0.0.9. */
    @Test
    fun termuxUpgradeKeepsLoginButRemovesNonAndroidSystemEntries() {
        assumeTrue(Rootfs.Distro.TERMUX in Rootfs.availableDistros(context))
        Rootfs.selectDistro(context, Rootfs.Distro.TERMUX)
        testRoot.mkdirs()
        val archive = File(testRoot, "bootstrap.zip")
        ZipOutputStream(archive.outputStream()).use { it.putNextEntry(ZipEntry("SYMLINKS.txt")) }
        val store = Rootfs.store(context).path
        Native.importTermuxBootstrap(store, archive.path)
        val files = "/data/data/com.termux/files"
        val etc = "$files/usr/etc"
        val passwd = "root:x:0:0:root:/root:/bin/bash\ntermux:x:1000:1000:Termux user:$files/home:$files/usr/bin/bash\n"
        fun put(path: String, text: String) = Native.writeFile(store, path, text.toByteArray(), 420, true)
        put("$etc/passwd", passwd)
        put("$etc/group", "root:x:0:\ntermux:x:1000:\n")
        put("$files/.tuxport-bionic-runtime", "2:${Build.FINGERPRINT}")

        Rootfs.ensureTermuxRuntime(context)
        Rootfs.ensureTermuxRuntime(context)
        assertEquals(null, Native.readFile(store, "$etc/passwd"))
        assertEquals(null, Native.readFile(store, "$etc/group"))
        val account = Rootfs.Account("termux", 1000, 1000, "$files/home")
        assertEquals(account, Rootfs.loginAccount(context, "auto"))
        assertEquals(account, Rootfs.loginAccount(context, "termux"))
        assertEquals("/root", Rootfs.loginAccount(context, "root").home)
        assertEquals(listOf(account), Rootfs.regularAccounts(context))

        val custom = passwd.replace("termux:x:1000", "custom:x:1000")
        put("$etc/passwd", custom)
        put("$etc/group", "custom:x:1000:\n")
        put("$files/.tuxport-bionic-runtime", "2:${Build.FINGERPRINT}")
        Rootfs.ensureTermuxRuntime(context)
        assertEquals(custom, Native.readFile(store, "$etc/passwd")?.decodeToString())
        assertEquals("custom:x:1000:\n", Native.readFile(store, "$etc/group")?.decodeToString())
        assertEquals("custom", Rootfs.loginAccount(context, "auto").name)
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
