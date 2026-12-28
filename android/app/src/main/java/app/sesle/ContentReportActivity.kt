package app.sesle

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import org.json.JSONObject
import java.net.URI
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

internal enum class ReportSource(val wireName: String) {
    HISTORY("history"), DRAFT("draft")
}

internal enum class ReportReason(val wireName: String, val label: Int) {
    HARMFUL("harmful", R.string.report_reason_harmful),
    SEXUAL("sexual", R.string.report_reason_sexual),
    MISLEADING("misleading", R.string.report_reason_misleading),
    OTHER("other", R.string.report_reason_other)
}

internal fun reportEndpoint(value: String): URI? = runCatching { URI(value) }.getOrNull()?.takeIf {
    it.scheme == "https" && !it.host.isNullOrEmpty() && it.userInfo == null &&
        it.rawQuery == null && it.rawFragment == null && !it.rawPath.isNullOrEmpty()
}

internal fun reportPayload(
    id: String, source: ReportSource, reason: ReportReason, excerpt: String?,
): JSONObject = JSONObject().apply {
    put("id", id)
    put("source", source.wireName)
    put("reason", reason.wireName)
    put("version", BuildConfig.VERSION_NAME)
    put("build", BuildConfig.VERSION_CODE)
    if (excerpt != null) put("excerpt", excerpt)
}

internal fun Context.contentReportMenu(source: ReportSource, text: String): ImageView? {
    if (reportEndpoint(BuildConfig.CONTENT_REPORT_URL) == null || text.isBlank()) return null
    val excerpt = text.take(1500).dropLastWhile { Character.isHighSurrogate(it) }
    val anchor = icon(R.drawable.more_options, dim, getString(R.string.report_more)).apply { pad(13) }
    anchor.press(24) {
        PopupMenu(this, anchor).apply {
            menu.add(R.string.report_content)
            setOnMenuItemClickListener {
                startActivity(Intent(this@contentReportMenu, ContentReportActivity::class.java)
                    .putExtra("source", source.name)
                    .putExtra("excerpt", excerpt)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }
        }.show()
    }
    return anchor
}

/** The unexported form never sends the current output unless the user actively includes it. */
class ContentReportActivity : Activity() {
    private lateinit var reportId: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        reportId = savedInstanceState?.getString("reportId") ?: UUID.randomUUID().toString()
        val endpoint = reportEndpoint(BuildConfig.CONTENT_REPORT_URL)
        val source = ReportSource.entries.firstOrNull { it.name == intent.getStringExtra("source") }
        val excerpt = intent.getStringExtra("excerpt")?.takeIf { it.isNotBlank() && it.length <= 1500 }
        if (endpoint == null || source == null || excerpt == null) {
            finish()
            return
        }
        val reasons = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            for (reason in ReportReason.entries) addView(RadioButton(context).apply {
                id = reason.ordinal + 1
                setText(reason.label)
                minimumHeight = dp(44)
            })
            check(ReportReason.HARMFUL.ordinal + 1)
        }
        val include = CheckBox(this).apply {
            setText(R.string.report_include_text)
            isChecked = false
            isSaveEnabled = false
        }
        val preview = prose(excerpt, ink, 14).apply {
            visibility = android.view.View.GONE
            isSaveEnabled = false
        }
        include.setOnCheckedChangeListener { _, checked ->
            preview.visibility = if (checked) android.view.View.VISIBLE else android.view.View.GONE
        }
        val content = ScrollView(this).apply {
            addView(column().apply {
                pad(22, 8)
                put(prose(getString(R.string.report_explanation)), top = 8)
                put(reasons, top = 8)
                put(include, top = 8)
                put(preview, top = 8)
            })
        }
        val review = AlertDialog.Builder(this)
            .setTitle(R.string.report_content)
            .setView(content)
            .setNegativeButton(R.string.home_cancel) { _, _ -> finish() }
            .setPositiveButton(R.string.report_send, null)
            .create()
        review.setOnCancelListener { finish() }
        review.show()
        val send = review.getButton(AlertDialog.BUTTON_POSITIVE)
        send.setOnClickListener {
            val reason = ReportReason.entries[reasons.checkedRadioButtonId - 1]
            val includedText = excerpt.takeIf { include.isChecked }
            val payload = reportPayload(reportId, source, reason, includedText).toString().toByteArray()
            send.isEnabled = false
            Thread {
                val accepted = runCatching { sendReport(endpoint, payload) }.getOrDefault(false)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        toast(getString(if (accepted) R.string.report_sent else R.string.report_failed))
                        if (accepted) finish() else send.isEnabled = true
                    }
                }
            }.start()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("reportId", reportId)
        super.onSaveInstanceState(outState)
    }

    private fun sendReport(endpoint: URI, payload: ByteArray): Boolean {
        val connection = endpoint.toURL().openConnection() as HttpsURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            connection.responseCode == 201
        } finally {
            connection.disconnect()
        }
    }
}
