package io.github.sajadxdp0.tuxport

import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

/** Terminal navigation must stay comfortably tappable and expose its current selection. */
@RunWith(AndroidJUnit4::class)
class TerminalChromeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private class BarTarget : TabBarView.Target {
        override fun listTabs() {}
        override fun show(session: VtSession) {}
        override fun closeCurrent() {}
        override fun newTab() {}
        override fun importFiles() {}
        override fun menu(anchor: View) {}
    }

    private class SearchTarget : SearchBarView.Target {
        override fun search(needle: String) {}
        override fun step(older: Boolean) {}
        override fun close() {}
    }

    private fun sessions(count: Int): List<VtSession> {
        val events = Proxy.newProxyInstance(
            VtSession.Events::class.java.classLoader, arrayOf(VtSession.Events::class.java),
        ) { _, _, _ -> null } as VtSession.Events
        return List(count) { VtSession(it + 1, ConsolePty(0, "", "root"), 0, events) }
    }

    private fun layout(view: View, widthDp: Int = 360) {
        val width = view.dp(widthDp)
        val height = view.dp(48)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    @Test fun tabActionsAndTabsUseComfortableTargets() = instrumentation.runOnMainSync {
        val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Tuxport_Terminal)
        val bar = TabBarView(context, BarTarget())
        val sessions = sessions(3)
        bar.render(sessions, sessions[1])
        layout(bar)

        val minimum = bar.dp(48)
        val list = bar.getChildAt(1)
        val actions = bar.getChildAt(2) as ViewGroup
        assertTrue(list.width >= minimum && list.height >= minimum)
        for (i in 0 until actions.childCount) {
            val action = actions.getChildAt(i)
            assertTrue("Action $i", action.width >= minimum && action.height >= minimum)
        }

        val row = (bar.getChildAt(0) as HorizontalScrollView).getChildAt(0) as LinearLayout
        val current = row.getChildAt(1)
        assertTrue(current.width >= minimum && current.height >= minimum)
        assertTrue(current.isSelected)
        assertEquals(context.getString(R.string.tab_current), current.stateDescription)
    }

    @Test fun searchActionsUseComfortableTargets() = instrumentation.runOnMainSync {
        val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Tuxport_Terminal)
        val search = SearchBarView(context, SearchTarget())
        layout(search)
        val minimum = search.dp(48)
        for (i in 2 until search.childCount) {
            val action = search.getChildAt(i)
            assertTrue("Search action $i", action.width >= minimum && action.height >= minimum)
        }
    }
}
