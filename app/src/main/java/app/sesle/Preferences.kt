package app.sesle

import android.content.Context
import app.sesle.speech.Model
import app.sesle.speech.RouterRoute
import app.sesle.speech.validRouterEditor
import app.sesle.speech.Provider
import app.sesle.speech.Style
import app.sesle.speech.SpokenLanguage
import app.sesle.speech.validWorker
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

internal data class RouterOptions(
    val route: RouterRoute = RouterRoute.AUTO,
    val editor: String = Model.OR_TURBO.editor
)

internal data class WritingRoute(
    val model: Model, val worker: String?, val credentialVersion: String?, val router: RouterOptions?
)

/** The API credential is user-supplied. Only ciphertext and a fresh IV enter preferences. */
class Preferences(context: Context) {
    private val settings = context.getSharedPreferences("local", Context.MODE_PRIVATE)
    private val app = context.applicationContext
    var bubbleSize: Int
        get() = settings.getInt("size", 2).coerceIn(0, 3)
        set(value) { settings.edit().putInt("size", value.coerceIn(0, 3)).apply() }
    var shrink: Boolean
        get() = settings.getBoolean("shrink", true)
        set(value) { settings.edit().putBoolean("shrink", value).apply() }
    var shrinkToDot: Boolean
        get() = settings.getBoolean("dot", false)
        set(value) { settings.edit().putBoolean("dot", value).apply() }
    var shrinkSearch: Boolean
        get() = settings.getBoolean("search", true)
        set(value) { settings.edit().putBoolean("search", value).apply() }
    var opacity: Int
        get() = settings.getInt("opacity", 85).coerceIn(30, 100)
        set(value) { settings.edit().putInt("opacity", value.coerceIn(30, 100)).apply() }

    fun style(group: Group): Style = Style.choices(group).firstOrNull {
        it.name == settings.getString("style_${group.name}", null)
    } ?: Style.FORMAL
    fun setStyle(group: Group, style: Style) {
        require(style in Style.choices(group))
        settings.edit().putString("style_${group.name}", style.name).apply()
    }
    fun styleFor(packageName: String?) = style(Group.forPackage(app, packageName))
    var cleanup: Boolean
        get() = settings.getBoolean("cleanup", true)
        set(value) { settings.edit().putBoolean("cleanup", value).apply() }
    var spokenLanguage: SpokenLanguage
        get() {
            val stored = settings.getString("spokenLanguage", null)
            if (stored == null && !settings.getBoolean("auto", true)) return SpokenLanguage.TURKISH
            return SpokenLanguage.entries.firstOrNull { it.name == stored } ?: SpokenLanguage.AUTO
        }
        set(value) { settings.edit().putString("spokenLanguage", value.name).remove("auto").apply() }
    var consent: Boolean
        get() = settings.getBoolean("bubble", false)
        set(value) { settings.edit().putBoolean("bubble", value).apply() }
    var leftSide: Boolean
        get() = settings.getBoolean("left", false)
        set(value) { settings.edit().putBoolean("left", value).apply() }
    var heightFraction: Float
        get() = settings.getFloat("height", .80f)
        set(value) { settings.edit().putFloat("height", value).apply() }
    var model: Model
        get() = when (val name = settings.getString("model", null)) {
            "OPENAI_MINI" -> Model.OPENAI_FULL
            // Keep the saved Worker connection, but require v2 verification before the first upload.
            "EDGE_TURBO", "EDGE_FULL" -> Model.CF_TURBO
            else -> Model.entries.firstOrNull { it.name == name } ?: Model.TURBO
        }
        set(value) { settings.edit().putString("model", value.name).apply() }
    val workerUrl get() = settings.getString("workerUrl", null)
    val hasKey get() = connected(model)

    internal val routerOptions get() = RouterOptions(
        RouterRoute.entries.firstOrNull { it.name == settings.getString("routerRoute", null) } ?: RouterRoute.AUTO,
        settings.getString("routerEditor", null)?.takeIf { validRouterEditor(it) } ?: Model.OR_TURBO.editor
    )

