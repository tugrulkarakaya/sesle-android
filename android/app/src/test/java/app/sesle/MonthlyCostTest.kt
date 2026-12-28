package app.sesle

import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.WritingRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MonthlyCostTest {
    private val groq = WritingRoute(Provider.GROQ, "openai/gpt-oss-20b")
    private val large = WritingRoute(Provider.GROQ, "openai/gpt-oss-120b")
    private val worker = WritingRoute(Provider.WORKER, "@cf/openai/gpt-oss-20b")
    private val workerLarge = WritingRoute(Provider.WORKER, "@cf/openai/gpt-oss-120b")

    private fun all(model: Model, text: WritingRoute = WritingRoute(model.provider, model.editor)) =
        estimateCost(model, text, text, text)

    private fun checkPrice(
        cost: MonthlyCost, low: Double, high: Double = low, neurons: Double = 0.0, unknown: Boolean = false
    ) {
        assertEquals(low, cost.low, 1e-8)
        assertEquals(high, cost.high, 1e-8)
        assertEquals(neurons, cost.cloudflareDaily, 1e-8)
        assertEquals(unknown, cost.unknown)
    }

    @Test fun directSpeechAndAllWritingOperationsHaveIndependentCosts() {
        checkPrice(all(Model.TURBO), 0.9012)
        checkPrice(all(Model.FULL, large), 2.2527)
        checkPrice(all(Model.OPENAI_FULL), 4.305)
        checkPrice(estimateCost(Model.TURBO, null, groq, groq), 0.7197)
        val sonnet = WritingRoute(Provider.ANTHROPIC, "claude-sonnet-5-6")
        checkPrice(estimateCost(Model.TURBO, groq, large, sonnet), 1.94835)
    }

    @Test fun openRouterSpansSpeechEndpointsAndUsesItsOwnWritingRates() {
        val router = groq.copy(provider = Provider.OPENROUTER)
        checkPrice(all(Model.OR_TURBO, router), 0.25092, 0.6711)
        checkPrice(all(Model.OR_FULL, large.copy(provider = Provider.OPENROUTER)), 0.6102, 1.8702)
        checkPrice(all(Model.TURBO, router), 0.6711)
        checkPrice(all(Model.TURBO, router.copy(id = "openai/gpt-6-luna")), 0.855)
    }

    @Test fun nativeAndRoutedClaudeIdsUseTheSameShortPromptRates() {
        checkPrice(all(Model.TURBO, WritingRoute(Provider.ANTHROPIC, "claude-haiku-5-5")), 0.855)
        checkPrice(all(Model.TURBO, WritingRoute(Provider.OPENROUTER, "anthropic/claude-haiku-5.5")), 0.855)
        checkPrice(all(Model.TURBO, WritingRoute(Provider.ANTHROPIC, "claude-sonnet-5-6")), 5.7)
        checkPrice(all(Model.TURBO, WritingRoute(Provider.OPENROUTER, "anthropic/claude-sonnet-5.6")), 5.7)
    }

    @Test fun whisperAndBothWorkerEditorsDrawOnOneDailyAllowance() {
        checkPrice(all(Model.CF_DIRECT), 0.0, 0.78264021, 2371.637)
        checkPrice(all(Model.CF_DIRECT, workerLarge.copy(provider = Provider.CLOUDFLARE)), 0.0, 1.08413514, 3285.258)
        checkPrice(all(Model.CF_TURBO), 0.0, 0.78264021, 2371.637)
        checkPrice(all(Model.CF_TURBO, workerLarge), 0.0, 1.08413514, 3285.258)
        checkPrice(estimateCost(Model.CF_TURBO, worker, workerLarge, workerLarge), 0.0, 0.90413829, 2739.813)
        checkPrice(all(Model.CF_TURBO, groq), 0.3012, 0.762837, 1398.9)
    }

    @Test fun scribeChargesRemainEvenWhenWorkersAiWritingFitsTheFreeAllowance() {
        checkPrice(all(Model.SCRIBE), 2.9997, 3.32070321, 972.737)
        checkPrice(all(Model.LIVE), 3.30, 3.62100321, 972.737)
    }

    @Test fun geminiIncludesAudioInstructionsAndTranscriptsEvenWithEditingOff() {
        checkPrice(all(Model.GEMINI_LITE), 2.0574)
        checkPrice(all(Model.GEMINI_FLASH), 4.0185, 8.037)
        checkPrice(estimateCost(Model.GEMINI_FLASH, null, groq, groq), 2.2257, 4.3317)
        checkPrice(all(Model.TURBO, WritingRoute(Provider.GEMINI, "gemini-3.8-flash")), 2.5125, 4.425)
    }

    @Test fun unpricedCustomEditorsPreserveKnownSubtotalsAndSetWarning() {
        val custom = WritingRoute(Provider.OPENROUTER, "vendor/custom")
        checkPrice(all(Model.OR_FULL, custom), 0.405, 1.665, unknown = true)
        checkPrice(estimateCost(Model.CF_TURBO, null, custom, groq), 0.05985, 0.521487, 1398.9, true)
    }

    @Test fun everyCurrentPresetHasPublishedRates() {
        for (model in Model.entries) assertFalse(model.name, all(model).unknown)
        for (provider in Provider.entries) {
            for (route in provider.writers) assertFalse(route.id, all(Model.TURBO, route).unknown)
        }
    }
}
