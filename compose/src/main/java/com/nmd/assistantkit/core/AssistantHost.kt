package com.nmd.assistantkit.core

import com.nmd.assistantkit.flow.AssistantFlow

/**
 * What the host answered to a sentence the catalogue reached nothing with (see
 * [AssistantHost.answerUnmatched]).
 *
 * @property skill The skill the answer belongs to - it lends the answer its symbol, its "Öffnen"
 * where [AssistantJobResult.route] is `null`, and the topic of the conversation, so "und der
 * zweite?" afterwards refers to it.
 * @property result The answer itself, shown as the answer of [skill]'s own job would be.
 */
data class AssistantFallback(
    val skill: AssistantSkill,
    val result: AssistantJobResult
)

/**
 * The result of an action the assistant carried out.
 *
 * @property success Did it work? Decides the tone of the answer, not its text.
 * @property text What the assistant says about it. Comes from the host app, because only it knows
 * what the backend replied.
 * @property route Where "Open" leads afterwards - the host app's navigation key. `null` leaves the
 * chip out; an offer that leads nowhere is worse than none.
 * @property detail Something to **show** instead of to say. Opens the sheet (see [AssistantDetail]).
 * @property asks Whether [text] is a question for a value the action still lacks - "which period?".
 * The next reply that brings such a value then goes back to the same action together with the first
 * sentence, instead of being matched as a new request (see [AssistantContext.asking]).
 * @property isAlert The call worked, but what it found is bad news - a certificate that has run out.
 * Said in the negative tone instead of the success green, which made "abgelaufen vor 420 Tagen"
 * look like good news.
 * @property undo Takes back what was just done: the entry that was made goes, the list that was cleared is
 * there again. `null` where that cannot be done. The assistant offers it as a button under the answer and
 * for "mach das rückgängig", and says [text] of what it returns. That result may bring an [undo] of its own,
 * which then does it once more. It is kept in memory with the conversation, and not in the history.
 */
data class AssistantJobResult(
    val success: Boolean,
    val text: com.nmd.assistantkit.text.UiText,
    val route: Any? = null,
    val detail: AssistantDetail? = null,
    val asks: Boolean = false,
    val isAlert: Boolean = false,
    val undo: (suspend () -> AssistantJobResult)? = null
)

/**
 * The catalogue of skills, as the host app keeps it.
 *
 * **Why an interface and not a list.** The module has no opinion about what an app can do. It
 * needs to look a skill up by its id, by its job and by its module, and it needs the ones that
 * are offered before anything has been typed - nothing else. Everything an app adds beyond that
 * (the resource ids, the routes, the availability rules) stays where it belongs, in the app.
 */
interface AssistantCatalogSource {

    /** Every skill the app has. */
    val skills: List<AssistantSkill>

    /** The skills offered before the user has typed anything. */
    val starters: List<AssistantSkill>

    /** The skill with this id, or `null`. */
    fun byId(id: String): AssistantSkill?

    /** The skill that carries out this job, or `null`. */
    fun byJob(job: String): AssistantSkill?

    /** Every skill of one module - the basis of the module help. */
    fun byModule(module: Any): List<AssistantSkill>
}

/**
 * Everything the assistant needs from the app it is built into.
 *
 * **The one seam.** The module brings the conversation, the matching and the whole interface
 * along; the app brings what its own backend can do. They meet here and nowhere else - which is
 * what makes the module portable: a second app implements this interface, registers it in its
 * `Application` and has the assistant, with its colours, its sheets and its animated input bar.
 *
 * ```kotlin
 * class App : Application() {
 *     override fun onCreate() {
 *         super.onCreate()
 *         Assistant.install(MyAssistantHost())
 *     }
 * }
 * ```
 */
interface AssistantHost {

    /** The skills of this app. */
    val catalog: AssistantCatalogSource

