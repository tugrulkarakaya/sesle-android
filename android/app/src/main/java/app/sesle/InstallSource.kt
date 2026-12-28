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

internal data class AppUpdate(val url: String, val version: String? = null) {
    fun title(context: Context) = context.getString(R.string.update_available) + (version?.let { " · $it" } ?: "")
}

// Public signing certificate of the official app.sesle APK distributed on GitHub and Google Play.
internal fun Context.matchesPublicApk(): Boolean {
    val digest = "76ceaa5c784d7c2baa337ffb5db6b67513db2bf5b484c4181e3edab4c66d6618"
    return packageName == "app.sesle" && runCatching {
        val bytes = digest.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        packageManager.hasSigningCertificate(packageName, bytes, PackageManager.CERT_INPUT_SHA256)
    }.getOrDefault(false)
}
