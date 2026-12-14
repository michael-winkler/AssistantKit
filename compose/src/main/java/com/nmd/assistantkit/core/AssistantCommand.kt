package com.nmd.assistantkit.core

import androidx.annotation.StringRes
import com.nmd.assistantkit.flow.AssistantFlow

/**
 * One declaration connects language, navigation and execution.
 *
 * A [AssistantSkill] is what the rest of the module works with; a command is what the app wrote
 * down to get there. It carries the two things the skill itself has no room for: the subject
 * words its keywords are combined with, and the flow that runs it.
 *
 * @property subjectRes the feature's keywords - the nouns its verbs are attached to. An opener
 * carries its own, so that "zeig mir die Standorte" reaches the screen the noun names.
 * @property verbs the word groups this command accepts beside its subject.
 * @property createFlow a **fresh** flow per conversation; a shared one would carry the last
 * answer into the next question.
 */
data class AssistantCommand(
    val skill: AssistantSkill,
    @param:StringRes val subjectRes: Int? = null,
    val verbs: Set<AssistantWordGroup> = emptySet(),
    val createFlow: (() -> AssistantFlow)? = null
)

/**
 * What happens when a command is carried out.
 *
 * The job is a plain string, because which actions exist is the host app's business - the module
 * only hands the id back to [AssistantHost]. An app that keeps its jobs in an enum, as it should,
 * passes the constant itself and the name is taken from it.
 */
sealed interface AssistantExecution {

    val job: String

    /**
     * Runs straight away.
     *
     * @property confirms asks first - mandatory for everything that writes.
     * @property destroys takes something away; it is always asked about, whatever [confirms] says
     * (see [AssistantSkill.destroys]).
     */
    data class Run(
        override val job: String,
        val confirms: Boolean = false,
        val destroys: Boolean = false
    ) : AssistantExecution {

        constructor(job: Enum<*>, confirms: Boolean = false, destroys: Boolean = false) :
                this(job.name, confirms, destroys)
    }

    /** Asks in the conversation for what is missing, then runs. */
    data class Flow(override val job: String, val create: () -> AssistantFlow) :
        AssistantExecution {
        constructor(job: Enum<*>, create: () -> AssistantFlow) : this(job.name, create)
    }
}

/**
 * One feature of the app with the actions that belong to it.
 *
 * Its defaults are inherited by its commands - icon, module, category, route and, above all, the
 * subject words. Only an actual difference needs a declaration, which is what keeps a catalogue
 * of thirty-odd skills readable.
 *
 * @param R the host app's navigation key. The module never looks inside it (see
 * [AssistantSkill.route]); the type parameter is here so that the app's own catalogue cannot name
 * a route that does not exist.
 */
class AssistantFeature<R : Any> internal constructor(
    private val opener: AssistantSkill,
    private val defaultRoute: R,
    verbs: Set<AssistantWordGroup>
) {

    internal val commands = mutableListOf(
        AssistantCommand(opener, subjectRes = opener.keywordsRes, verbs = OPENER_VERBS + verbs)
    )

    /**
     * Another screen of the same feature. It opens; it does not act.
     *
     * @param verbs what else can be asked of the screen beside opening it - a form that files a
     * report answers to "melden" as well, because filling it in is the only thing done there.
     * @param subjectRes the nouns those verbs attach to; a form usually shares them with the list
     * it belongs to ("note" + "create"), and then names the list's keywords here.
     * @param trainingRes whole sentences that mean this screen, separated by `|` - see
     * [AssistantSkill.trainingRes]. Never inherited from the feature: its sentences mean the
     * feature, not this screen.
     */
    fun open(
        id: String,
        @StringRes titleRes: Int,
        @StringRes descriptionRes: Int,
        @StringRes keywordsRes: Int,
        route: R,
        verbs: Set<AssistantWordGroup> = emptySet(),
        @StringRes subjectRes: Int = keywordsRes,
        standsInFor: String? = null,
        @StringRes trainingRes: Int? = null
    ) {
        commands += AssistantCommand(
            opener.copy(
                id = id, titleRes = titleRes, descriptionRes = descriptionRes,
                keywordsRes = keywordsRes, route = route, isStarter = false,
                standsInFor = standsInFor, within = opener.id, trainingRes = trainingRes
            ),
            subjectRes = subjectRes,
            // Borrowed nouns are opened by their own screen - "open the notes" is the
            // list, and the form must not answer to the same phrase.
            verbs = if (subjectRes == keywordsRes) OPENER_VERBS + verbs else verbs
        )
    }

    private companion object {

        /**
         * What can be asked of a screen: to be opened.
         *
         * **Every opener used to answer to its noun and to nothing else.** Subject words were
         * handed to the matcher only for skills that *do* something, so "oeffne die Standorte"
         * carried a verb belonging to no skill at all - while a help paragraph containing the word
         * happily took the sentence. Thirty-odd screens, one obvious way of asking for each, and
         * not one of them written down anywhere.
         *
         * [AssistantWordGroup.OPEN] and not `SHOW`: showing a thing can mean its evaluation, and
         * the evaluation is a skill of its own. Opening it can only ever mean the screen.
         */
        val OPENER_VERBS = setOf(AssistantWordGroup.OPEN)
    }

    /** An action of this feature: it runs, or it asks and then runs. */
    fun action(
        id: String,
        @StringRes titleRes: Int,
        @StringRes descriptionRes: Int,
        @StringRes keywordsRes: Int,
        execution: AssistantExecution,
        @StringRes exampleRes: Int? = null,
        verbs: Set<AssistantWordGroup> = emptySet(),
        route: R = defaultRoute,
        @StringRes trainingRes: Int? = null,
        icon: AssistantIcon = opener.icon,
        isStarter: Boolean = false,
        refinedBy: Set<String> = emptySet(),
        continues: Boolean = false,
        impliedBy: Set<AssistantSemanticCategory> = emptySet(),
        referenceDigits: Int = AssistantSkill.REFERENCE_DIGITS
    ) {
        commands += AssistantCommand(
            skill = opener.copy(
                id = id, titleRes = titleRes, descriptionRes = descriptionRes,
                keywordsRes = keywordsRes, exampleRes = exampleRes, route = route, icon = icon,
                trainingRes = trainingRes,
                refinedBy = refinedBy, continues = continues, impliedBy = impliedBy,
                referenceDigits = referenceDigits,
                ability = if (execution is AssistantExecution.Flow) AssistantAbility.FLOW else AssistantAbility.RUN,
                job = execution.job,
                confirms = (execution as? AssistantExecution.Run)?.confirms == true,
                destroys = (execution as? AssistantExecution.Run)?.destroys == true,
                isStarter = isStarter
            ),
            subjectRes = opener.keywordsRes,
            verbs = verbs,
            createFlow = (execution as? AssistantExecution.Flow)?.create
        )
    }
}