    /**
     * The app's own mark, shown for a moment when the assistant opens before it becomes the
     * assistant's own (see `AssistantHero`).
     *
     * Set it once, here, and nothing else in the module has to be touched. Leaving it at `null`
     * takes the app's launcher icon instead - which is right for most hosts and is why this is not
     * a required member. Give it a drawable of your own when the launcher icon is the wrong thing
     * at this size: a wordmark that needs to be read, or an icon whose detail disappears in a
     * circle of 72dp.
     */
    // The default of an optional hook: the app's host overrides it, which
    // Studio's batch check of this module alone does not see.
    @Suppress("SameReturnValue")
    @get:androidx.annotation.DrawableRes
    val appIconRes: Int?
        get() = null

    /**
     * Builds the lookup index the matcher works on.
     *
     * The app resolves its own resources here - the skills' keywords and, if it has one, the texts
     * of its help catalogue. It happens once per language and not on every recomposition, so the
     * work of reading a few hundred strings is done where it belongs and not in the ViewModel,
     * which must stay free of a `Context`.
     *
     * Called away from the main thread.
     */
    fun buildIndex(resources: android.content.res.Resources): AssistantIndex

    /**
     * Carries out an immediate action.
     *
     * Called on the main thread, like everything here except [buildIndex] and [clock]: a host may
     * read the state of its screens. What takes time - the network, a database, a file - belongs on a
     * dispatcher of its own (`withContext(Dispatchers.IO)`); the assistant shows that it is
     * working until the result is there.
     *
     * What only looks something up may be called off meanwhile. The call is cancelled then and its
     * result no longer wanted; whatever holds its thread may run out by itself, nobody waits for it.
     * What writes ([AssistantSkill.writes]) is never cut short.
     *
     * @param job The id from [AssistantSkill.job].
     * @param query What the user said, unchanged - a job may read a period or a date out of it.
     */
    suspend fun runJob(job: String, query: String): AssistantJobResult

    /**
     * The question to ask before [runJob] carries out a job that is confirmed first, or `null` for
     * the general one that names the skill.
     *
     * For a job whose effect depends on a state only the backend knows. "Arbeitszeit starten oder
     * beenden?" answered with yes starts or ends whatever happens to stand - and somebody who
     * said "starten" while a working time was running would have ended it without being told.
     * The host looks the state up and asks the one direction it will take.
     */
    suspend fun confirmationFor(job: String): com.nmd.assistantkit.text.UiText? = null

    /**
     * The multi-step operation for a job, or `null` when it is not one.
     *
     * A fresh instance per call: an operation carries the answers already given and must not be
     * shared between two conversations.
     */
    fun flowFor(job: String): AssistantFlow?

    /**
     * Is the app currently in a state in which everything backend-bound falls away?
     *
     * A demo account - for a store review, say - has no session;
     * skills with [AssistantSkill.requiresBackend] are then hidden rather than offered and then
     * refused.
     */
    fun isRestricted(): Boolean = false

    /**
     * The host's own answer to a sentence the catalogue reached nothing with, or `null` to leave it
     * at "nicht verstanden".
     *
     * For an app whose data is named rather than asked for: in a warehouse "Bohrhammer" alone is a
     * question, and the answer is where it lies. The host looks the sentence up and answers only
     * when it found something - a lookup that comes back empty returns `null`, so a question that
     * has nothing to do with the app is still declined as before rather than answered with
     * "nichts gefunden".
     *
     * Called only where nothing else applies: not for a sentence that came near a skill, not while
     * the conversation repairs an earlier one. A bare name is looked up here first even where the talk
     * before it would make something of it. It may call the backend; the assistant shows that it is
     * thinking meanwhile.
     *
     * @param query What the user said, unchanged.
     */
    suspend fun answerUnmatched(query: String): AssistantFallback? = null

