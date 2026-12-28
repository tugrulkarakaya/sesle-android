package app.sesle

import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.WritingRoute
import org.junit.Assert.*
import org.junit.Test

class ModelPlanTest {
    private val groq = ModelPlan(Model.TURBO, RouterOptions(), emptyMap())

    @Test fun aRecordingChoosesAtMostOneWritingTask() {
        for (cleanup in listOf(true, false)) {
            assertEquals(WritingTask.COMPOSE, writingTask(true, false, cleanup))
            assertEquals(WritingTask.REVISE, writingTask(true, true, cleanup))
            for (draft in listOf(false, true)) {
                assertEquals(if (cleanup) WritingTask.EDIT else null, writingTask(false, draft, cleanup))
            }
        }
    }

    @Test fun automaticRevisionsSelectTheLargerWriterOnTheSameServiceOnlyWhenSupported() {
        for (speech in Model.entries) {
            val plan = groq.copy(speech = speech)
            for (task in listOf(WritingTask.EDIT, WritingTask.COMPOSE)) {
                assertEquals(WritingRoute(speech.provider, speech.editor), plan.writer(task))
                assertNull(plan.separateWriter(task))
            }
            val id = when (speech.provider) {
                Provider.OPENROUTER, Provider.GROQ -> "openai/gpt-oss-120b"
                Provider.CLOUDFLARE -> "@cf/openai/gpt-oss-120b"
                else -> speech.editor
            }
            val expected = WritingRoute(speech.provider, id)
            assertEquals(expected, plan.writer(WritingTask.REVISE))
            assertEquals(expected.takeIf { id != speech.editor }, plan.separateWriter(WritingTask.REVISE))
            if (speech.worker) {
                val upgraded = plan.copy(workerHasLarge = true)
                assertEquals(WritingRoute(Provider.WORKER, WORKER_LARGE), upgraded.separateWriter(WritingTask.REVISE))
            }
        }
    }

    @Test fun revisionOverridesAndExplicitOpenRouterPresetsAreHonored() {
        val small = WritingRoute(Provider.GROQ, Model.TURBO.editor)
        val pinned = groq.withWriter(WritingTask.REVISE, small)
        assertEquals(small, pinned.writer(WritingTask.REVISE))
        assertNull(pinned.separateWriter(WritingTask.REVISE))
        val switched = pinned.copy(speech = Model.OR_TURBO, router = RouterOptions(editor = "sample/custom"))
        assertEquals(small, switched.separateWriter(WritingTask.REVISE))
        val automatic = switched.withWriter(WritingTask.REVISE, null)
        for (task in WritingTask.entries) {
            assertEquals(WritingRoute(Provider.OPENROUTER, "sample/custom"), automatic.writer(task))
            assertNull(automatic.separateWriter(task))
        }
    }

    @Test fun costIncludesTheActualRevisionModelEvenWithSmartEditingOff() {
        assertEquals(0.9582, groq.cost(true).high, 1e-8)
        assertEquals(0.7767, groq.cost(false).high, 1e-8)
        val small = WritingRoute(Provider.GROQ, Model.TURBO.editor)
        assertEquals(0.9012, groq.withWriter(WritingTask.REVISE, small).cost(true).high, 1e-8)
        val router = groq.copy(speech = Model.OR_TURBO)
        assertEquals(0.27822, router.cost(true).low, 1e-8)
        assertEquals(0.6984, router.cost(true).high, 1e-8)
    }
}