    // Revisions must not follow a change of editor, routing choice, key or Worker host.
    internal val writingRoute get() = model.let { selected ->
        WritingRoute(selected, workerUrl.takeIf { selected.worker }, settings.getString(selected.provider.slot.iv, null),
            if (selected.provider == Provider.OPENROUTER) routerOptions else null)
    }

    internal val needsWorkerUpdate get() = connected(Provider.WORKER) && !settings.contains("workerV2Model")

    fun connected(choice: Model) = connected(choice.provider) &&
        (!choice.worker || settings.getString("workerV2Model", null) == choice.name)
    fun connected(provider: Provider) = settings.contains(provider.slot.secret) &&
        (provider != Provider.WORKER || workerUrl != null)

    // Never replay a saved Worker token to a different origin, even during verification.
    internal fun canReuse(provider: Provider, host: String?): Boolean = connected(provider) && when (provider) {
        Provider.WORKER -> host != null && host == workerUrl
        Provider.OPENROUTER -> host == null
        else -> false
    }

    internal fun saveVerified(choice: Model, key: String, host: String?, router: RouterOptions?, activate: Boolean) {
        val provider = choice.provider
        require((provider == Provider.OPENROUTER) == (router != null))
        require(router == null || validRouterEditor(router.editor))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, DeviceKeys.get(ALIAS))
        provider.associatedData(host)?.let { cipher.updateAAD(it) }
        val bytes = cipher.doFinal(key.toByteArray())
        val edit = settings.edit()
        if (host != null) edit.putString("workerUrl", host).putString("workerV2Model", choice.name)
        if (router != null) edit.putString("routerRoute", router.route.name).putString("routerEditor", router.editor)
        if (activate) edit.putString("model", choice.name)
        val slot = provider.slot
        check(edit.putString(slot.secret, Base64.encodeToString(bytes, Base64.NO_WRAP))
            .putString(slot.iv, Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).commit())
    }

    fun readKey(provider: Provider, host: String?): String {
        val slot = provider.slot
        val data = Base64.decode(requireNotNull(settings.getString(slot.secret, null)), Base64.NO_WRAP)
        val iv = Base64.decode(requireNotNull(settings.getString(slot.iv, null)), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, DeviceKeys.get(ALIAS), GCMParameterSpec(128, iv))
        provider.associatedData(host)?.let { cipher.updateAAD(it) }
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    fun forget(provider: Provider) {
        val edit = settings.edit().remove(provider.slot.secret).remove(provider.slot.iv)
        if (provider == Provider.WORKER) edit.remove("workerUrl").remove("workerV2Model")
        if (provider == Provider.OPENROUTER) edit.remove("routerRoute").remove("routerEditor")
        edit.apply()
        if (Provider.entries.none { settings.contains(it.slot.secret) }) {
            runCatching { DeviceKeys.delete(ALIAS) }
        }
    }

    // Retain the original Keystore alias and Groq/Worker slots when upgrading from 0.4.
    private companion object { const val ALIAS = "sesle.personal.groq" }
}

private data class KeySlot(val secret: String, val iv: String)
private val Provider.slot get() = when (this) {
    Provider.GROQ -> KeySlot("secret", "iv")
    Provider.WORKER -> KeySlot("workerSecret", "workerIv")
    Provider.GEMINI -> KeySlot("geminiSecret", "geminiIv")
    Provider.OPENROUTER -> KeySlot("routerSecret", "routerIv")
    Provider.OPENAI -> KeySlot("openaiSecret", "openaiIv")
}

internal fun Provider.associatedData(host: String?): ByteArray? {
    require((this == Provider.WORKER) == (host != null) && (host == null || validWorker(host)))
    return when (this) {
        Provider.GROQ -> null
        Provider.WORKER -> requireNotNull(host).toByteArray()
        else -> "Sesle/$name".toByteArray()
    }
}

internal fun Style.Companion.choices(group: Group) = listOf(
    Style.FORMAL, Style.CASUAL, if (group == Group.PERSONAL) Style.VERY_CASUAL else Style.EXCITED
)
