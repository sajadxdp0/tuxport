package io.github.sajadxdp0.tuxport

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.provider.MediaStore
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import kotlin.math.roundToInt

/** Startup and failure surfaces must expose progress and direct recovery without a guest shell. */
@RunWith(AndroidJUnit4::class)
class StartupStateTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Suppress("UNCHECKED_CAST")
    private fun <T> noOp(type: Class<T>): T = Proxy.newProxyInstance(
        type.classLoader, arrayOf(type),
    ) { _, _, _ -> null } as T

    private fun measure(view: View, widthDp: Int = 360, heightDp: Int = 640) {
        val density = view.resources.displayMetrics.density
        val width = (widthDp * density).roundToInt()
        val height = (heightDp * density).roundToInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    private fun screenshot(view: View, name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        measure(view)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        saveBitmap(bitmap, name)
    }

    private fun saveBitmap(bitmap: Bitmap, name: String) {
        val resolver = instrumentation.targetContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TuxportDebug")
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun attachedLoadingPanelShowsProgress() {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val status = activity.findViewById<View>(R.id.terminal_status)
                val body = status.parent as ViewGroup
                body.getChildAt(0).visibility = View.INVISIBLE
                status.visibility = View.VISIBLE
                status.findViewById<ProgressBar>(R.id.terminal_status_progress).visibility = View.VISIBLE
            }
            instrumentation.waitForIdleSync()
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            assertTrue("Could not capture the attached startup panel", bitmap != null)
            saveBitmap(bitmap, "startup-attached.png")
        }
    }

    @Test fun loadingAndErrorStatesExposeTheRightActions() = instrumentation.runOnMainSync {
        val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Tuxport_Terminal)
        var retries = 0
        var settings = 0
        val layout = TerminalLayout(
            context, 14f * context.resources.displayMetrics.density,
            noOp(VtView.Host::class.java), noOp(TabBarView.Target::class.java),
            noOp(TabListView.Target::class.java), noOp(SearchBarView.Target::class.java),
            noOp(ExtraKeysView.Target::class.java), {}, {}, {}, {},
            retryStart = { retries++ }, openSettings = { settings++ },
        )
        measure(layout.root)
        val status = layout.root.findViewById<View>(R.id.terminal_status)
        val progress = layout.root.findViewById<ProgressBar>(R.id.terminal_status_progress)
        val retry = layout.root.findViewById<View>(R.id.terminal_status_retry)
        val openSettings = layout.root.findViewById<View>(R.id.terminal_status_settings)
        val message = layout.root.findViewById<TextView>(R.id.terminal_status_message)

        layout.showStatus("Preparing Alpine…")
        assertEquals(View.VISIBLE, status.visibility)
        assertEquals(View.VISIBLE, progress.visibility)
        assertEquals(View.GONE, retry.visibility)
        assertEquals("Preparing Alpine…", message.text.toString())
        screenshot(layout.root, "startup-loading.png")

        layout.showError("Cannot start: missing rootfs")
        assertEquals(View.GONE, progress.visibility)
        assertEquals(View.VISIBLE, retry.visibility)
        assertEquals(View.VISIBLE, openSettings.visibility)
        assertEquals("Cannot start: missing rootfs", message.text.toString())
        screenshot(layout.root, "startup-error.png")
        assertTrue(retry.height >= context.dp(48))
        assertTrue(openSettings.height >= context.dp(48))
        retry.performClick()
        openSettings.performClick()
        assertEquals(1, retries)
        assertEquals(1, settings)

        layout.showTerminal()
        assertEquals(View.GONE, status.visibility)
        assertTrue(layout.screen.isVisible)
    }
}