/**
 * The app's catalogue, while it is being written down.
 *
 * @param M the host app's module key, passed back untouched (see [AssistantSkill.module]).
 */
class AssistantCatalogBuilder<R : Any, M : Any> internal constructor() {

    private val features = mutableListOf<AssistantFeature<R>>()

    /**
     * A feature of the app: its screen, its icon, its subject words - and, inside the block, the
     * actions it can carry out.
     */
    fun feature(
        id: String,
        @StringRes titleRes: Int,
        @StringRes descriptionRes: Int,
        @StringRes keywordsRes: Int,
        icon: AssistantIcon,
        route: R,
        module: M? = null,
        @StringRes categoryRes: Int? = null,
        isStarter: Boolean = false,
        requiresBackend: Boolean = true,
        verbs: Set<AssistantWordGroup> = emptySet(),
        @StringRes trainingRes: Int? = null,
        commands: AssistantFeature<R>.() -> Unit = {}
    ) {
        features += AssistantFeature(
            AssistantSkill(
                id = id,
                titleRes = titleRes,
                descriptionRes = descriptionRes,
                keywordsRes = keywordsRes,
                ability = AssistantAbility.OPEN,
                icon = icon,
                route = route,
                module = module,
                categoryRes = categoryRes,
                isStarter = isStarter,
                requiresBackend = requiresBackend,
                trainingRes = trainingRes
            ), route, verbs
        ).apply(commands)
    }

    /** Actions first, then the feature order of the app - the established ranking order. */
    internal fun build(): List<AssistantCommand> = features.flatMap { it.commands }
        .sortedBy { it.skill.ability == AssistantAbility.OPEN }
        .also { commands ->
            require(commands.map { it.skill.id }
                .distinct().size == commands.size) { "Duplicate assistant id" }
            val jobs = commands.mapNotNull { it.skill.job }
            require(jobs.distinct().size == jobs.size) { "Duplicate assistant job" }
        }
}

/**
 * Writes down what an app can do.
 *
 * ```kotlin
 * val commands = assistantCatalog<AppRoute, AppModule> {
 *     feature(id = "work_time", /* ... */ route = AppRoute.WorkTime) {
 *         action(id = "work_time_toggle", /* ... */ execution = Run(Job.WORK_TIME_TOGGLE, confirms = true))
 *     }
 * }
 * ```
 *
 * Duplicate ids and duplicate jobs fail here rather than in the conversation: an id appears in
 * stored histories and decides which skill a chip reopens, so two of them are a mistake that must
 * not survive the first launch.
 */
fun <R : Any, M : Any> assistantCatalog(
    declare: AssistantCatalogBuilder<R, M>.() -> Unit
): List<AssistantCommand> = AssistantCatalogBuilder<R, M>().apply(declare).build()