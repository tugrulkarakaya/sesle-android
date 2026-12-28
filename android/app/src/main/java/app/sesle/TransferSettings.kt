package app.sesle

import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.RouterRoute
import app.sesle.speech.SpokenLanguage
import app.sesle.speech.Style
import app.sesle.speech.WritingRoute
import app.sesle.speech.checkKey
import app.sesle.speech.validRouterEditor
import app.sesle.speech.validWorker
import org.json.JSONObject

/** A portable allowlist, independent of UI, privacy decisions, permissions and sync state. */
internal data class TransferSettings(
    val speech: Model, val router: RouterOptions, val writers: Map<WritingTask, WritingRoute>,
    val smart: Boolean, val language: SpokenLanguage, val tones: Map<Group, Style>
) {
    fun encode() = JSONObject().put("speech", speech.name).put("priority", router.route.name)
        .put("editor", router.editor).put("smart", smart).put("language", language.code.orEmpty())
        .put("tones", JSONObject(tones.mapKeys { it.key.name }.mapValues { it.value.name }))
        .put("writers", JSONObject(writers.mapKeys { it.key.name }.mapValues { (_, route) ->
            JSONObject().put("provider", route.provider.name).put("model", route.id)
        }))

    companion object {
        fun from(prefs: Preferences) = TransferSettings(prefs.model, prefs.routerOptions, prefs.plan.pinned,
            prefs.cleanup, prefs.spokenLanguage, Group.entries.associateWith(prefs::style))

        fun decode(doc: JSONObject): TransferSettings {
            val writers = doc.getJSONObject("writers")
            val tones = doc.getJSONObject("tones")
            return TransferSettings(Model.valueOf(doc.getString("speech")),
                RouterOptions(RouterRoute.valueOf(doc.getString("priority")),
                    doc.getString("editor").also { require(validRouterEditor(it)) }),
                writers.keys().asSequence().associate { name ->
                    val route = writers.getJSONObject(name)
                    WritingTask.valueOf(name) to WritingRoute(Provider.valueOf(route.getString("provider")),
                        route.getString("model")).also { require(it.valid) }
                }, doc.get("smart") as Boolean,
                SpokenLanguage.entries.single { it.code.orEmpty() == doc.getString("language") },
                Group.entries.associateWith { group ->
                    Style.valueOf(tones.getString(group.name)).also { require(it in Style.choices(group)) }
                })
        }
    }
}

/** No data class or printable representation for user credentials. */
internal class TransferKey(val provider: Provider, val key: String, val host: String?, val writingOnly: Boolean) {
    init {
        provider.checkKey(key)
        require(if (provider == Provider.WORKER) host != null && validWorker(host) else host == null)
    }

    fun encode() = JSONObject().put("provider", provider.name).put("key", key)
        .put("host", host).put("writingOnly", writingOnly)

    companion object {
        fun decode(doc: JSONObject) = TransferKey(Provider.valueOf(doc.getString("provider")), doc.getString("key"),
            if (doc.has("host")) doc.getString("host") else null, doc.get("writingOnly") as Boolean)
    }
}
