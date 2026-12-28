package app.sesle

import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.WritingRoute

/** Monthly USD. If unknown is true, low and high cover only the known components. */
internal data class MonthlyCost(
    val low: Double,
    val high: Double,
    val unknown: Boolean,
    val cloudflareDaily: Double
)

private const val DAYS = 30
private const val MINUTES = 30
private const val DICTATIONS = 50
private const val COMPOSITIONS = 5
private const val REVISIONS = 5
private const val FREE_NEURONS = 10_000
private const val USD_PER_NEURON = 0.011 / 1_000

private data class TokenRate(val input: Double, val output: Double) {
    fun cost(inputs: Int, outputs: Int) = (inputs * input + outputs * output) / 1_000_000
}

// Price snapshot, December 26, 2026. See docs/models.md for sources and assumptions.
// Pin rates to exact provider/model pairs so a new preset cannot inherit an unrelated price.
private val flash = WritingRoute(Provider.GEMINI, "gemini-3.8-flash")
private val januaryFlash = TokenRate(1.50, 7.50)
private val dollarsPerMillion = mapOf(
    WritingRoute(Provider.GROQ, "openai/gpt-oss-20b") to TokenRate(0.17, 0.36),
    WritingRoute(Provider.GROQ, "openai/gpt-oss-120b") to TokenRate(0.33, 0.71),
    WritingRoute(Provider.OPENROUTER, "openai/gpt-oss-20b") to TokenRate(0.03, 0.13),
    WritingRoute(Provider.OPENROUTER, "openai/gpt-oss-120b") to TokenRate(0.09, 0.36),
    WritingRoute(Provider.OPENROUTER, "openai/gpt-6-luna") to TokenRate(0.10, 0.50),
    WritingRoute(Provider.OPENROUTER, "anthropic/claude-haiku-5.5") to TokenRate(0.10, 0.50),
    WritingRoute(Provider.OPENROUTER, "anthropic/claude-sonnet-5.6") to TokenRate(2.00, 10.00),
    WritingRoute(Provider.ANTHROPIC, "claude-haiku-5-5") to TokenRate(0.10, 0.50),
    WritingRoute(Provider.ANTHROPIC, "claude-sonnet-5-6") to TokenRate(2.00, 10.00),
    WritingRoute(Provider.OPENAI, "gpt-6-luna") to TokenRate(0.10, 0.50),
    WritingRoute(Provider.GEMINI, "gemini-3.5-flash-lite") to TokenRate(0.30, 2.50),
    flash to TokenRate(0.75, 3.75)
)
private val neuronsPerMillion = mapOf(
    WritingRoute(Provider.WORKER, "@cf/openai/gpt-oss-20b") to TokenRate(18_182.0, 27_273.0),
    WritingRoute(Provider.WORKER, "@cf/openai/gpt-oss-120b") to TokenRate(31_818.0, 68_182.0)
)

/** Fixed daily workload. Uses no recordings, account data or credentials. */
internal fun estimateCost(
    model: Model,
    editing: WritingRoute?,
    compose: WritingRoute,
    revise: WritingRoute
): MonthlyCost {
    val catalog = UpdateCatalog.active
    var low = 0.0
    var high = 0.0
    var neurons = 0.0
    var unknown = false

    fun addUsd(minimum: Double, maximum: Double = minimum) {
        low += minimum
        high += maximum
    }

    fun addTokens(route: WritingRoute, inputs: Int, outputs: Int) {
        val rate = if (route.provider == Provider.OPENROUTER && catalog != null) {
            catalog.writers[route.id]?.let { TokenRate(it.first, it.second) }
        } else dollarsPerMillion[route]
        val workerRate = neuronsPerMillion[if (route.provider == Provider.CLOUDFLARE)
            route.copy(provider = Provider.WORKER) else route]
        when {
            workerRate != null -> neurons += workerRate.cost(inputs, outputs)
            rate != null -> {
                val upper = if (route == flash) januaryFlash else rate
                addUsd(rate.cost(inputs, outputs), upper.cost(inputs, outputs))
            }
            else -> unknown = true
        }
    }

    val hours = MINUTES / 60.0
    val source = if (model.worker) "Cloudflare" else model.provider.title
    val audioRate = catalog?.audio?.get("$source/${model.id}")
    if (audioRate != null && model != Model.CF_DIRECT && model != Model.CF_TURBO &&
        model.provider != Provider.GEMINI) {
        addUsd(hours * audioRate.first, hours * audioRate.second)
    } else when (model) {
        Model.TURBO -> addUsd(hours * 0.040)
        Model.FULL -> addUsd(hours * 0.111)
        Model.OR_TURBO -> addUsd(hours * 0.011988, hours * 0.040)
        Model.OR_FULL -> addUsd(hours * 0.027, hours * 0.111)
        Model.OPENAI_FULL -> addUsd(MINUTES * 0.0045)
        Model.SCRIBE -> addUsd(MINUTES * 0.003333)
        Model.LIVE -> addUsd(hours * 0.22)
        Model.CF_DIRECT, Model.CF_TURBO -> neurons += MINUTES * 46.63
        Model.GEMINI_LITE, Model.GEMINI_FLASH -> {
            val recordings = DICTATIONS + COMPOSITIONS + REVISIONS
            addTokens(WritingRoute(model.provider, model.id), MINUTES * 1_920 + recordings * 100, MINUTES * 200)
        }
    }
    if (editing != null) addTokens(editing, DICTATIONS * 500, DICTATIONS * 100)
    addTokens(compose, COMPOSITIONS * 1_500, COMPOSITIONS * 400)
    addTokens(revise, REVISIONS * 1_500, REVISIONS * 400)

    // All Workers AI operations draw on the same daily allocation. Scribe uses separate billing.
    addUsd((neurons - FREE_NEURONS).coerceAtLeast(0.0) * USD_PER_NEURON, neurons * USD_PER_NEURON)
    return MonthlyCost(low * DAYS, high * DAYS, unknown, neurons)
}
