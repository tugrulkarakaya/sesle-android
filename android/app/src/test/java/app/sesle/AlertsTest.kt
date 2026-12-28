package app.sesle

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.*

class WeekTest {
    @Test fun localSundayCutoffIncludesDstAndSkipsInactiveWeeks() {
        val zone = ZoneId.of("Europe/London")
        val cutoff = ZonedDateTime.of(2026,3,29,19,0,0,0,zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2026,3,29)
        assertEquals(end, Week.ending(cutoff - 1, zone))
        assertEquals(end.plusWeeks(1), Week.ending(cutoff, zone))
        val earlier = Week(end.minusWeeks(1), 200, 120)
        assertEquals(167L * 3_600_000, cutoff - earlier.due(zone))
        val current = Week.add(listOf(earlier), end, 250, 240)
        assertEquals(25L, current.first().change(current))
        val gap = Week.add(current, end.plusWeeks(2), 100, 60)
        assertNull(gap.first().change(gap))
        assertEquals(2, gap.size)
    }
    @Test fun noHistoryStoresOnlyCountsAndThresholdIsCapped() {
        var data = JournalState(historyEnabled = false)
        repeat(12) { data = data.record("Private text", 10, 1000) }
        assertEquals(10, data.dictations)
        assertEquals(24L, data.weeks.single().words)
        assertEquals(120L, data.weeks.single().seconds)
        assertFalse(data.encode().contains("Private"))
        assertEquals(data, JournalState.decode(data.encode()))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val state get() = app.getSharedPreferences("local_alerts", 0)
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val manager get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    private fun connect() = app.getSharedPreferences("local",0).edit().putString("secret","fixture").apply()

    @Test fun startupRequestsOnlyNotificationsAndDenialDoesNotRepeat() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val request = shadowOf(home).lastRequestedPermission
        assertEquals(FIRST_ALERT_PERMISSION, request.requestCode)
        assertArrayEquals(arrayOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions)
        home.onRequestPermissionsResult(FIRST_ALERT_PERMISSION, request.requestedPermissions, intArrayOf(-1))
        assertTrue(Alert.entries.none { LocalAlerts(app).enabled(it) })
        controller.pause().stop().destroy()
        val again = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertNull(shadowOf(again.get()).lastRequestedPermission)
        again.pause().stop().destroy()
    }

    @Test fun grantSchedulesSetupAndWeeklyWithoutEnablingTipsOrOverridingSubsequentChoices() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        allow()
        home.onRequestPermissionsResult(FIRST_ALERT_PERMISSION, arrayOf(Manifest.permission.POST_NOTIFICATIONS), intArrayOf(0))
        val alerts = LocalAlerts(app)
        assertTrue(alerts.enabled(Alert.SETUP))
        assertTrue(alerts.enabled(Alert.WEEK))
        assertFalse(alerts.enabled(Alert.TIP))
        assertTrue(alerts.offered)
        alerts.set(Alert.WEEK, false)
        controller.pause().stop().destroy()
        val again = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertFalse(alerts.enabled(Alert.WEEK))
        assertNull(shadowOf(again.get()).lastRequestedPermission)
        again.pause().stop().destroy()
    }

    @Test fun existingNotificationChoiceSurvivesUpgrade() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        LocalAlerts(app).answered()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertNull(shadowOf(controller.get()).lastRequestedPermission)
        controller.pause().stop().destroy()
    }

    @Test fun setupSchedulesOnlyOnceAndConnectionCancelsIt() {
        allow()
        val alerts = LocalAlerts(app)
        val before = System.currentTimeMillis()
        alerts.set(Alert.SETUP, true)
        val whenDue = state.getLong(Alert.SETUP.action, 0)
        assertTrue(whenDue in (before + 86_400_000)..(System.currentTimeMillis() + 86_400_000))
        alerts.refresh()
        assertEquals(1, alarms.scheduledAlarms.size)
        connect()
        alerts.refresh()
        assertFalse(alerts.enabled(Alert.SETUP))
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertTrue(manager.allNotifications.isEmpty())
    }

    @Test fun setupMessageOpensKeyFormAndDoesNotRepeat() {
        allow()
        val alerts = LocalAlerts(app)
        alerts.set(Alert.SETUP, true)
        state.edit().putLong(Alert.SETUP.action, System.currentTimeMillis() - 1000).apply()
        alerts.refresh()
        val note = manager.allNotifications.single()
        assertEquals(Alert.SETUP.action, shadowOf(note.contentIntent).savedIntent.action)
        assertFalse(alerts.enabled(Alert.SETUP))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        alerts.refresh()
        assertTrue(manager.allNotifications.isEmpty())
        val intent = Intent(app, MainActivity::class.java).setAction(Alert.SETUP.action)
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        assertNotNull(ShadowDialog.getLatestDialog().window!!.decorView.find("Groq API key"))
        controller.pause().stop().destroy()
    }

    @Test fun weeklyNotificationIsLocalPrivateDeduplicatedAndRespectsPause() {
        allow()
        val alerts = LocalAlerts(app)
        val zone = ZoneId.of("Europe/Berlin")
        val week = Week(LocalDate.of(2026,3,29), 500, 60)
        val due = week.due(zone)
        val data = JournalState(weeks = listOf(week))
        state.edit().putBoolean(Alert.WEEK.name, true).apply()
        alerts.update(JournalState(), due-200, zone)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        alerts.update(data, due-100, zone)
        assertEquals(due, state.getLong(Alert.WEEK.action, 0))
        alerts.update(data.copy(countEnabled = false), due-50, zone)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        alerts.update(data, due-20, zone)
        alerts.update(data, due+500, zone)
        val notification = manager.allNotifications.single()
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertTrue(notification.extras.getCharSequence(Notification.EXTRA_TEXT)!!.contains("500"))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        alerts.update(data, due+600, zone)
        assertTrue(manager.allNotifications.isEmpty())
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test fun tenthDictationOnlyAndUsingComposeCancelsEvenAfterScheduling() {
        allow()
        connect()
        val alerts = LocalAlerts(app)
        state.edit().putBoolean(Alert.TIP.name, true).apply()
        alerts.update(JournalState(dictations = 9))
        assertTrue(alarms.scheduledAlarms.isEmpty())
        alerts.update(JournalState(dictations = 10))
        assertEquals(1, alarms.scheduledAlarms.size)
        alerts.composed()
        alerts.update(JournalState(dictations = 10))
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertTrue(alerts.tipDone)
    }

    @Test fun independentSettingsAndOnceOnlyTip() {
        allow()
        connect()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        home.selectPage(Page.SETTINGS)
        home.window.decorView.tap("Notifications")
        val sheet = ShadowDialog.getLatestDialog().window!!.decorView
        sheet.tap("One-time Compose tip")
        val alerts = LocalAlerts(app)
        assertFalse(alerts.enabled(Alert.WEEK))
        assertTrue(alerts.enabled(Alert.TIP))
        val data = JournalState(dictations = 10)
        val now = System.currentTimeMillis()
        alerts.update(data, now)
        alerts.update(data, now + 86_400_001L)
        assertEquals(Alert.TIP.action, shadowOf(manager.allNotifications.single().contentIntent).savedIntent.action)
        assertTrue(alerts.tipDone)
        assertFalse(alerts.enabled(Alert.TIP))
        controller.pause().stop().destroy()
    }
}
