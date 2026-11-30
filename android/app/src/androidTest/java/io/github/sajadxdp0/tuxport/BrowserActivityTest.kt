package io.github.sajadxdp0.tuxport

import android.content.Intent
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Browser UI contracts that do not depend on external network content. */
@RunWith(AndroidJUnit4::class)
class BrowserActivityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun launch() = ActivityScenario.launch<BrowserActivity>(Intent(context, BrowserActivity::class.java))

    @Test fun controlsAreComfortableAndWebViewIsSandboxed() = launch().use { scenario ->
        scenario.onActivity { activity ->
            val minimum = activity.dp(48)
            listOf(
                R.id.browser_reload, R.id.browser_back, R.id.browser_forward, R.id.browser_home,
                R.id.browser_tabs_button, R.id.browser_more,
            ).forEach { id ->
                val control = activity.findViewById<View>(id)
                assertTrue("Control $id width", control.width >= minimum)
                assertTrue("Control $id height", control.height >= minimum)
            }
            val web = activity.findViewById<WebView>(R.id.browser_web_container).getChildAt(0) as WebView
            assertTrue(web.settings.javaScriptEnabled)
            assertFalse(web.settings.allowFileAccess)
            assertFalse(web.settings.allowContentAccess)
            assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, web.settings.mixedContentMode)
            assertEquals("1", activity.findViewById<TextView>(R.id.browser_tab_count).text.toString())
        }
    }

    @Test fun newIntentsAddTabsAndRecreationKeepsThem() = launch().use { scenario ->
        scenario.onActivity { activity ->
            activity.onNewIntent(BrowserActivity.intent(context, BrowserStartPage.URL))
            assertEquals("2", activity.findViewById<TextView>(R.id.browser_tab_count).text.toString())
        }
        scenario.recreate()
        scenario.onActivity { activity ->
            assertEquals("2", activity.findViewById<TextView>(R.id.browser_tab_count).text.toString())
            assertNotNull(activity.findViewById<View>(R.id.browser_tabs_button).contentDescription)
        }
    }
}
