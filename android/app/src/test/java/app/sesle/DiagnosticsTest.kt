package app.sesle

import app.sesle.telemetry.Destination
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiagnosticsTest {
    @Test fun firstLaunchAndSettingsFollowBuildConfiguration() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val available = home.diagnostics.telemetry.available
        assertEquals(BuildConfig.POSTHOG_TOKEN.isNotEmpty(), Destination.POSTHOG in available)
        assertEquals(BuildConfig.SENTRY_DSN.isNotEmpty(), Destination.SENTRY in available)
        assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
        assertNotNull(home.window.decorView.find(home.getString(R.string.key_intro)))
        home.selectPage(Page.SETTINGS)
        val settings = home.window.decorView
        assertEquals(available.isNotEmpty(), settings.find("Usage and diagnostics") != null)
        if (available.isNotEmpty()) {
            settings.tap("Usage and diagnostics")
            val sheet = ShadowDialog.getLatestDialog().window!!.decorView
            assertEquals(Destination.POSTHOG in available, sheet.find("PostHog · Usage") != null)
            assertEquals(Destination.SENTRY in available, sheet.find("Sentry · Performance and errors") != null)
            assertTrue(available.all { home.diagnostics.selected(it) })
            assertNull(sheet.find("Turn off all"))
            if (Destination.POSTHOG in available) {
                sheet.tap("PostHog · Usage")
                if (Destination.SENTRY in available) assertTrue(home.diagnostics.selected(Destination.SENTRY))
            }
            if (Destination.SENTRY in available) sheet.tap("Sentry · Performance and errors")
            sheet.tap("Done")
            assertFalse(ShadowDialog.getLatestDialog().isShowing)
            val saved = Diagnostics(home)
            assertTrue(available.none { saved.selected(it) })
        }
        if (Destination.POSTHOG in available) {
            settings.tap("Usage and diagnostics")
            ShadowDialog.getLatestDialog().window!!.decorView.tap("PostHog · Usage")
            assertTrue(home.diagnostics.selected(Destination.POSTHOG))
            if (Destination.SENTRY in available) assertFalse(home.diagnostics.selected(Destination.SENTRY))
        }
        controller.pause().stop().destroy()
    }
}