    /**
     * A glimpse of what a screen holds, shown under the offer to open it, or `null` for none.
     *
     * **Why.** "My notes" is answered by opening the list, and the assistant offers to. But
     * whoever asks often wants only the first few entries - the next one, the newest, whether
     * there is anything at all - and opening a screen to read three lines is the detour the
     * assistant exists to remove. The host knows what the screen of [skill] would load and hands
     * the first rows of it here; the conversation shows them in the answer, each one tappable,
     * with the way to all of them beside it.
     *
     * Called for a skill that opens a screen ([AssistantAbility.OPEN]) after the offer is already
     * standing, so a slow backend delays nothing; what comes back is added to that answer. It may
     * call the backend. An empty detail and `null` both leave the offer as it was.
     */
    suspend fun preview(skill: AssistantSkill): AssistantDetail? = null

    /**
     * Every icon of the app - the symbols of its skills and of the details of its answers.
     *
     * The history stores an icon by its [AssistantIcon.key] and finds it again here when it reads a
     * conversation back. An icon that is missing leaves the row without one, nothing worse.
     */
    val icons: Collection<AssistantIcon>
        get() = catalog.skills.map { it.icon }.distinct()

    /**
     * The first name of the signed-in person, for a greeting that answers by name.
     *
     * `null` or blank when the app does not know it; the greeting then goes without a name.
     */
    fun userFirstName(): String? = null

    /**
     * The measures and tones of this app's design - button height, column width, the steps of
     * its brand colour. The default fits a host that has decided nothing; see
     * [com.nmd.assistantkit.ui.AssistantStyle].
     */
    val style: com.nmd.assistantkit.ui.AssistantStyle
        get() = com.nmd.assistantkit.ui.AssistantStyle.Default

    /**
     * Is the module behind a skill released for the signed-in person?
     *
     * Some abilities of a host app do not belong to everybody: a works pass, a trainee area, a
     * payroll. The app already keeps that decision - the module must not guess at it, and it must
     * not offer a capability that the app would then have to refuse.
     *
     * @param module The key from [AssistantSkill.module], handed back **untouched**. The module
     * never looks inside it; only the app knows what it means. `null` means the skill hangs on no
     * module at all and is therefore always there.
     *
     * The default says yes, so a host app without releases has nothing to write.
     */
    fun isModuleReleased(module: Any?): Boolean = true

    /**
     * May this one capability be offered right now?
     *
     * The release of its module is the usual answer, and the default. A host overrides this for a
     * capability whose door depends on something else at this moment - a second sign-in, say: a
     * system behind its own login must not be offered as a screen to open while that login is
     * missing, because the screen would only say so.
     */
    fun isSkillAvailable(skill: AssistantSkill): Boolean = isModuleReleased(skill.module)

    /**
     * Where a capability lives in the host's own menus, as one line a person can follow.
     *
     * **Why the host and not a file.** "Wo finde ich die Arbeitszeiten" is already answered by
     * opening them, and for most people that is the whole answer. Whoever wants to find the place
     * again next week needs its name, and that name is not the assistant's to invent: it is drawn
     * on a screen the host owns and changes with it. Written down a second time - in a catalogue,
     * in a text, in a file beside the app - it is right on the day it was written and wrong on the
     * day somebody moves a menu entry.
     *
     * So the host is asked, and answers out of the same data its own menu is drawn from. `null`
     * for a capability that lives nowhere a person could walk to, and for a host that has no menu
     * to speak of - the line is then simply left out.
     */
    fun locationOf(skill: AssistantSkill): com.nmd.assistantkit.text.UiText? = null

    /**
     * The clock the assistant reads "today" and "now" from.
     *
     * **Why the host decides.** Which day "heute" is depends on a time zone, and the zone of the
     * device is not always the one the host's data lives in: a host whose server keeps every date
     * in one fixed zone wants "today" counted there, or a sentence spoken shortly after midnight on
     * a device in another zone lands on a different day than the data it asks about. The default is
     * the zone of the device, so a host that has decided nothing behaves as before.
     */
    val clock: java.time.Clock
        get() = java.time.Clock.systemDefaultZone()
}

