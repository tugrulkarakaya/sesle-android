package app.sesle

import android.Manifest
import android.app.DownloadManager
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateAlertsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("test.releases", 0)
    private val manager get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val downloads get() = shadowOf(app.getSystemService(DownloadManager::class.java))
    private val alerts get() = UpdateAlerts(app)
    private val check = UpdateCheck(prefs)
    private val apk = "Sesle-99.1.0-500.apk"
    private val address = "https://github.com/tugrulkarakaya/sesle-android/releases/download/android-v99.1.0/$apk"
    private val feed = """[{"draft":false,"prerelease":false,"tag_name":"android-v99.1.0","assets":[
        {"name":"$apk","size":12345,"state":"uploaded","browser_download_url":"$address"}]}]"""
    private val catalog = File("../../catalog/v1/manifest.json").readText()
    private fun load(body: String = feed) {
        check.check(true) { which, _ -> Download(if (which == Feed.APP) body else catalog, "test") }
    }
    private fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test fun downloadRequiresAnExplicitTapAndUsesOnlyTheCurrentAsset() {
        allow()
        load()
        assertEquals(address, check.available?.apkUrl)
        alerts.refresh(check) { true }
        val tap = shadowOf(manager.allNotifications.single().contentIntent).savedIntent
        assertEquals(ApkDownloadReceiver::class.java.name, tap.component?.className)
        assertEquals(address, tap.dataString)
        assertEquals(0, downloads.requestCount)
        val receiver = ApkDownloadReceiver()
        receiver.handle(app, Intent(tap).setData(Uri.parse("https://example.com/other.apk")), check) { true }
        receiver.handle(app, tap, check) { false }
        assertEquals(0, downloads.requestCount)
        receiver.handle(app, tap, check) { true }
        assertEquals(1, downloads.requestCount)
        val queued = shadowOf(downloads.getRequest(0L) ?: downloads.getRequest(1L))
        assertEquals(address, queued.uri.toString())
        assertEquals(apk, queued.destination.lastPathSegment)
        assertEquals("application/vnd.android.package-archive", queued.mimeType)
        assertEquals(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED, queued.notificationVisibility)
        load("[]")
        alerts.refresh(check) { true }
        receiver.handle(app, tap, check) { true }
        assertEquals(1, downloads.requestCount)
        assertTrue(manager.allNotifications.isEmpty())
    }

    @Test fun onlyCanonicalAssetsForNewerBuildsAreEligible() {
        allow()
        for (data in listOf(feed.replace("https://github.com/", "https://github.com.example.org/"),
            feed.replace("Sesle-", "Sesle-Preview-"), feed.replace("uploaded", "new"),
            feed.replace("12345", "0"), feed.replace("-500.apk", "-1.apk"),
            feed.replace(address, "$address?redirect=true"), feed.replace("android-v99", "ios-v99"),
            feed.replace("\"prerelease\":false", "\"prerelease\":true"))) {
            load(data)
            assertNull(check.available?.apkUrl)
            alerts.refresh(check) { true }
            assertTrue(manager.allNotifications.isEmpty())
        }
    }

    @Test fun separatePermissionAndOneNotificationPerReleaseAcrossChecks() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        load()
        alerts.refresh(check) { true }
        assertTrue(manager.allNotifications.isEmpty())
        allow()
        alerts.refresh(check) { false }
        assertTrue(manager.allNotifications.isEmpty())
        alerts.set(false)
        alerts.refresh(check) { true }
        assertTrue(manager.allNotifications.isEmpty())
        alerts.set(true)
        alerts.refresh(check) { true }
        assertEquals(1, manager.allNotifications.size)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        check.check(true) { _, _ -> null }
        alerts.refresh(check) { true }
        assertTrue(manager.allNotifications.isEmpty())
        load(feed.replace("99.1.0", "99.2.0").replace("-500.apk", "-501.apk"))
        alerts.refresh(check) { true }
        assertEquals(1, manager.allNotifications.size)
        alerts.set(false)
        assertTrue(manager.allNotifications.isEmpty())
    }

    @Test fun playUsesTheStoreAndNeverOffersAnApk() {
        allow()
        val play = UpdateCheck(prefs, InstallSource.PLAY) { BuildConfig.VERSION_CODE + 1 }
        play.check(true) { which, _ -> assertEquals(Feed.MODELS, which); Download(catalog, "") }
        alerts.refresh(play) { error("Play should not check the GitHub signing key") }
        val tap = shadowOf(manager.allNotifications.single().contentIntent).savedIntent
        assertEquals("com.android.vending", tap.getPackage())
        assertEquals("play.google.com", tap.data?.host)
        assertEquals(Intent.ACTION_VIEW, tap.action)
        assertNull(play.available?.apkUrl)
    }
}
