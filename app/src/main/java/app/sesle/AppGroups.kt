package app.sesle

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** The first packages in each group correspond to its examples and manifest icon queries. */
enum class Group(private val titleId: Int, val examples: List<String>, val packages: List<String>) {
    PERSONAL(
        R.string.personal_group_personal,
        listOf("WhatsApp", "Telegram", "Signal", "Instagram"),
        listOf(
            "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.instagram.android",
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
            "org.telegram.messenger.web", "org.thunderdog.challegram", "com.turkcell.bip",
            "com.facebook.orca", "com.facebook.katana", "com.facebook.lite", "com.instagram.lite",
            "com.snapchat.android", "com.discord", "com.viber.voip", "jp.naver.line.android",
            "com.tencent.mm", "com.kakao.talk", "com.twitter.android", "com.zhiliaoapp.musically"
        )
    ),
    WORK(
        R.string.personal_group_work,
        listOf("Slack", "Teams", "Google Chat", "Zoom"),
        listOf(
            "com.Slack", "com.microsoft.teams", "com.google.android.apps.dynamite", "us.zoom.videomeetings",
            "com.whatsapp.w4b", "com.linkedin.android", "com.cisco.wx2.android", "com.cisco.webex.meetings",
            "com.google.android.apps.tachyon", "com.google.android.apps.meetings", "com.mattermost.rn",
            "com.atlassian.android.jira.core", "com.trello", "com.asana.app", "notion.id",
            "com.google.android.apps.docs.editors.docs", "com.microsoft.office.word"
        )
    ),
    EMAIL(
        R.string.personal_group_email,
        listOf("Gmail", "Outlook", "Samsung Email", "Proton Mail"),
        listOf(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider",
            "ch.protonmail.android", "com.google.android.gm.lite", "com.microsoft.office.outlooklite",
            "com.android.email", "com.yahoo.mobile.client.android.mail", "com.aol.mobile.aolapp",
            "org.mozilla.thunderbird", "com.fsck.k9", "eu.faircode.email", "com.readdle.spark",
            "me.bluemail.mail", "com.typeapp.talkmail", "com.ninefolders.hd3", "com.zoho.mail",
            "com.fastmail.app", "de.tutao.tutanota", "com.cloudmagic.mail", "ru.yandex.mail",
            "ru.mail.mailapp", "com.my.mail", "de.web.mobile.android.mail", "de.gmx.mobile.android.mail",
            "com.mail.mobile.android.mail", "com.tencent.androidqqmail", "com.netease.mobimail"
        )
    ),
    OTHER(
        R.string.personal_group_other,
        listOf("Keep", "Samsung Notes", "Chrome", "Firefox"),
        listOf("com.google.android.keep", "com.samsung.android.app.notes", "com.android.chrome", "org.mozilla.firefox")
    );

    fun title(context: Context): String = context.getString(titleId)

    companion object {
        private val known = buildMap {
            for (group in Group.entries) {
                for (name in group.packages) put(name, group)
            }
        }

        fun forPackage(name: String?): Group = known[name] ?: OTHER

        /** Only query the active editor's package. Never launch an intent or enumerate installed apps. */
        fun forPackage(context: Context, name: String?): Group {
            if (name.isNullOrBlank()) return OTHER
            known[name]?.let { return it }
            val compose = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).setPackage(name)
            val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            return try {
                val handler = context.packageManager.resolveActivity(compose, flags)
                if (handler?.activityInfo?.packageName == name) EMAIL else OTHER
            } catch (_: SecurityException) {
                OTHER
            }
        }
    }
}