/**
 * Whether a skill may be offered at this moment.
 *
 * **The one question, asked in one place.** It used to be written out wherever skills were listed -
 * ten times `filterNot { isDemo && it.requiresBackend }` in the conversation alone, and once more
 * in the matcher. Every one of them was right, and nothing kept them right: the release check added
 * later would have had to be carried into all eleven, and the one that was forgotten would go on
 * offering an ability the user cannot use.
 *
 * Two reasons a skill falls away, and they are different in kind:
 * - **the demo state** ([AssistantHost.isRestricted]) - no session at all, so everything
 *   backend-bound goes;
 * - **the release** ([AssistantHost.isModuleReleased]) - there is a session, but this person is not
 *   meant to have this module.
 *
 * @param isDemo Read once by the caller rather than asked here each time: it cannot change while a
 * conversation is running, and the matcher is to stay free of the host.
 */
fun AssistantSkill.isOffered(isDemo: Boolean): Boolean = when {
    isDemo && requiresBackend -> false

    // A preview and a test run without a host ([Assistant.isInstalled]). There is nobody to ask
    // about releases then, and asking anyway would turn every preview of the conversation into a
    // crash. Everything is offered, which is what those two want to see.
    !Assistant.isInstalled -> true

    else -> Assistant.host().isSkillAvailable(this)
}

/**
 * Where the host app registers itself.
 *
 * A process-wide holder and not a constructor parameter, because the assistant's ViewModel is
 * created by `viewModel()` and would otherwise need a factory in every entry point. The host is
 * set once in `Application.onCreate()` and never changes afterwards.
 */
object Assistant {

    private var host: AssistantHost? = null

    /** What [readIcons] found. The history looks its icons up beside the main thread, and a host is asked on it. */
    @Volatile
    private var icons: Map<String, AssistantIcon>? = null

    /** Registers the host app. Exactly once, from `Application.onCreate()`. */
    fun install(host: AssistantHost) {
        this.host = host
        icons = null
    }

    /** Asks the host for its icons, once for each time the assistant is opened. */
    internal fun readIcons() {
        icons = host?.icons?.associateBy { it.key }
    }

    /**
     * The registered host.
     *
     * @throws IllegalStateException when [install] has not run - that is a wiring mistake and
     * would otherwise show up as an assistant that silently understands nothing.
     */
    fun host(): AssistantHost = checkNotNull(host) {
        "Assistant.install(...) was not called - see AssistantHost."
    }

    /** The icon of this key: one of the module's own, or one the host brings ([AssistantHost.icons]). */
    fun icon(key: String): AssistantIcon? =
        AssistantIcon.entries.firstOrNull { it.key == key } ?: icons.let { read ->
            if (read != null) read[key] else host?.icons?.firstOrNull { it.key == key }
        }

    /**
     * The clock of the registered host ([AssistantHost.clock]), or the device's own while none is
     * registered - previews and tests.
     */
    fun clock(): java.time.Clock = host?.clock ?: java.time.Clock.systemDefaultZone()

    /** The day it is on [clock] - the default of every `today` parameter in the module. */
    fun today(): java.time.LocalDate = java.time.LocalDate.now(clock())

    /** Whether a host is registered. Previews and tests run without one. */
    val isInstalled: Boolean
        get() = host != null
}

/**
 * The id of the skill that leads into the app's own help catalogue.
 *
 * The module offers it whenever it fails to understand twice in a row. A host app that has no
 * catalogue simply does not carry a skill with this id; then the offer is left out.
 */
const val ID_HELP_CATALOG: String = "help_catalog"

/**
 * The id of the skill that leads to the people to ask.
 *
 * The last link of the chain assistant -> catalogue -> human. Same rule as above: no skill with
 * this id, no offer.
 */
const val ID_CONTACT: String = "contact"