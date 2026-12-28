package app.sesle

import android.content.Context
import android.view.View
import app.sesle.speech.*

/** Keep the active microphone route and all text destinations on one screen. */
internal fun Panels.models(): Unit {
    if (!prefs.hasKey) return setupProvider()
    panel(getString(R.string.provider_model)) {
        val plan = prefs.plan
        val back = { models() }
        val speech = plan.speech
        val speechDetail = if (speech.provider == Provider.OPENROUTER)
            getString(R.string.router_route) + " · " + getString(plan.router.route.label)
        else getString(R.string.speech_scope)
        put(stepRow(getString(R.string.role_speech), speech.title, speech.provider, speechDetail) {
            providerPicker(false, back)
        }.apply { background = shape(white, 20, rule) }, top = 10)
        put(label(getString(R.string.writing_by_task), 16, ink, true).apply {
            isAccessibilityHeading = true
        }, top = 18)
        put(prose(getString(R.string.advanced_guide), size = 14), top = 5)
        put(column().apply {
            background = shape(white, 20, rule)
            for (task in WritingTask.entries) {
                val writer = plan.writer(task)
                val status = when {
                    task == WritingTask.EDIT && !prefs.cleanup -> R.string.nav_off
                    !prefs.available(writer) -> R.string.writer_invalid
                    task in plan.pinned -> R.string.role_custom
                    else -> R.string.home_auto
                }
                if (childCount > 0) divider(62)
                val hint = when (task) {
                    WritingTask.EDIT -> R.string.edit_scope
                    WritingTask.COMPOSE -> R.string.compose_scope_short
                    WritingTask.REVISE -> R.string.revise_scope
                }
                put(stepRow(getString(task.label), writer.summary, writer.provider, getString(hint), status) {
                    chooseWriter(task, back)
                })
            }
        }, top = 10)
        put(estimateCard(plan, prefs.cleanup), top = 14)
        put(option(R.drawable.key, getString(R.string.home_api_keys), getString(R.string.home_manage_connections)) {
            connections(back)
        }.apply { background = shape(white, 18, rule) }, top = 12)
        if (plan.pinned.isNotEmpty()) {
            put(action(getString(R.string.role_reset), true) {
                panel(getString(R.string.role_reset), back) {
                    val reset = plan.copy(pinned = emptyMap())
                    explain(getString(R.string.role_reset_detail))
                    explain(writingSummary(reset, prefs.cleanup))
                    put(estimateCard(reset, prefs.cleanup, true), top = 12)
                    put(action(getString(R.string.role_default)) {
                        prefs.resetWriters()
                        home.resetError()
                        back()
                    }, top = 14)
                    put(action(getString(R.string.home_cancel), true, back), top = 8)
                }
            }, top = 10)
        }
        put(prose(getString(R.string.voice_destinations), dim, 13), top = 12)
    }
}

/** Preview the actual destinations, including overrides, before a change is applied. */
internal fun Context.writingSummary(plan: ModelPlan, cleanup: Boolean): String =
    WritingTask.entries.filter { cleanup || it != WritingTask.EDIT }.groupBy { plan.writer(it) }.entries.joinToString("\n") { (writer, tasks) ->
        val roles = tasks.joinToString(" + ") { getString(it.label) }
        val model = when {
            !writer.valid -> getString(R.string.router_id_hint)
            writer.provider == plan.speech.provider -> writer.modelName
            else -> writer.summary
        }
        "$roles · $model"
    }

private fun Context.stepRow(
    title: String, model: String, provider: Provider, hint: String, status: Int? = null, tap: () -> Unit
) = row().apply {
    pad(13, 13)
    put(providerBadge(provider), 38, 38)
    val state = status?.let { getString(it) }
    put(column().apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        put(row().apply {
            put(label(title, 16, ink, true), 0, weight = 1f)
            if (state != null) put(label(state, 12, when (status) {
                R.string.writer_invalid -> rust
                R.string.role_custom -> green
                else -> dim
            }, true).apply {
                background = shape(if (status == R.string.role_custom) mint else paper, 10)
                pad(7, 3)
                maxWidth = dp(110)
            }, WRAP, left = 5)
        })
        put(label(model, 14, if (status == R.string.nav_off) dim else green, true), top = 3)
        put(label(hint, 13, dim), top = 3)
    }, 0, weight = 1f, left = 11)
    put(icon(R.drawable.right, muted), 18, 18, left = 8)
    contentDescription = listOfNotNull(title, state, model, hint).joinToString(". ")
    press(18, tap)
}

