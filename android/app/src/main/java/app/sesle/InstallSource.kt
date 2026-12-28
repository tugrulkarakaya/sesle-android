package app.sesle

import android.content.Context
import android.content.pm.PackageManager
import com.google.android.gms.tasks.Tasks
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import java.util.concurrent.TimeUnit

internal enum class InstallSource(val title: String) {
    PLAY("Google Play"), GITHUB("GitHub");

    companion object {
        fun fromInstaller(installer: String?) =
            if (installer == "com.android.vending") PLAY else GITHUB
    }
}

internal fun Context.installSource(): InstallSource {
    val installer = runCatching { packageManager.getInstallSourceInfo(packageName).installingPackageName }.getOrNull()
    return InstallSource.fromInstaller(installer)
}

/** Called only by the serial update worker. Play decides eligibility for the current account and track. */
internal fun Context.playVersion(): Int {
    val task = AppUpdateManagerFactory.create(applicationContext).appUpdateInfo
    val info = Tasks.await(task, 10, TimeUnit.SECONDS)
    return eligiblePlayVersion(info.updateAvailability(), info.availableVersionCode())
}

internal fun eligiblePlayVersion(availability: Int, code: Int): Int = when (availability) {
    UpdateAvailability.UPDATE_NOT_AVAILABLE -> 0
    UpdateAvailability.UPDATE_AVAILABLE, UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
        code.also { require(it > 0) }
    else -> error("Play could not determine update availability")
}

internal data class AppUpdate(
    val url: String, val build: Int, val version: String? = null, val apkUrl: String? = null
) {
    val id get() = version?.let { "github-$it" } ?: "play-$build"
    fun title(context: Context) = context.getString(R.string.update_available) + (version?.let { " · $it" } ?: "")
}

// Public signing certificate of GitHub APKs starting at 0.14.0. Play uses its own signing key.
internal fun Context.matchesPublicApk(): Boolean {
    val digest = "4da37b2b67e241b246a0c7a4c7115871f176573d3a641bc0f3fd6c9ee48fd751"
    return packageName == "app.sesle" && runCatching {
        val bytes = digest.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        packageManager.hasSigningCertificate(packageName, bytes, PackageManager.CERT_INPUT_SHA256)
    }.getOrDefault(false)
}
