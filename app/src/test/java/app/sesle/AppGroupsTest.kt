package app.sesle

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppGroupsTest {
    @Test fun eachPackageHasOneGroupAndEachExampleHasAnIconCandidate() {
        val packages = Group.entries.flatMap { it.packages }
        assertEquals(packages.size, packages.toSet().size)
        for (group in Group.entries) {
            assertTrue(group.examples.size in 3..4)
            assertTrue(group.packages.size >= group.examples.size)
            for (name in group.packages) assertEquals(group, Group.forPackage(name))
        }
    }

    @Test fun exactPackagesSeparatePersonalWorkAndEmail() {
        assertEquals(Group.PERSONAL, Group.forPackage("com.whatsapp"))
        assertEquals(Group.WORK, Group.forPackage("com.whatsapp.w4b"))
        assertEquals(Group.WORK, Group.forPackage("com.Slack"))
        assertEquals(Group.EMAIL, Group.forPackage("com.microsoft.office.outlook"))
        assertEquals(Group.EMAIL, Group.forPackage("org.mozilla.thunderbird"))
        for (name in listOf(null, "", "com.whatsapp.clone", "example.mail", "com.android.chrome")) {
            assertEquals(Group.OTHER, Group.forPackage(name))
        }
    }

    @Test fun onlyAnActiveMailHandlerUsesEmailFallback() {
        val app = RuntimeEnvironment.getApplication()
        val pm = shadowOf(app.packageManager)
        val editor = ComponentName("example.writer", "example.writer.Compose")
        pm.addActivityIfNotPresent(editor).exported = true
        pm.addIntentFilterForActivity(editor, IntentFilter(Intent.ACTION_SENDTO).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataScheme("mailto")
        })
        assertEquals(Group.EMAIL, Group.forPackage(app, editor.packageName))
        assertEquals(Group.OTHER, Group.forPackage(app, "other.writer"))
        assertEquals(Group.OTHER, Group.forPackage(app, null))
        assertEquals(Group.OTHER, Group.forPackage(app, ""))
        assertEquals(Group.PERSONAL, Group.forPackage(app, "com.whatsapp"))
    }
}