internal fun Panels.chooseWriter(task: WritingTask, back: () -> Unit): Unit =
    panel(getString(task.label), back) {
        val plan = prefs.plan
        val here = { chooseWriter(task, back) }
        val current = plan.writer(task)
        explain(getString(task.detail))
        if (task == WritingTask.EDIT && !prefs.cleanup) {
            put(option(R.drawable.spark, getString(R.string.home_smart_edit),
                getString(R.string.cost_edit_off)) { editing(here) }.apply {
                background = shape(white, 18, rule)
            }, top = 10)
        }
        put(pickerRow(getString(R.string.role_default), plan.automaticWriter(task).summary, task !in plan.pinned,
            mark = plan.speech.provider.mark) {
            if (task !in plan.pinned) back() else reviewWriter(task, null, here, back)
        }, top = 12)
        // Show connected services first, keeping the current one at the top.
        val providers = Provider.entries.sortedBy {
            when {
                it == current.provider -> 0
                prefs.connected(it) -> 1
                else -> 2
            }
        }
        for (provider in providers) {
            val active = current.provider == provider && task in plan.pinned
            val subtitle = if (active) current.modelName
                else provider.writers.joinToString("  ·  ") { it.modelName }
            val hint = when {
                provider == Provider.OPENROUTER && !active -> getString(R.string.router_custom) + " · " + getString(R.string.router_guide)
                else -> subtitle
            }
            put(pickerRow(provider.title, hint, active, mark = provider.mark) {
                writerChoices(task, provider, here, back)
            }, top = 9)
        }
    }

private fun Panels.writerChoices(
    task: WritingTask, provider: Provider, up: () -> Unit, done: () -> Unit
): Unit = panel(getString(task.label) + " · " + provider.title, up) {
    val here = { writerChoices(task, provider, up, done) }
    val plan = prefs.plan
    explain(getString(task.detail))
    for (candidate in provider.writers) {
        val next = plan.withWriter(task, candidate)
        val caption = when {
            provider == Provider.WORKER && candidate.id == WORKER_LARGE && prefs.connected(provider) && !prefs.available(candidate) ->
                getString(R.string.writer_worker_update)
            else -> getString(R.string.cost_preview) + " · " + monthly(next, prefs.cleanup)
        }
        put(pickerRow(candidate.modelName, caption, plan.writer(task) == candidate) {
            reviewWriter(task, candidate, here, done)
        }, top = 10)
    }
    if (provider == Provider.OPENROUTER) {
        put(label(getString(R.string.router_custom), 15, ink, true), top = 16)
        val field = home.providerInput(getString(R.string.router_custom), "provider/model", false)
        val previous = plan.pinned[task]
        if (previous?.provider == provider && previous !in provider.writers) field.setText(previous.id)
        put(field, top = 8)
        put(action(getString(R.string.writer_next), true) {
            val id = field.text.toString().trim()
            if (validRouterEditor(id)) reviewWriter(task, WritingRoute(provider, id), here, done)
            else field.error = getString(R.string.router_id_error)
        }, top = 10)
    }
}

private fun Panels.reviewWriter(
    task: WritingTask, requested: WritingRoute?, up: () -> Unit, done: () -> Unit
): Unit = panel(getString(task.label), up) {
    val next = prefs.plan.withWriter(task, requested)
    val writer = next.writer(task)
    val ready = prefs.available(writer)
    val here = { reviewWriter(task, requested, up, done) }
    put(row().apply {
        background = shape(white, 18, rule)
        pad(14)
        put(providerBadge(writer.provider), 40, 40)
        put(column().apply {
            put(label(writer.summary, 16, ink, true))
            put(prose(if (requested == null) getString(R.string.role_linked) else writer.id, size = 13), top = 4)
        }, 0, weight = 1f, left = 11)
    }, top = 10)
    explain(getString(if (requested == null) R.string.automatic_scope else R.string.fixed_scope, getString(task.label)))
    put(estimateCard(next, prefs.cleanup, true), top = 12)
    if (task == WritingTask.EDIT && !prefs.cleanup) explain(getString(R.string.cost_edit_off))
    if (writer.provider == Provider.WORKER && writer.id == WORKER_LARGE && !ready && prefs.connected(Provider.WORKER)) {
        explain(getString(R.string.writer_worker_update))
        put(action(getString(R.string.writer_worker_guide), true) { home.visitGuide("cloudflare") }, top = 10)
    }
    if (!ready) explain(getString(R.string.writer_auth))
    put(action(if (ready) getString(R.string.role_apply, getString(task.label)) else getString(R.string.connect)) {
        if (ready) {
            prefs.setWriter(task, requested)
            home.resetError()
            done()
        } else key(activate = false, writing = writer, task = task, back = here, after = done)
    }, top = 16)
    put(action(getString(R.string.home_cancel), true, up), top = 8)
}

internal fun Context.composeNotice(prefs: Preferences): String {
    val plan = prefs.plan
    val first = plan.writer(WritingTask.COMPOSE)
    val next = plan.writer(WritingTask.REVISE)
    return if (first.provider == next.provider) getString(R.string.compose_provider, first.service)
        else getString(R.string.writer_split, first.service, next.service)
}
