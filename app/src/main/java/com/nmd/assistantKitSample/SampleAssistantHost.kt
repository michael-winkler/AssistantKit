package com.nmd.assistantKitSample

import android.content.res.Resources
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import com.nmd.assistantkit.core.AssistantCatalogSource
import com.nmd.assistantkit.core.AssistantCommand
import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantDetailGroup
import com.nmd.assistantkit.core.AssistantDetailRow
import com.nmd.assistantkit.core.AssistantExecution.Flow
import com.nmd.assistantkit.core.AssistantExecution.Run
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantIndexBuilder
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.core.AssistantWordGroup.CANCEL
import com.nmd.assistantkit.core.AssistantWordGroup.CREATE
import com.nmd.assistantkit.core.assistantCatalog
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.text.UiText

/** The jobs the demo can carry out. An enum keeps the ids in one place. */
enum class SampleJob { NOTE_COUNT, NOTE_CREATE, REMINDER_CREATE, REMINDER_CLEAR }

/** The symbols of the demo's skills. The history stores them by their key. */
object SampleIcons {
    val NOTES = AssistantIcon("NOTES", Icons.AutoMirrored.Outlined.StickyNote2)
    val REMINDERS = AssistantIcon("REMINDERS", Icons.Outlined.Alarm)
    val SETTINGS = AssistantIcon("SETTINGS", Icons.Outlined.Settings)
}

/** Everything the demo can do, written down once. */
object SampleCatalog : AssistantCatalogSource {

    val commands: List<AssistantCommand> = assistantCatalog<SampleRoute, Nothing> {
        feature(
            id = "notes",
            titleRes = R.string.screen_notes,
            descriptionRes = R.string.notes_desc,
            keywordsRes = R.string.notes_keys,
            trainingRes = R.string.notes_training,
            icon = SampleIcons.NOTES,
            route = SampleRoute.NOTES,
            categoryRes = R.string.category_notes,
            requiresBackend = false
        ) {
            action(
                id = "note_count",
                titleRes = R.string.note_count_title,
                descriptionRes = R.string.note_count_desc,
                keywordsRes = R.string.note_count_keys,
                trainingRes = R.string.note_count_training,
                exampleRes = R.string.note_count_example,
                execution = Run(SampleJob.NOTE_COUNT),
                isStarter = true
            )
            action(
                id = "note_create",
                titleRes = R.string.note_create_title,
                descriptionRes = R.string.note_create_desc,
                keywordsRes = R.string.note_create_keys,
                trainingRes = R.string.note_create_training,
                exampleRes = R.string.note_create_example,
                execution = Flow(SampleJob.NOTE_CREATE) { NoteCreateFlow() },
                verbs = setOf(CREATE),
                isStarter = true
            )
        }
        feature(
            id = "reminders",
            titleRes = R.string.screen_reminders,
            descriptionRes = R.string.reminders_desc,
            keywordsRes = R.string.reminders_keys,
            trainingRes = R.string.reminders_training,
            icon = SampleIcons.REMINDERS,
            route = SampleRoute.REMINDERS,
            categoryRes = R.string.category_reminders,
            requiresBackend = false
        ) {
            action(
                id = "reminder_create",
                titleRes = R.string.reminder_create_title,
                descriptionRes = R.string.reminder_create_desc,
                keywordsRes = R.string.reminder_create_keys,
                trainingRes = R.string.reminder_create_training,
                exampleRes = R.string.reminder_create_example,
                execution = Flow(SampleJob.REMINDER_CREATE) { ReminderCreateFlow() },
                verbs = setOf(CREATE),
                isStarter = true
            )
            action(
                id = "reminder_clear",
                titleRes = R.string.reminder_clear_title,
                descriptionRes = R.string.reminder_clear_desc,
                keywordsRes = R.string.reminder_clear_keys,
                trainingRes = R.string.reminder_clear_training,
                // Takes something away: the assistant always asks before it runs.
                execution = Run(SampleJob.REMINDER_CLEAR, destroys = true),
                verbs = setOf(CANCEL)
            )
        }
        feature(
            id = "settings",
            titleRes = R.string.screen_settings,
            descriptionRes = R.string.settings_desc,
            keywordsRes = R.string.settings_keys,
            trainingRes = R.string.settings_training,
            icon = SampleIcons.SETTINGS,
            route = SampleRoute.SETTINGS,
            categoryRes = R.string.category_app,
            requiresBackend = false
        )
    }

    override val skills: List<AssistantSkill> = commands.map { it.skill }

    override val starters: List<AssistantSkill> = skills.filter { it.isStarter }

    override fun byId(id: String): AssistantSkill? = skills.firstOrNull { it.id == id }

    override fun byJob(job: String): AssistantSkill? = skills.firstOrNull { it.job == job }

    override fun byModule(module: Any): List<AssistantSkill> = skills.filter { it.module == module }

    fun flowFor(job: String): AssistantFlow? =
        commands.firstOrNull { it.skill.job == job }?.createFlow?.invoke()
}

/** The seam between the demo app and the assistant. */
object SampleAssistantHost : AssistantHost {

    override val catalog: AssistantCatalogSource = SampleCatalog

    override fun buildIndex(resources: Resources): AssistantIndex =
        AssistantIndexBuilder.build(resources = resources, commands = SampleCatalog.commands)

    override suspend fun runJob(job: String, query: String): AssistantJobResult =
        when (SampleJob.entries.firstOrNull { it.name == job }) {
            SampleJob.NOTE_COUNT -> AssistantJobResult(
                success = true,
                text = UiText.PluralResource(R.plurals.note_count_result, SampleStore.notes.size, SampleStore.notes.size),
                route = SampleRoute.NOTES
            )

            SampleJob.REMINDER_CLEAR -> {
                val cleared = SampleStore.reminders.toList()
                SampleStore.reminders.clear()
                AssistantJobResult(
                    success = true,
                    text = UiText.StringResource(R.string.reminder_clear_done),
                    route = SampleRoute.REMINDERS,
                    undo = {
                        SampleStore.reminders.addAll(0, cleared)
                        AssistantJobResult(success = true, text = UiText.StringResource(R.string.reminder_clear_undone), route = SampleRoute.REMINDERS)
                    }
                )
            }

            else -> AssistantJobResult(success = false, text = UiText.StringResource(R.string.job_unknown))
        }

    override fun flowFor(job: String): AssistantFlow? = SampleCatalog.flowFor(job)

    /** "Notizen" answers with the offer to open them and the first notes under it. */
    override suspend fun preview(skill: AssistantSkill): AssistantDetail? {
        if (skill.route != SampleRoute.NOTES) return null

        return AssistantDetail(
            title = UiText.StringResource(skill.titleRes),
            route = SampleRoute.NOTES,
            groups = listOf(
                AssistantDetailGroup(
                    rows = SampleStore.notes.map { note ->
                        AssistantDetailRow(
                            label = UiText.DynamicString(note),
                            value = UiText.DynamicString(""),
                            route = SampleRoute.NOTES
                        )
                    }
                )
            )
        )
    }

    override fun userFirstName(): String = "Alex"
}