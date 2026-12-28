package app.sesle

import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.WritingRoute

/** A translation request is part of Compose or Revise, never an extra model call. */
internal enum class WritingTask(val label: Int, val detail: Int) {
    EDIT(R.string.home_smart_edit, R.string.role_edit_detail),
    COMPOSE(R.string.compose_mode, R.string.role_compose_detail),
    REVISE(R.string.compose_revise, R.string.role_revise_detail);

    val slot get() = "writer_$name"
}

/** Each recording can trigger at most one writing request. */
internal fun writingTask(compose: Boolean, hasDraft: Boolean, cleanup: Boolean): WritingTask? = when {
    compose && hasDraft -> WritingTask.REVISE
    compose -> WritingTask.COMPOSE
    cleanup -> WritingTask.EDIT
    else -> null
}

internal const val OSS_LARGE = "openai/gpt-oss-120b"
internal const val WORKER_LARGE = "@cf/openai/gpt-oss-120b"
internal const val HAIKU = "claude-haiku-5-5"
internal const val SONNET = "claude-sonnet-5-6"
internal const val ROUTER_HAIKU = "anthropic/claude-haiku-5.5"
internal const val ROUTER_SONNET = "anthropic/claude-sonnet-5.6"

internal val Provider.writers: List<WritingRoute> get() = when (this) {
    Provider.GROQ -> listOf(Model.TURBO.editor, OSS_LARGE)
    Provider.OPENROUTER -> UpdateCatalog.active?.writers?.keys?.toList() ?: listOf(Model.OR_TURBO.editor, OSS_LARGE, "openai/gpt-6-luna",
        ROUTER_HAIKU, ROUTER_SONNET)
    Provider.ANTHROPIC -> listOf(HAIKU, SONNET)
    Provider.OPENAI -> listOf(Model.OPENAI_FULL.editor)
    Provider.GEMINI -> listOf(Model.GEMINI_LITE.id, Model.GEMINI_FLASH.id)
    Provider.CLOUDFLARE, Provider.WORKER -> listOf(Model.CF_TURBO.editor, WORKER_LARGE)
}.map { WritingRoute(this, it) }

internal val WritingRoute.modelName: String get() = when (id) {
    Model.TURBO.editor, Model.CF_TURBO.editor -> "GPT-OSS 20B"
    OSS_LARGE, WORKER_LARGE -> "GPT-OSS 120B"
    Model.OPENAI_FULL.editor, "openai/gpt-6-luna" -> "GPT-6 Luna"
    Model.GEMINI_LITE.id -> Model.GEMINI_LITE.title
    Model.GEMINI_FLASH.id -> Model.GEMINI_FLASH.title
    HAIKU, ROUTER_HAIKU -> "Claude Haiku 5.5"
    SONNET, ROUTER_SONNET -> "Claude Sonnet 5.6"
    else -> id
}

internal val WritingRoute.service: String get() = when (provider) {
    Provider.WORKER -> "Cloudflare Worker"
    Provider.ANTHROPIC -> "Anthropic"
    else -> provider.title
}

internal val WritingRoute.summary: String get() =
    when (provider) {
        Provider.GEMINI -> modelName
        Provider.ANTHROPIC -> "$service · $modelName"
        else -> "${provider.title} · $modelName"
    }

/** One audio connection plus optional, independent pins. No secrets enter this value or cost estimates. */
internal data class ModelPlan(
    val speech: Model,
    val router: RouterOptions,
    val pinned: Map<WritingTask, WritingRoute>,
    val workerHasLarge: Boolean = false
) {
    private val builtInWriter get() = WritingRoute(speech.provider, if (speech.provider == Provider.OPENROUTER)
        router.editor else speech.editor)
    // Upgrade only the standard 20B preset, never a custom OpenRouter editor or a legacy Worker.
    fun automaticWriter(task: WritingTask): WritingRoute {
        val base = builtInWriter
        if (task != WritingTask.REVISE) return base
        return when (speech.provider) {
            Provider.GROQ, Provider.OPENROUTER -> if (base.id == Model.TURBO.editor) base.copy(id = OSS_LARGE) else base
            Provider.CLOUDFLARE -> base.copy(id = WORKER_LARGE)
            Provider.WORKER -> if (workerHasLarge) base.copy(id = WORKER_LARGE) else base
            else -> base
        }
    }

    fun writer(task: WritingTask): WritingRoute = pinned[task] ?: automaticWriter(task)

    // A speech adapter already has its built-in editor. All other routes require selectWriter().
    fun separateWriter(task: WritingTask): WritingRoute? = writer(task).takeUnless { it == builtInWriter }

    fun withWriter(task: WritingTask, value: WritingRoute?) =
        copy(pinned = if (value == null) pinned - task else pinned + (task to value))

    fun cost(editing: Boolean) = estimateCost(speech, writer(WritingTask.EDIT).takeIf { editing },
        writer(WritingTask.COMPOSE), writer(WritingTask.REVISE))
}

/** Retain only credential versions for comparison. Changing any destination invalidates old drafts. */
internal data class RouteSnapshot(
    val plan: ModelPlan, val worker: String?, val credentialVersions: Map<Provider, String?>
) {
    val router get() = plan.router.takeIf { plan.speech.provider == Provider.OPENROUTER }
}
