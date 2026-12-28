package app.sesle

import android.content.Context
import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.WritingRoute
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateCheckTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("test.updates", Context.MODE_PRIVATE)
    private val check = UpdateCheck(prefs)
    private val signed = File("../../catalog/v1/manifest.json").readText()
    private val models = File("../../catalog/v1/models.json").readText()
    private val releases = """[
        {"tag_name":"android-v0.13.1","draft":false,"prerelease":false},
        {"tag_name":"android-v0.9.9","draft":false,"prerelease":false},
        {"tag_name":"ios-v9.0.1","draft":false,"prerelease":false},
        {"tag_name":"v7.2.1","draft":true,"prerelease":false},
        {"tag_name":"v6.2.1","draft":false,"prerelease":true},
        {"tag_name":"v8.1.1/redirect","draft":false,"prerelease":false}
    ]"""

    @After fun clear() {
        UpdateCatalog.active = null
        prefs.edit().clear().commit()
    }

    @Test fun onlyStableAndroidVersionsUseNumericOrdering() {
        assertEquals("android-v0.13.1", AndroidReleases.latest(releases))
        assertTrue(AndroidReleases.newer("android-v0.13.10", "0.13.9"))
        assertFalse(AndroidReleases.newer("ios-v2.0.0", "1.0.0"))
        assertFalse(AndroidReleases.newer("v0.10.0", "0.10.0"))
        assertFalse(AndroidReleases.newer("android-v0.13.1-beta", "0.13.0"))
    }

    @Test fun sameSignatureIsCheckedAgainAfterRestart() {
        assertEquals(JSONObject(models).getInt("revision"), UpdateCatalog.verify(signed).revision)
        val changed = JSONObject(signed).put("payload", "ZW1wdHk=").toString()
        assertThrows(IllegalArgumentException::class.java) { UpdateCatalog.verify(changed) }
        check.check(false) { feed, _ -> Download(if (feed == Feed.APP) releases else signed, "old") }
        UpdateCatalog.active = null
        check.restore()
        assertNotNull(UpdateCatalog.active)
        prefs.edit().putString("catalog", changed).apply()
        check.restore()
        assertNull(UpdateCatalog.active)
        assertEquals(0, check.success(Feed.MODELS))
    }

    @Test fun dailyThrottleManualCheckOfflineBackoffAndRecovery() {
        var count = 0
        val now = DAY_MS * 3
        check.check(false, now) { feed, _ ->
            count++
            Download(if (feed == Feed.APP) releases else signed, "old")
        }
        check.check(false, now + DAY_MS - 1) { _, _ -> count++; null }
        assertEquals(2, count)
        check.check(false, now + DAY_MS) { feed, tag ->
            count++
            assertEquals("old", tag)
            if (feed == Feed.MODELS) error("offline")
            null
        }
        assertEquals(4, count)
        assertEquals(now, check.success(Feed.MODELS))
        assertEquals(now + DAY_MS, check.success(Feed.APP))
        assertTrue(check.failed(Feed.MODELS))
        assertNotNull(UpdateCatalog.active)
        check.check(false, now + DAY_MS + 1) { _, _ -> count++; null }
        assertEquals(4, count)
        check.check(false, now + DAY_MS + DAY_MS / 24) { feed, _ ->
            count++
            assertEquals(Feed.MODELS, feed)
            null
        }
        assertEquals(5, count)
        assertFalse(check.failed(Feed.MODELS))
        check.check(true, now + DAY_MS + DAY_MS / 24 + 1) { _, _ -> count++; null }
        assertEquals(7, count)
    }

    @Test fun rollbackDoesNotBlockReleaseCheck() {
        prefs.edit().putInt("revision", Int.MAX_VALUE).apply()
        check.check(true) { feed, _ -> Download(if (feed == Feed.APP) releases else signed, "") }
        assertTrue(check.failed(Feed.MODELS))
        assertEquals("android-v0.13.1", prefs.getString("tag", null))
    }

    @Test fun compatibleNewWriterAndPriceDoNotChangePinnedRoutes() {
        val json = JSONObject(models)
        json.put("builds", JSONObject("""{"android":{"min":21,"max":25}}"""))
        val items = json.getJSONArray("openRouterWriters")
        items.put(JSONObject("""{"id":"sample/new","capability":"chat-v1","usdPerMillion":[1,2]}"""))
        items.put(JSONObject("""{"id":"sample/ios","capability":"chat-v1","builds":{"ios":{"min":8}}}"""))
        items.put(JSONObject("""{"id":"sample/future","capability":"chat-v2"}"""))
        val router = WritingRoute(Provider.OPENROUTER, "sample/new")
        val speech = Model.TURBO
        assertTrue(estimateCost(speech, router, router, router).unknown)
        assertThrows(IllegalArgumentException::class.java) { UpdateCatalog.parse(json, 20) }
        assertThrows(IllegalArgumentException::class.java) { UpdateCatalog.parse(json, 26) }
        assertTrue(UpdateCatalog.parse(json, 25).writers.containsKey(router.id))
        UpdateCatalog.active = UpdateCatalog.parse(json, 21)
        assertTrue(router in Provider.OPENROUTER.writers)
        assertFalse(Provider.OPENROUTER.writers.any { it.id == "sample/ios" || it.id == "sample/future" })
        assertFalse(estimateCost(speech, router, router, router).unknown)
        assertFalse(Provider.GROQ.writers.any { it.id == router.id })
        items.put(items.getJSONObject(0))
        assertThrows(IllegalArgumentException::class.java) { UpdateCatalog.parse(json, 21) }
    }
}
