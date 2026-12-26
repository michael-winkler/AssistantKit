package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantEngine.DATE_WEIGHT
import com.nmd.assistantkit.core.AssistantEngine.HELP_TITLE_ANSWER
import com.nmd.assistantkit.core.AssistantEngine.MIN_PREFIX_LENGTH
import com.nmd.assistantkit.core.AssistantEngine.QUESTION_HELP_BONUS
import com.nmd.assistantkit.core.AssistantEngine.SCORE_CERTAIN
import com.nmd.assistantkit.core.AssistantEngine.SCORE_KEYWORD_PREFIX
import com.nmd.assistantkit.core.AssistantEngine.SCORE_KEYWORD_TYPO
import com.nmd.assistantkit.core.AssistantEngine.SCORE_TITLE
import com.nmd.assistantkit.core.AssistantEngine.SKILL_THRESHOLD
import com.nmd.assistantkit.core.AssistantEngine.hasStrongKeyword
import com.nmd.assistantkit.core.AssistantEngine.isEnding
import com.nmd.assistantkit.core.AssistantEngine.isSameStem
import com.nmd.assistantkit.core.AssistantEngine.isTypo
import com.nmd.assistantkit.core.AssistantEngine.preferAction
import com.nmd.assistantkit.core.AssistantEngine.scoreWord
import com.nmd.assistantkit.core.AssistantEngine.shared
import com.nmd.assistantkit.core.AssistantEngine.shares
import com.nmd.assistantkit.core.AssistantEngine.stem
import java.text.Normalizer
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap


/**
 * A skill with its texts already resolved.
 *
 * The catalogue knows only resource ids; the words matched against are known only to the screen
 * with its Context. The lookup index is therefore built there once and passed on as plain data -
 * the ViewModel stays free of a Context.
 */
data class AssistantSkillEntry(
    val skill: AssistantSkill,
    val title: String,
    val description: String,
    val keywords: List<String>,
    /**
     * Unexpanded, localized training phrases. The description is no keyword - the rules never
     * match against it - but the intent model learns from it beside these phrases: it is the
     * catalogue's own sentence about the skill and the only one a skill without training has.
     */
    val trainingPhrases: List<String> = keywords,
    /** The sentence the welcome pane shows for the skill, as it reads there. */
    val example: String? = null
) {

    @Volatile
    private var read: Wordings? = null

    /**
     * The keywords and the title taken apart into the words that carry evidence.
     *
     * Every sentence is held against all of them, and what they consist of never changes - only
     * the words left out do, with the language.
     */
    internal fun wordings(stopWords: Set<String>): Wordings =
        read?.takeIf { it.stopWords === stopWords } ?: Wordings(
            stopWords = stopWords,
            keywords = keywords.map { AssistantEngine.keywordWords(it, stopWords) },
            title = AssistantEngine.textWords(title, stopWords)
        ).also { read = it }

    /** What [wordings] found: the words of each keyword, in their order, and those of the title. */
    internal class Wordings(
        val stopWords: Set<String>,
        val keywords: List<List<String>>,
        val title: Set<String>
    )
}

/**
 * An answer from the help catalogue with its texts already resolved.
 *
 * @property lines the bullet points of the answer, as they also stand in the catalogue.
 * @property text the same bullet points as one text - for matching only.
 * @property skillId the capability this answer is about, by its catalogue id. An answer that
 * names one takes the person there afterwards, instead of leaving them to find the place the text
 * has just described. It is a **reference**, never a second definition: an id the catalogue does
 * not carry reaches nothing, and the entry is then a text like any other.
 */
data class AssistantHelpEntry(
    val id: String,
    val module: Any? = null,
    val group: String,
    val title: String,
    val lines: List<String>,
    val text: String = lines.joinToString(" "),
    val skillId: String? = null
)

/**
 * The assistant's lookup index.
 *
 * It holds **text only** - no resources, no Context, no references to the interface. That makes it
 * usable inside the ViewModel and rebuildable in a test without Android.
 *
 * @property stopWords Words that say nothing on their own ("how", "I", "please"). They are skipped
 * when matching, so that "How do I enter leave?" catches on "leave" and not on "I".
 * @property commandWords Words that make a sentence an instruction - "erstellen", "zeig",
 * "melden". They come from the module's own word groups, so they grow with them and need no
 * second list (see `AssistantVocabulary.commandWords`).
 * @property negationWords Words that take the instruction back - "kein", "nicht". A sentence
 * carrying one must not start anything that writes; see `AssistantEngine.understand`.
 * @property language The language its words were built for - the semantic layer needs it to read
 * the same word groups the keywords were composed from (see [AssistantSemantics]). German is the
 * default because that is what a hand-built index in a test is written in.
 * @property greetingWords The words a sentence may consist of to count as a greeting - see
 * [AssistantEngine.isGreeting]. Empty in a hand-built index: nothing is then read as a greeting.
 * @property farewellWords The words of a goodbye ("tschüss", "nacht", "wochenende") and
 * @property thanksWords those of a thank-you - see [AssistantEngine.smallTalk]. Empty in a
 * hand-built index, like [greetingWords].
 * @property outOfScopeExamples Questions nobody asks this app, one per entry - see
 * [AssistantScopeModel]. Empty in a hand-built index: nothing is then out of scope.
 * @property weights How much each word is worth, by how many capabilities claim it - see
 * [AssistantWeights]. An empty map means every word counts the same, which is what a hand-built
 * index in a test wants.
 */
data class AssistantIndex(
    val skills: List<AssistantSkillEntry> = emptyList(),
    val help: List<AssistantHelpEntry> = emptyList(),
    val stopWords: Set<String> = emptySet(),
    val commandWords: Set<String> = emptySet(),
    val negationWords: Set<String> = emptySet(),
    val language: String = "de",
    val greetingWords: Set<String> = emptySet(),
    val weights: Map<String, Float> = emptyMap(),
    val farewellWords: Set<String> = emptySet(),
    val thanksWords: Set<String> = emptySet(),
    val outOfScopeExamples: List<String> = emptyList()
) {

    /**
     * Whether a sentence is from outside the app - see [AssistantScopeModel]. Trained on the
     * catalogue and the knowledge base against [outOfScopeExamples]; without examples it never
     * says "outside".
     */
    internal val scopeModel: AssistantScopeModel by lazy {
        AssistantScopeModel.train(
            inScope = skills.flatMap { it.trainingPhrases + it.title } +
                    help.flatMap { listOf(it.title, it.text) },
            outOfScope = outOfScopeExamples,
            ignored = (stopWords + commandWords).flatMap(AssistantEngine::tokenize).toSet()
        )
    }

    /** Built once per index, including copies after a catalogue or language change. */
    internal val intentModel: AssistantIntentModel by lazy {
        AssistantIntentModel.train(skills, stopWords, commandWords, if (isTaught) outOfScopeExamples else emptyList(), language)
    }

    /**
     * Whether the skills were taught whole sentences ([AssistantSkill.trainingRes]) and not only
     * their keywords - [LESSONS] each on average.
     *
     * The networks learn how people ask from sentences, not from keywords. Without them the rules
     * read better than anything learned, and have the first word; with them everything that is
     * known is weighed together ([AssistantDecision]).
     */
    internal val isTaught: Boolean by lazy {
        skills.isNotEmpty() && skills.sumOf { entry ->
            val keywords = entry.keywords.toSet()
            entry.trainingPhrases.count { AssistantEngine.tokenize(it).joinToString(" ") !in keywords }
        } >= LESSONS * skills.size
    }

    /** The order among the answers - see [AssistantHelpRanker]. Built once, on first use. */
    internal val helpRanker: AssistantHelpRanker by lazy { AssistantHelpRanker(help, stopWords) }

    /** What the [outOfScopeExamples] mean, as vectors ([AssistantVectors]) - built on first use. */
    internal val outsideMeanings: List<FloatArray> by lazy {
        outOfScopeExamples.filter { it.isNotBlank() }.map { AssistantVectors.of(it) }
    }

    /**
     * The words the catalogue wrote down, as single words - the same set for every sentence, so
     * built once, on first use. Kept by the index itself: a cache beside it held every index ever
     * built, the copies of a cross-validation included, and never let one go.
     */
    internal val subjects: Set<String> by lazy {
        skills
            .flatMap { entry -> entry.keywords }
            .flatMap { it.split(' ') }
            .filter { it.isNotBlank() && it !in stopWords }
            .toSet()
    }

    /** Every word its skills are described and asked for with, the little ones left out. */
    internal val mentioned: Set<String> by lazy {
        subjects + skills.flatMap { it.trainingPhrases + it.title }.flatMap(AssistantEngine::tokenize).filterNot(stopWords::contains)
    }

    /**
     * What each skill does, by its id: a screen is looked at, an action does what most of its own sentences
     * want done (see [AssistantAims]).
     */
    internal val aims: Map<String, AssistantAim> by lazy {
        skills.mapNotNull { entry ->
            val said = wanted[entry.skill.id].orEmpty()
            // "Turn dark mode on" and "off" are one action: what goes both ways does neither.
            val most = said.maxByOrNull { it.value }?.takeIf { it.value >= said.values.sum() * MOST_OF_THEM }?.key
            (most ?: AssistantAim.LOOK.takeIf { !entry.skill.writes && said.isEmpty() })?.let { entry.skill.id to it }
        }.toMap()
    }

    /** What the sentences of each action want done, and how many of them. */
    private val wanted: Map<String, Map<AssistantAim, Int>> by lazy {
        skills.filter { it.skill.ability != AssistantAbility.OPEN }.associate { entry ->
            entry.skill.id to (entry.trainingPhrases + entry.keywords).mapNotNull { AssistantAims.read(it, language) }.groupingBy { it }.eachCount()
        }
    }

    /**
     * The actions that start, stop or change something, whether or not the app says that they write: most of what is said
     * to them wants something done. A timer that is stopped by mistake is as gone as a note.
     */
    internal val doing: Set<String> by lazy {
        skills.filter { entry ->
            entry.skill.writes || entry.skill.ability == AssistantAbility.RUN && wanted[entry.skill.id].orEmpty().let { said ->
                val looked = said[AssistantAim.LOOK] ?: 0
                said.values.sum() - looked > looked
            }
        }.map { it.skill.id }.toSet()
    }

    /** The writing actions people tell of instead of asking for them: "Hab die Blumen gegossen", "I took my pills". */
    internal val told: Set<String> by lazy {
        skills.filter { entry ->
            entry.skill.writes && entry.trainingPhrases.isNotEmpty() &&
                entry.trainingPhrases.count { AssistantAims.readTold(it, language) } >= entry.trainingPhrases.size * SOME_OF_THEM
        }.map { it.skill.id }.toSet()
    }

    /** The writing actions that are asked about as well: "Did I take my pills" is taught with taking them. */
    internal val asked: Set<String> by lazy {
        skills.filter { it.skill.writes }.map { it.skill.id }.filter { id ->
            wanted[id].orEmpty().let { said -> (said[AssistantAim.LOOK] ?: 0) >= maxOf(1f, said.values.sum() * SOME_OF_THEM) }
        }.toSet()
    }

    /** What the app wrote down, word for word, and the skills it stands with. */
    private val written: Map<String, List<AssistantSkill>> by lazy {
        val all = HashMap<String, MutableList<AssistantSkill>>()
        skills.forEach { entry ->
            // Not the keywords put together from subjects and verbs: "change the configuration" is our wording.
            (entry.trainingPhrases + entry.title + listOfNotNull(entry.example)).map(::wordsOf).distinct()
                .forEach { all.getOrPut(it) { mutableListOf() } += entry.skill }
        }
        all
    }

    /**
     * The skills the app itself wrote [said] down for: as a title, a keyword, an example or a sentence they were taught.
     *
     * An example is there to be tapped, and a sentence is taught because it was not understood. Both have to do
     * what they say, whatever speaks for something else. With another number in it, it is the same sentence.
     */
    internal fun writtenFor(said: String): List<AssistantSkill> = written[wordsOf(said)].orEmpty()

    /** What its help explains, by what that is called. */
    private val explained: Set<String> by lazy { help.mapTo(mutableSetOf()) { wordsOf(it.title) } }

    /**
     * Whether the app itself wrote [said] down or calls something so. Then that is meant, whatever people say besides with
     * the same words: "Urlaub" is no cheer where there is one to apply for.
     */
    internal fun isItsOwn(said: String): Boolean = wordsOf(said).let { it in written || it in explained }

    private fun wordsOf(text: String): String = AssistantEngine.tokenize(text).joinToString(" ").replace(NUMBER, "0")

    /** What the screens are called, and which of them a sentence names. */
    internal val parts: AssistantSubjects by lazy {
        AssistantSubjects(skills, (stopWords + commandWords).flatMap(AssistantEngine::tokenize).toSet(), language)
    }

    /** The parts of the app that have something to look at besides their screen. */
    internal val viewed: Set<Any> by lazy {
        skills.filter { it.skill.ability != AssistantAbility.OPEN && aims[it.skill.id] == AssistantAim.LOOK }
            .map { AssistantSubjects.partOf(it.skill) }.toSet()
    }

    /**
     * Learns now what the first sentence would otherwise have to wait for. Safe to call from any
     * thread and more than once; a sentence that comes in between waits for the rest of it only.
     */
    internal fun warmUp() {
        intentModel
        scopeModel
        outsideMeanings
        subjects
        written
        explained
        viewed
        parts
        told
        asked
        helpRanker
        AssistantItself.warmUp(language)
    }

    /** Without an index nothing can be matched - the screen is then still building it. */
    val isReady: Boolean
        get() = skills.isNotEmpty()

    private companion object {

        val NUMBER = Regex("""\d+""")

        /** The share of an action's sentences that have to want the same - see [aims]. */
        const val MOST_OF_THEM = 0.8f

        /** ... and so many that it is no slip. */
        const val SOME_OF_THEM = 0.05f

        /** How many sentences a skill must have been taught on average - see [isTaught]. */
        const val LESSONS = 6
    }
}

/**
 * How much a word is worth, by how few capabilities claim it.
 *
 * **The idea is older than this app and it is the right one.** Search engines have weighted terms
 * by their inverse document frequency since the seventies, and the reason is the same here as
 * there: a word that nearly every capability carries separates nothing, and a word only one of them
 * carries separates everything. "Urlaub" stands in the keywords of six capabilities of this
 * catalogue - the module, the request, the balance, the next leave, the public holiday, the
 * calculator - so matching it says which **subject** was meant and nothing at all about which
 * capability. "Resturlaub" stands in exactly one.
 *
 * Before this, both were worth four points. The difference had to be made up by hand afterwards -
 * by the action bonus, by [AssistantEngine.preferAction], by a rule forbidding a word to appear in
 * two capabilities at all. Every one of those is a patch over the same missing number.
 *
 * **Why it only ever adds.** The classic formula weights a common word *down*, and that would push
 * plain nouns under the threshold: "Urlaub" on its own has to keep opening the leave module. So the
 * weight runs from 1 upwards - a distinctive word is worth more, a common one is worth what it
 * always was. Nothing that used to be understood can stop being understood by this, which is what
 * makes it safe to switch on in a catalogue with years of calibration behind it.
 */
object AssistantWeights {

    /**
     * How much a word may gain by being distinctive.
     *
     * Half a point of a four-point keyword, at most. Enough to settle a draw between two
     * capabilities that share a noun, too little to overturn a sentence that names one of them
     * outright - which is the balance the whole matcher is tuned to.
     */
    private const val BOOST = 0.5f

    /**
     * The weights of one catalogue.
     *
     * Counted over the **expanded** keywords, because those are what is matched: a word the
     * composition puts on six capabilities is common, however few catalogue entries wrote it down.
     */
    fun of(skills: List<AssistantSkillEntry>): Map<String, Float> {
        val total = skills.size
        if (total == 0) return emptyMap()

        val claims = mutableMapOf<String, Int>()

        skills.forEach { entry ->
            entry.keywords
                .flatMap { it.split(SPACE) }
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { word -> claims[word] = (claims[word] ?: 0) + 1 }
        }

        val unique = idf(1, total)
        if (unique <= 0f) return emptyMap()

        return claims.mapValues { (_, claimed) -> 1f + BOOST * idf(claimed, total) / unique }
    }

    /**
     * The inverse document frequency of a word, in its usual shape.
     *
     * `ln(1 + (N - n + 0.5) / (n + 0.5))` - the same expression BM25 uses, for the same reason. The
     * halves keep it finite when a word is in every capability or in none.
     */
    private fun idf(claimed: Int, total: Int): Float =
        kotlin.math.ln(1f + (total - claimed + 0.5f) / (claimed + 0.5f))

    private const val SPACE = " "
}

/**
 * The words of one input: the ones that were said, and the ones German hid.
 *
 * It behaves as the plain list of all of them, because nearly everything that matches wants
 * exactly that. What [spoken] adds is the one distinction that matters when a rule is about to
 * guess: a reconstructed word ("fange" plus "an" makes "anfange") is the matcher's own work, and
 * fuzzy rules must not be applied to it - see `AssistantEngine.match`.
 */
internal class AssistantWords(
    private val all: List<String>,
    val spoken: Set<String>,
    /** Words joined by the matcher - the parts of "E-Mail-Adresse" - that count only as themselves. */
    val exact: Set<String> = emptySet(),
    /** Words that are only part of a date - the "nächste" of "nächste Woche" - and count for little. */
    val dated: Set<String> = emptySet()
) : AbstractList<String>() {
    override val size: Int get() = all.size

    override fun get(index: Int): String = all[index]

    /**
     * What the words of the catalogue found in this input - see [Found].
     *
     * A few hundred words make up several thousand keywords, and one sentence is held against them
     * more than once on its way through.
     */
    val found: Found = lately[Key(all, spoken, exact, dated)]

    /** Which word of an input each word of a keyword answered to; worked out by the matcher, once. */
    class Found {
        val carried = ConcurrentHashMap<String, Match>()
        val best = ConcurrentHashMap<String, Match>()
    }

    /** The [token] that was found, `null` when there is none, and what it scored. */
    class Match(val token: String?, val points: Int)

    private data class Key(val all: List<String>, val spoken: Set<String>, val exact: Set<String>, val dated: Set<String>)

    private companion object {
        /** The last few inputs: a sentence, its parts, and the ones put together from it. */
        const val MOST_INPUTS = 16
        val lately = AssistantMemo<Key, Found>(MOST_INPUTS) { Found() }
    }
}

/**
 * One capability with what it scored - the ranking behind an answer.
 *
 * Deliberately only the points. How sure the **answer** is belongs to the answer and is one number
 * for the whole reading (see [AssistantUnderstanding.Act.confidence]); a second one per row would
 * read like a probability per capability, which is not what any of this computes.
 *
 * @property points what the matcher counted, on its own scale (see [AssistantEngine]).
 */
data class AssistantScore(
    val skill: AssistantSkill,
    val points: Int
)

/**
 * Why the assistant is asking back rather than acting.
 *
 * Three different sentences, and they are not interchangeable: one refused, one asked for two
 * opposite things, one was simply not clear enough. The conversation words each of them
 * differently, and the engine stays out of the wording (see `AssistantViewModel`).
 */
enum class AssistantDoubt {

    /** The sentence took itself back: "Trag mir **keinen** Urlaub ein". */
    NEGATED,

    /** The sentence asked for a thing and cancelled it: "Urlaub beantragen und wieder loeschen". */
    CONTRADICTION,

    /** Close rule scores or learned evidence require the user to choose a capability. */
    AMBIGUOUS,

    /** The reply to an earlier choice could not be assigned to any offered capability. */
    REPHRASE,

    /** The sentence asked after a state, and no capability of this app reads that state. */
    QUESTION
}

/**
 * One reading, with what it cost.
 *
 * **Why the two travel together.** The counts are only true if they were taken while the reading
 * happened - counted afterwards they are a second, slightly different run, and the duration would
 * be of that run rather than of the answer anybody got. So the matcher hands both back at once and
 * [AssistantEngine.understand] simply drops the half it does not need.
 *
 * @property unknownWords the words of the input the assistant has never heard of. **Not** part of
 * the usage record and never written down with it: they are handed out here so that a host can keep
 * a tally of them where that is wanted (see `AssistantUsageStore.addUnknown`), and they are the one
 * thing that turns "nobody understood me" into a list somebody can act on.
 */
data class AssistantReading(
    val result: AssistantUnderstanding,
    val usage: AssistantTurnUsage,
    val unknownWords: List<String> = emptyList()
)

/** What the assistant made of an input. */
sealed interface AssistantUnderstanding {

    /**
     * A skill matches: open, run or ask.
     *
     * @property alternatives further matches, offered as chips - in case the first choice was not
     * what was meant.
     * @property confidence how sure the choice is, between 0 and 1 - see
     * [AssistantEngine.confidenceOf]. It decides whether a skill runs or is asked about first
     * ([AssistantPolicy]), and it is the one number worth reading when an answer was wrong.
     * @property scores the whole ranking, best first. Nothing in the assistant decides by it; it
     * is there for the diagnosis and for the tests.
     * @property also the **second** thing the sentence asked for, where it asked for two. What only
     * reads is answered as well; what writes is asked about once the first is finished - two actions
     * off one sentence is one more than anybody agreed to.
     * @property further the third and later things, where it asked for more than two.
     * @property requests what the sentence said about each of them, in the order [skill], [also],
     * [further] - so that the day of the one does not end up in the other. Empty where it asked for
     * one thing.
     */
    data class Act(
        val skill: AssistantSkill,
        val alternatives: List<AssistantSkill> = emptyList(),
        val confidence: Float = 1f,
        val scores: List<AssistantScore> = emptyList(),
        val also: AssistantSkill? = null,
        val further: List<AssistantSkill> = emptyList(),
        val requests: List<String> = emptyList()
    ) : AssistantUnderstanding

    /**
     * A question of knowledge: the help catalogue has the answer.
     *
     * @property skill the module it belongs to, where recognisable - then the assistant can open
     * the place straight away as well.
     */
    data class Explain(
        val entry: AssistantHelpEntry,
        val skill: AssistantSkill? = null,
        val more: List<AssistantHelpEntry> = emptyList()
    ) : AssistantUnderstanding

    /**
     * Something matched, and carrying it out would be a guess with a cost.
     *
     * **Why this is not [Unclear].** "Nothing understood" is an honest answer to nonsense and a
     * useless one here: the assistant understood the sentence perfectly well, it is the
     * **instruction** that is in doubt. What it knows goes into [candidates], so the user answers
     * with a tap instead of typing the sentence again.
     *
     * @property candidates what was meant, best first - including the skill that would have won.
     * @property doubt why the question is being asked; it decides the wording, nothing else.
     * @property confidence how sure the best reading was - below [AssistantPolicy.SURE] by
     * definition for [AssistantDoubt.AMBIGUOUS].
     */
    data class NeedsClarification(
        val candidates: List<AssistantSkill>,
        val doubt: AssistantDoubt,
        val confidence: Float = 0f
    ) : AssistantUnderstanding

    /**
     * Nothing matched; the assistant offers what it can do.
     *
     * @property nearMiss whether [suggestions] are readings the sentence came close to rather than
     * the starting list. Close means: something scored, and every content word of the sentence is
     * one the assistant knows. Then "Meintest du ...?" is the honest reply - the assistant has an
     * idea and too little to act on - while a sentence about the weather still gets "nicht
     * verstanden" and the list of what can be done.
     */
    data class Unclear(
        val suggestions: List<AssistantSkill>,
        val nearMiss: Boolean = false
    ) : AssistantUnderstanding
}

/**
 * Matches free input to the skills and help texts.
 *
 * **What this is - and what it is not.** It is a matcher, not a language model. It compares the
 * input against the catalogue's keywords and against the texts of the help and takes the best
 * match. That is deliberate: the matching runs without network, without waiting and without a
 * single word of the user leaving the device - for people who partly work where there is no
 * reception, that is the difference between "helps" and "helps sometimes". If the
 * app ever gets a language model, it takes exactly this place; the rest of the assistant,
 * including the host's multi-step operations, stays unchanged.
 *
 * **How it works.**
 * 1. The input is normalised: lower case, umlauts spelled out, punctuation removed.
 * 2. Every skill gets a score from its keywords and its title.
 * 3. Every help answer gets a score from heading and text.
 * 4. A question ("how", "why", "what") shifts the weight towards the help: whoever asks **how**
 *    something works wants it explained and not to be shown the form straight away.
 * 5. Otherwise unclear input may reach [AssistantIntentModel], which only proposes a clarification.
 */
object AssistantEngine {

    /**
     * From how many points a skill counts as recognised.
     *
     * A single keyword is enough (3 points). Less would be guessing: "thanks" would then open the
     * security pass, because an "a" happens to appear in it.
     */
    private const val SKILL_THRESHOLD = 3

    /** From how many points a help answer is good enough as an answer. */
    private const val HELP_THRESHOLD = 4

    /** Points for a keyword that stands in the input word for word. */
    private const val SCORE_KEYWORD = 4

    /** Points for a keyword the input carries in another form - see [INFLECTION_LENGTH]. */
    private const val SCORE_KEYWORD_INFLECTED = 3

    /** Points for a keyword that only matches as a word start ("worktime" in "worktimes"). */
    private const val SCORE_KEYWORD_PREFIX = 2

    /**
     * Points for a keyword the input only **sounds** like - see [AssistantPhonetics].
     *
     * The weakest rung there is, and deliberately below a shared beginning: two words that start
     * the same at least share letters, while two words that merely sound alike may have nothing in
     * common on paper. It exists for the one thing nothing else covers - what a recogniser hears in
     * a hall with a mixer running - and it is worth exactly as much as that: enough to reach a
     * capability when a whole word was heard wrong, never enough to outrank a word somebody spelled.
     */
    private const val SCORE_KEYWORD_SOUND = 1

    /**
     * Points for a keyword the input **almost** spells - see [isTypo].
     *
     * Deliberately the same as an inflected form and deliberately below a word written out: a
     * misspelling is the same word in a shape the writer did not intend, which is what an
     * inflection is as well. What it must never do is beat a word somebody actually spelled
     * correctly, and at three points against four it cannot.
     */
    private const val SCORE_KEYWORD_TYPO = 3

    /**
     * On top, when a multi-word keyword stands in the input **word for word**.
     *
     * Scattered is already strong - the words were all said - but next to each other is the
     * wording the catalogue actually wrote down, and that should not end in a draw with a
     * coincidence.
     */
    private const val SCORE_PHRASE = 2

    /**
     * Points for a word from the skill's title.
     *
     * The title counts, the **description does not**. A description says what is inside a module -
     * "Deine Arbeitszeiten: Übersicht, Wochenansicht, Übernahme und Auswertung" - so the opener of
     * a module matched every word belonging to every skill in it, and beat each of those skills at
     * their own sentence. "Zeig mir die Wochenansicht der Arbeitszeiten" went to the module rather
     * than to the week view for exactly that reason: the module's description contains the word
     * "Wochenansicht", and the week view could only offer it once.
     *
     * So the description is what a user reads, and the keywords are what is matched. That puts the
     * whole matching surface in one place a maintainer can see and extend - which is the point of
     * having keywords at all.
     */
    private const val SCORE_TITLE = 2

    /**
     * Points for a word from a help answer's heading.
     *
     * The same as a keyword written out in full, and that is not a coincidence: a word in the
     * heading of an answer says as much about it as a keyword says about a skill. The two have to
     * be raised together - when the keywords went from three points to four on their own, every
     * "how do I ..." question tipped over into starting the thing instead of explaining it.
     */
    private const val SCORE_HELP_TITLE = 4

    /** Points for a word from its text. */
    private const val SCORE_HELP_TEXT = 1

    /** How far ahead the help has to be on a question to stand before the action. */
    private const val QUESTION_HELP_BONUS = 4

    /**
     * How much of a help answer's **heading** a question has to name before the answer counts as
     * being about that question.
     *
     * Two words, and that is the whole safeguard. One shared noun says only that the two are about
     * the same module - every answer under "Arbeitszeit" shares a word with every question about
     * working times, and explaining the statistics to somebody who asked how to enter an hour is
     * worse than opening the form. Two words are a subject **and** what is being done with it:
     * "Urlaub" plus "beantragen" is the heading of the answer, written out in the question.
     */
    private const val HELP_TITLE_ANSWER = 2

    /**
     * How far ahead an action counts when the sentence gives it an order.
     *
     * **The mirror of [QUESTION_HELP_BONUS], and it was missing.** Whoever asks *how* something
     * works wants it explained - that has been handled since the first version. Whoever says
     * "Schaden melden" or "Stundenkonto anzeigen" wants it **done**, and there was nothing on that
     * side of the scale at all. A help answer is a paragraph, so it collects points from words
     * nobody weighted; a skill has a handful of keywords somebody wrote down on purpose. The
     * paragraph therefore won a whole class of plain instructions - "Unfall melden" was explained
     * rather than opened - and every one of them looked like a different fault.
     *
     * Same size as the question bonus, because it is the same claim made in the other direction.
     * It counts only against the help, never towards [SKILL_THRESHOLD]: "anzeigen" on its own is
     * still not a skill, it is half a sentence.
     */
    private const val COMMAND_ACTION_BONUS = 4

    /** How much two words have to have in common before the shared beginning counts at all. */
    private const val MIN_PREFIX_LENGTH = 4

    /** How long a keyword has to be before a longer word counts as a compound built on it. */
    private const val MIN_COMPOUND_LENGTH = 6

    /** And how much has to follow it, so that an ending is not mistaken for a second noun. */
    private const val MIN_COMPOUND_REST = 4

    /** How long a word has to be before one wrong letter still leaves it recognisable. */
    private const val MIN_TYPO_LENGTH = 5

    /** The shortest word that may have lost one of two like letters. */
    private const val MIN_PAIR_TYPO_LENGTH = 3

    /** The shortest word whose swapped neighbours are still read as a slip. */
    private const val MIN_SHORT_TYPO_LENGTH = 4

    /** How long a keyword has to be before a word ending in it counts as that thing. */
    private const val MIN_HEAD_LENGTH = 10

    /** And how much has to stand in front of it - a modifier, not an ending or a prefix. */
    private const val MIN_HEAD_MODIFIER = 3

    /**
     * How long a word has to be before its sound says anything.
     *
     * Longer than the typo rule asks for. A phonetic code throws away more than a spelling does -
     * every vowel after the first, every doubled consonant - so a short word's code is shared by
     * far too much of the language.
     */
    private const val MIN_SOUND_LENGTH = 7

    /**
     * From this length a shared beginning is taken to be the same word, only inflected.
     *
     * Eight characters is long enough that two words sharing them are hardly ever two words. It
     * matters because a single keyword has to be able to carry a sentence on its own: with a
     * prefix worth only two points, "Wo sind meine Lohnabrechnungen" reached nothing at all - the
     * catalogue has "lohnabrechnung" and the user wrote the plural. That used to be papered over
     * by the description scoring, which is gone for good reasons (see [SCORE_TITLE]); this is what
     * the description was hiding.
     *
     * It stays **below** a word written out in full, though - see [scoreWord].
     *
     * Asked of the **shared** beginning, not of the keyword: two words are only the same word when
     * what they have in common is that long (see [shares]).
     */
    internal const val INFLECTION_LENGTH = 8

    /**
     * How far behind an action may be and still be preferred to the module that contains it.
     *
     * Exactly what a title is worth, because that is the whole of the opener's unfair advantage:
     * its title *is* the module's noun, and the noun is in every sentence about the module. Beyond
     * that the opener is ahead for reasons that have nothing to do with the noun, and then it has
     * simply won.
     */
    private const val PREFER_ACTION_MARGIN = SCORE_TITLE

    /** At most this many fallback suggestions are offered. */
    private const val MAX_ALTERNATIVES = 3

    /** The least share left once a question rules the writers out - see [secondOpinion]. */
    private const val MIN_REMAINING_SUPPORT = 0.25

    /** How sure the intent model has to be to take an action over the door (see [secondOpinion]). */
    private const val SECOND_OPINION = 0.25

    /** And how far clear of its next reading. */
    private const val SECOND_OPINION_MARGIN = 0.1

    /** The least similarity in meaning a guess needs at all - see [meaningfulGuess]. */
    private const val MEANING_LEAST = 0.35f

    /** How far clear of the next skill the nearest must be for the assistant to act on meaning. */
    private const val MEANING_ACT_MARGIN = 0.15f

    /** How the intent model names a word no class knows - see [AssistantIntentModel.abstention]. */
    private const val UNKNOWN_WORD = "unknown"

    /** Below this gap between the model's two best skills, a sentence of known words is a tie. */
    private const val MEANING_TIE = 0.1

    /** How far clear of the next skill the nearest must be for the assistant to ask at all. */
    private const val MEANING_ASK_MARGIN = 0.01f

    /** How far nearer to a skill than to any out-of-scope example a sentence must be. */
    private const val MEANING_OUTSIDE_MARGIN = 0.05f

    /** How far nearer to the skill than to any out-of-scope example a sentence must be to act. */
    private const val MEANING_ACT_OUTSIDE_MARGIN = 0.15f

    /** How much nearer in meaning a reading must be to take another's place - see [meansRather]. */
    private const val MEANING_RATHER = 0.06f

    /** "Zeig mir **lieber** die Notizen", "Show me the notes **instead**". */
    private val RATHER = Regex("""(?<=\S)\s+(?:lieber|stattdessen|eher|instead|rather|raczej|raději|radši)(?=\s|$)""", RegexOption.IGNORE_CASE)

    /** How much nearer to one skill than to another a single thing has to be to be meant for it. */
    private const val CLEARLY_NEARER = 0.12f

    /** How much nearer in meaning the rules' reading may be and still give way - see [secondOpinion]. */
    private const val MEANING_AGAINST = 0.02f

    /** How far clear of the next a reading of the model must be to need no more than the meaning's consent. */
    private const val SURE_OPINION_MARGIN = 0.5

    /** A number standing before a word - an amount, "10 Tage", "3 hours". */
    private val AMOUNT = Regex("(^|\\s)\\d+\\s+\\p{L}")

    /** How many words a sentence needs before its meaning is guessed at. */
    private const val GUESS_WORDS = 2

    /** How many skills nearest in meaning it asks between. */
    private const val MEANING_CHOICES = 2

    /** The confidence an act on meaning reports: modest, it was a guess the rules did not back. */
    private const val MEANING_CONFIDENCE = 0.5f

    /**
     * How much nearer in meaning the door may be than the writing action behind it when a word of
     * writing stands in the sentence - see [writerBehindDoor]. The noun of the door pulls the
     * meaning towards it ("Put lunch with Sarah in my calendar"); the verb says otherwise.
     */
    private const val MEANING_WRITTEN = 0.08f

    /** What a learned writing action reports: under [AssistantPolicy.SURE], so it is confirmed. */
    private const val LEARNED_WRITE_CONFIDENCE = 0.45f

    /** From how likely on a skill is carried out: likelier than all the others together. */
    private const val DECIDED = 0.5f

    /**
     * By how much something has to be likelier than nothing for whoever knows how people talk to be certain of it: where
     * there is only a question so far, and where something else was found.
     */
    private const val CERTAINLY = 0.5f
    private const val CERTAINLY_ELSE = 0.7f

    /** So much likelier than nothing is enough where the app itself holds the same for as likely as this. */
    private const val PERHAPS = 0.1f
    private const val AGREED = 0.35f

    /** So much likelier than the next one something is to be taken without a question. */
    private const val A_LEAD = 1.2f

    /** From here on "before breakfast" tells of no habit, and from there on a "no" in front of a name refuses nothing. */
    private const val NO_HABIT = 0.55f
    private const val NO_REFUSAL = 0.8f

    /** From here on something is to go though no word of it says so. It is asked before it goes in any case. */
    private const val GONE = 0.8f

    /** How likely nothing at all has to be wanted for nothing to be done - where a word of it orders something, and where the app's own words were said. */
    private const val NOT_MEANT = 0.6f
    private const val NOTHING_ORDERED = 0.7f
    private const val SURELY_NOT = 0.9f

    /** Enough to show something instead of asking whether to. */
    private const val WORTH_A_LOOK = 0.25f
    private const val ABOUT_AS_GOOD = 1.5f
    private const val A_SENTENCE = 4
    private const val A_WORD_AND_ANOTHER = 2

    /** So much surer than whoever knows how people talk the app has to be that it is nothing of its own. */
    private const val SURER = 0.2f

    /** How likely it has to be that the sentence is for this app at all before it is asked back. */
    private const val WORTH_ASKING = 0.3f

    /** How much less likely one may be than another and still be as likely as it. */
    private const val AS_LIKELY = 0.05f

    /** From how likely on a skill is worth a button. */
    private const val WORTH_OFFERING = 0.1f

    /** From how likely on an action called by its very name is done and not asked about. */
    private const val WORTH_DOING = 0.2f

    /** ... and what makes something new in the one part of the app the sentence calls by its name. */
    private const val LEAST_NAMED = 0.02f

    /** From how likely on an order is taken for the likeliest thing, and how far that has to be before the next one. */
    private const val STANDING_OUT = 0.25f
    private const val CLEARLY_BEFORE = 1.5f

    /**
     * What a word is worth that turned out to be a **date**.
     *
     * **The case.** "Zeig mir die Arbeitszeiten der letzten Woche" landed on the week view. The
     * word "Woche" stands in that capability's keywords, it is distinctive there, and once
     * distinctiveness started counting it beat the evaluation - on a word that was not a subject at
     * all but half of "letzte Woche". A period says **when**, never **what**: that separation is
     * the whole architecture (concept, section 16), and it was leaking through the one door left
     * open.
     *
     * **Why lower and not zero.** "Diese Woche anzeigen" is a wording the catalogue wrote down for
     * the week view, and a rule that struck its date words out would make its own keyword
     * unreachable. Halved, a date word still carries a sentence that has nothing else in it, and
     * it can no longer outweigh a noun somebody actually named.
     */
    private const val DATE_WEIGHT = 0.5f

    /**
     * The score a match is fully believed at.
     *
     * Three keywords written out, or two plus a word of the title - at that point the sentence has
     * said the same thing more than once and there is nothing left to be unsure about. Everything
     * below it is scaled against this, which is what turns a number on the matcher's own scale
     * into one a rule outside the matcher can read (see [confidenceOf]).
     */
    private const val SCORE_CERTAIN = 12f

    /** How much of the confidence comes from how strongly the winner matched at all. */
    private const val WEIGHT_STRENGTH = 0.6f

    /** And how much from how far clear of the next reading it is. */
    private const val WEIGHT_MARGIN = 0.4f

    /** An alternative is shown when it scored more than this share of the winner - one half. */
    private const val ALTERNATIVE_SHARE = 2

    /**
     * How close the runner-up has to be before a writing action is asked about rather than started.
     *
     * One point: that is a single rung of the scoring ladder (see [SCORE_KEYWORD_PREFIX]), and two
     * readings that far apart were separated by something no user said on purpose.
     */
    private const val AMBIGUOUS_MARGIN = 1

    /** Words a question of knowledge can be recognised by. */
    private val QUESTION_WORDS =
        setOf("wie", "wies", "warum", "wieso", "weshalb", "erklaer", "erklare", "was", "wofuer", "wozu")

    /**
     * The same words in the other languages. Without them an English, Polish or Czech question was
     * a question only when it ended in a question mark - which is typed by roughly nobody on a
     * telephone - and "What do I still have to do" was taken as an order. "Where" and "when" stay
     * out, as "wo" and "wann" do in German: "Kde jsou moje dokumenty" wants the documents opened,
     * not a paragraph about where they are kept.
     */
    private val QUESTION_WORDS_BY_LANGUAGE = mapOf(
        "en" to setOf("what", "whats", "how", "hows", "why", "explain"),
        "pl" to setOf("jak", "jaki", "jaka", "jakie", "jakich", "dlaczego", "czemu", "co", "ile", "ilu", "wyjasnij"),
        "cs" to setOf("jak", "jaky", "jaka", "jake", "proc", "co", "kolik", "vysvetli")
    )

    /** German question words that are ordinary words elsewhere: "It **was** a good day". */
    private val NO_QUESTION_WORDS = mapOf("en" to setOf("was"))

    /**
     * How much longer than the question word the input's word may be.
     *
     * Enough for "erklaere" and "erklaer mir", not enough for "Erklaervideo" - and only for the
     * words long enough to be told by their beginning ([LONG_QUESTION_WORD]): "wash", "Wien" and
     * "Jakub" ask for nothing. A word start was
     * taken as a question word outright once, so asking for a *video* that explains something was
     * read as asking for the explanation - and the video, which is what the sentence named, lost
     * to a help text by exactly the bonus the misreading handed out.
     */
    private const val QUESTION_WORD_SLACK = 2
    private const val LONG_QUESTION_WORD = 6

    /**
     * The ranking behind an answer - for tests and for looking into a wrong one.
     *
     * `understand` says which skill won; this says by how much and against what. That difference
     * matters more than it sounds: nearly every wrong answer the assistant has given was a skill
     * losing by one or two points to something that shared a noun with it, and from the outside
     * those look exactly like a skill that was not understood at all. One shows the pattern, the
     * other only the symptom.
     *
     * Deliberately public and deliberately not used by the assistant itself: nothing here decides
     * anything, it only reports.
     *
     * @return every skill that scored at all, best first.
     */
    fun rank(
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        isOffered: (AssistantSkill) -> Boolean = { true }
    ): List<AssistantScore> {
        val allTokens = tokenize(query)
        val tokens = dated(
            named(
                lookedFor(
                    words(allTokens, index.stopWords, index.language, query), allTokens, index, offered(index, isOffered)
                ),
                allTokens, query, index, offered(index, isOffered)
            ),
            query, today, index.language
        )
        val normalized = normalize(query)
        val weights = weightsFor(query, index, today)

        return offered(index, isOffered)
            .map { entry ->
                entry to scoreSkill(entry, tokens, normalized, index.stopWords, weights)
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .distinctBy { it.first.skill.id }
            .let(::scores)
    }

    /**
     * The answers of the knowledge base in the order the assistant would pick them - for tests and
     * for looking into a wrong explanation, like [rank] for the capabilities. Decides nothing.
     */
    /**
     * What the learned model alone would offer, best first, as capability ids - for measuring it
     * against the corpus. The assistant itself uses it in [learnedClarification] and [secondOpinion].
     */
    fun learnedReading(query: String, index: AssistantIndex): List<String> =
        index.intentModel.predict(query).map { it.skill.id }

    fun rankHelp(query: String, index: AssistantIndex): List<AssistantHelpEntry> =
        index.helpRanker.rank(words(tokenize(query), index.stopWords, query = query)).map { it.first }

    /**
     * The learned model's say when the rules only found the door.
     *
     * The rules read "Welche Termine habe ich demnächst" as the calendar: the subject is named, the
     * question after the coming ones is in words no keyword holds. The intent model was taught such
     * sentences (a host's `trainingRes`) and reads the action. When it is sure of an action of the
     * **same** subject that only reads, that action is taken, with the door offered beside it.
     *
     * Words the catalogue never wrote do not silence the model here: the rules found the screen,
     * the subject is fixed, the model only picks inside it, and a sentence said in the person's own
     * words is exactly the one the rules miss. It reads by the words it knows and lets the others
     * go. An action the rules found is only ever walked back from writing to reading: it is
     * already more precise than the screen, and its unknown words are mostly what it works with -
     * the term looked for, a name, a title.
     *
     * A writing action only behind the door the rules found and only to be confirmed (see
     * [writerBehindDoor]); in a question the writers do not even count as the rival.
     * Never another subject, and never when the sentence
     * asked to open a screen: then the door is the answer.
     */
    private fun secondOpinion(
        ruled: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        if (ruled !is AssistantUnderstanding.Act) return ruled
        val door = ruled.skill.ability == AssistantAbility.OPEN
        // An action the rules found is only swapped for another reading one when the model is far
        // surer than against a door, never for the door itself, and a writing one never while a
        // word of writing stands in the sentence: "Mach mir eine Notiz rein" is the request.
        if (!door && ruled.skill.writes && says(query, index, WRITING)) return ruled
        if (door && says(query, index, setOf(AssistantWordGroup.OPEN))) return ruled
        // A screen inside a capability was named by its own words: the model reads the capability
        // as a whole and has no better pick within it.
        if (ruled.skill.within != null) return ruled
        val parameters = AssistantPeriods.words(query, today) + index.negationWords
        // A question writes nothing: a writing action is no rival to the one that reads.
        val asks = asksQuestion(query, index.language) || asksYesOrNo(query, index.language)
        val all = index.intentModel.predict(query, parameters, within = door).filter { isOffered(it.skill) }
        if (door && !asks) writerBehindDoor(ruled, all, query, index, today)?.let { return it }
        // What the writers held is shared out among the rest: in a question they were never an option.
        val ruledOut = if (asks) all.filter { it.skill.writes }.sumOf { it.support } else 0.0
        val predictions = all.filterNot { asks && it.skill.writes }
            .map { it.copy(support = it.support / (1.0 - ruledOut).coerceAtLeast(MIN_REMAINING_SUPPORT)) }
        val learned = predictions.firstOrNull() ?: return ruled
        // "Halt den Timer nicht an" stops none.
        if (learned.skill.id in index.doing && AssistantSemantics.read(query, index, today).refuses) return ruled
        val runnerUp = predictions.getOrNull(1)?.support ?: 0.0
        if (learned.skill.id == ruled.skill.id || learned.skill.writes ||
            learned.skill.module != ruled.skill.module ||
            learned.support < SECOND_OPINION || learned.support - runnerUp < SECOND_OPINION_MARGIN
        ) {
            return ruled
        }
        // An action the rules found gives way only when the meaning of the sentence
        // ([AssistantVectors]) agrees: "Habe ich heute noch Erinnerungen" is the list the rules
        // found, and the model leaning to the count is no reason by itself - two signals are.
        // Back to the screen, or from one reading action to another, the meaning must clearly
        // agree; from writing to reading, or when the model is far clear of every other reading,
        // it only must not disagree - unless an amount stands in the sentence ("noch 10 Tage"),
        // words the model never reads and the rules did.
        val agreement = when {
            learned.skill.ability == AssistantAbility.OPEN -> MEANING_RATHER
            ruled.skill.writes ||
                (learned.support - runnerUp >= SURE_OPINION_MARGIN && !AMOUNT.containsMatchIn(query)) -> -MEANING_AGAINST
            else -> MEANING_RATHER
        }
        if (!door && !meansRather(query, index, learned.skill, ruled.skill, agreement)) return ruled
        return ruled.copy(
            skill = learned.skill,
            alternatives = (listOf(ruled.skill) + ruled.alternatives).filterNot { it.id == learned.skill.id }
                .take(MAX_ALTERNATIVES)
        )
    }

    /**
     * "Zeig mir meine Wecker" asks to see them and set one: the word for the alarm is the one it is
     * set with. A sentence that shows and writes nothing opens the door of its subject instead -
     * when its meaning is nearer to the door: "Show me the notes about bicycles" is a search that
     * collects its term, and stays one.
     */
    private fun shown(
        read: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        if (read !is AssistantUnderstanding.Act || !read.skill.writes) return read
        if (!says(query, index, setOf(AssistantWordGroup.SHOW)) || says(query, index, WRITING)) return read
        val door = offered(index, isOffered).map { it.skill }.firstOrNull {
            it.module == read.skill.module && it.ability == AssistantAbility.OPEN && it.within == null
        } ?: return read
        if (!meansRather(query, index, door, read.skill, 0f)) return read
        return read.copy(skill = door, alternatives = listOf(read.skill))
    }

    /**
     * The writing action a sentence asked for when the rules only found the door of its subject.
     *
     * "Put lunch with Sarah in my calendar" says calendar, and the calendar opened. The model is
     * sure of a writing action behind that very door and the meaning agrees - it is nearer to the
     * action, or at least not far from it when a word of writing stands in the sentence. The
     * action is then taken with a confidence that always asks before anything is written
     * ([AssistantPolicy.SURE]), and the door is offered beside it.
     *
     * Never when the sentence refuses something or asks to see or find it, and what destroys needs
     * its verb: "All reminders" is the list and not the end of it.
     */
    private fun writerBehindDoor(
        ruled: AssistantUnderstanding.Act,
        predictions: List<AssistantIntentModel.Prediction>,
        query: String,
        index: AssistantIndex,
        today: LocalDate
    ): AssistantUnderstanding.Act? {
        val learned = predictions.firstOrNull() ?: return null
        val runnerUp = predictions.getOrNull(1)?.support ?: 0.0
        if (!learned.skill.writes || learned.skill.module != ruled.skill.module ||
            learned.support < SECOND_OPINION || learned.support - runnerUp < SECOND_OPINION_MARGIN ||
            says(query, index, setOf(AssistantWordGroup.SHOW, AssistantWordGroup.SEARCH))
        ) {
            return null
        }
        val written = says(query, index, WRITING)
        if (learned.skill.destroys && !written) return null
        val agreement = if (written) -MEANING_WRITTEN else 0f
        if (!meansRather(query, index, learned.skill, ruled.skill, agreement)) return null
        if (refusesLearning(AssistantSemantics.read(query, index, today))) return null

        return ruled.copy(
            skill = learned.skill,
            alternatives = (listOf(ruled.skill) + ruled.alternatives).filterNot { it.id == learned.skill.id }
                .take(MAX_ALTERNATIVES),
            confidence = minOf(ruled.confidence, LEARNED_WRITE_CONFIDENCE)
        )
    }

    /** What [AssistantDecision] would weigh for [query], or `null` where the rules settle it alone. */
    internal fun openContextOf(query: String, index: AssistantIndex, today: LocalDate, about: Any? = null, topic: AssistantSkill? = null): AssistantDecision.Context? {
        val ruled = read(query, index, today, { true }) {}
        val meaning = AssistantSemantics.read(query, index, today)
        return if (isOpen(ruled, query, index, meaning, if (about == null) 2 else 1)) contextOf(ruled, query, index, today, meaning, about, topic) { true } else null
    }

    /**
     * Everything known about [query], for [AssistantDecision] to weigh.
     *
     * @param isPart whether it is no more than a part of what was said ([several]).
     */
    private fun contextOf(
        ruled: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        meaning: AssistantMeaning,
        about: Any?,
        topic: AssistantSkill?,
        isPart: Boolean = false,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantDecision.Context {
        // What the app calls "Mailadresse" it is called with a hyphen in it as well. The networks know the halves.
        val joined = index.parts.joined(query)
        val parameters = AssistantPeriods.words(query, today) + index.negationWords
        val vector = AssistantVectors.of(query)
        // What somebody wants sent may speak of anything: "Send mum an email and ask her how the weather is"
        // is for this app, whatever is not.
        val order = AssistantAims.order(query, index.language)
        val heard = listOfNotNull(query, order).map { index.intentModel.opinion(it, parameters) }
        val named = index.parts.of(joined, today).ifEmpty { if (about == null) emptyMap() else mapOf(about to AssistantSubjects.HALF) }
        // "Ich bin morgen um drei beim Friseur" orders nothing, and is told to be written down.
        val aim = AssistantAims.of(query, index.language)
        // ... and "Die Nudeln brauchen neun Minuten" to be counted down.
        val said = if (aim == null) AssistantSayings.aimOf(query, index.language, today) else null
        val isEntered = said != null || aim == null && AssistantAgenda.isEntered(query, index.language, today)
        val isTold = !isEntered && !meaning.isQuestion && AssistantAims.isTold(query, index.language)
        val dealtWith = index.parts.dealingWith(query) + if (isTold) index.parts.writingDown(query) else emptySet()
        return AssistantDecision.Context(
            ruled = ruled,
            points = rank(query, index, today, isOffered).associate { it.skill.id to it.points },
            opinion = heard.minBy { it.outside },
            near = index.intentModel.byMeaning(query).associate { it.first.id to it.second },
            meaning = meaning,
            outside = listOfNotNull(query, order).minOf(index.scopeModel::outside),
            outsideNear = index.outsideMeanings.maxOfOrNull { AssistantVectors.similarity(vector, it) } ?: 0f,
            unknown = index.intentModel.abstention(query, parameters)?.startsWith(UNKNOWN_WORD) == true,
            aim = said ?: if (isEntered) AssistantAim.MAKE else aim,
            aims = index.aims,
            named = named,
            saidSo = index.parts.saidSo(query, today),
            dealtWith = dealtWith,
            viewed = index.viewed,
            isOwn = AssistantAims.isOwn(query, index.language),
            isShown = AssistantAims.isShown(query, index.language),
            unheard = index.intentModel.unheard(query, if (joined == query) parameters else parameters + (tokenize(query) - tokenize(joined).toSet())),
            // "Twelve euros for a kebab" is money spent, whatever it was spent on.
            isElsewhere = dealtWith.isEmpty() && named.values.none { it >= AssistantSubjects.WHOLE } &&
                index.parts.speaksOfElsewhere(query, index.intentModel::isCommon),
            isTold = isTold,
            told = index.told,
            // Half a sentence is an order of its own where the app knows it for one: "am Freitag soll es schütten, also
            // fällt das Grillen aus" sounds like two. And "vergiss den Wecker nicht" sounds like getting rid of it, as
            // "mach das rückgängig" does, which is about what was done and nothing in the app.
            known = if (isPart || AssistantAims.isNotForgotten(query, index.language) || AssistantReferences.undoes(query)) AssistantAcquaintance.Known.NOTHING
            else index.intentModel.acquaintance.of(query, topic),
            isTaught = index.isTaught
        )
    }

    /**
     * The reading of a taught catalogue: everything known about the sentence, weighed at once (see
     * [AssistantDecision]) - or `null` where the rules have the say alone.
     *
     * One scale, three answers. Likely enough, the skill is carried out - a writing one the rules
     * did not find with a confidence that always asks first ([AssistantPolicy.SURE]). Less likely,
     * the two or three that share the likelihood are asked about. And when "none of these" holds
     * most of it, the sentence is not for this app, however loudly one of its words said so.
     *
     * @param about the part of the app the talk is about, for a sentence that names none.
     * @param topic what the last sentence was about ([AssistantAcquaintance.of]).
     * @param isPart whether [query] is no more than a part of what was said.
     */
    private fun weighed(
        ruled: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean,
        about: Any? = null,
        topic: AssistantSkill? = null,
        isPart: Boolean = false
    ): AssistantUnderstanding? {
        val meaning = AssistantSemantics.read(query, index, today)
        if (!isOpen(ruled, query, index, meaning, least = if (about == null) 2 else 1)) return null
        // What an app is taught nothing for, and what nobody else has anything like, the rules read better than any guess.
        if (!index.isTaught && (ruled as? AssistantUnderstanding.Act)?.let { !index.intentModel.acquaintance.knows(it.skill) } == true) return null
        if (ruled is AssistantUnderstanding.Act && (showsAllOf(ruled.skill, tokenize(query), index) || isAnnounced(ruled.skill, query, index, today))) return ruled

        val context = contextOf(ruled, query, index, today, meaning, about, topic, isPart, isOffered)
        // "Müsste heute **nicht** was mit DHL kommen" refuses nothing, and neither does "Vergiss den Zahnarzt nicht".
        val refused = !AssistantAims.isNotForgotten(query, index.language) && (meaning.refuses || meaning.contradicts || AssistantSemanticCategory.NEGATION in meaning) &&
            !(context.aim == AssistantAim.LOOK && (meaning.isQuestion || meaning.asksYesNo)) || AssistantAims.isUnwanted(query, index.language)
        val found = (ruled as? AssistantUnderstanding.Act)?.skill
        // "Peter wird am dritten Mai vierzig, merk dir das": no screen keeps anything.
        val isKept = !meaning.isQuestion && !says(query, index, SHOWING + AssistantWordGroup.SEARCH) &&
            (ordersToKeep(query, index) || AssistantAims.isKept(query, index.language))
        val takesBack = AssistantTakingBack.isMeant(query, index, today)
        // "Read me my note about the move" writes none, whatever a note is mostly asked for.
        val isRead = found != null && changesNothing(found, index) && tokenize(query).firstOrNull { it !in index.stopWords } in READING
        // "Are there eggs on my list" puts none on it, however much of it is said when some are.
        val looks = context.aim == AssistantAim.LOOK
        // "Ich gehe nach der Arbeit einkaufen" asks for no list.
        // Nor does "Lunch was terrible today".
        val tells = context.isTold || context.aim == null && !meaning.isQuestion && !meaning.asksYesNo && !query.trimEnd().endsWith('?') &&
            AssistantAgenda.isPast(query, index.language)
        // "Call me a taxi" rings nobody.
        val notRung = index.parts.notRung(query)
        val skills = offered(index, isOffered).map { it.skill }.distinctBy { it.id }
            .filterNot { looks && !changesNothing(it, index) && it.id !in index.asked }
            .filterNot { isKept && it.ability == AssistantAbility.OPEN || isRead && !changesNothing(it, index) }
        if (skills.isEmpty()) return null
        // "Bitte nicht mehr klingeln" refuses nothing, that is how one asks for silence - and "Kannst du auch Englisch" for a language.
        AssistantSayings.actionOf(query, index.language)?.let(index.parts::doing)?.let { id -> offered(index, isOffered).firstOrNull { it.skill.id == id }?.skill }?.let {
            return AssistantUnderstanding.Act(it, confidence = if (it.writes) LEARNED_WRITE_CONFIDENCE else DECIDED)
        }

        // "Sag mir Bescheid, wenn Susanne schreibt": nothing here waits for that, and it is no message to anybody.
        // What there is of it can be looked at.
        if (AssistantSayings.isToldWhen(query, index.language, today) && context.named[index.parts.doing(AssistantSayings.REMINDER)] != AssistantSubjects.WHOLE) {
            val messages = index.parts.doing(AssistantSayings.MESSAGE)
            val views = skills.filter { messages != null && AssistantSubjects.partOf(it) == messages && changesNothing(it, index) }
            return AssistantUnderstanding.Unclear(
                suggestions = (views.sortedByDescending { it.ability == AssistantAbility.RUN } + skills.filter { AssistantSubjects.partOf(it) == index.parts.doing(AssistantSayings.REMINDER) && context.aims[it.id] == AssistantAim.MAKE })
                    .take(MAX_ALTERNATIVES).ifEmpty { suggestions(offered(index, isOffered)) },
                nearMiss = true
            )
        }

        // "Which lists are there": every part that is called one, and which of them is meant was not said.
        if (looks) index.parts.ofSeveral(query, today).let { several ->
            skills.filter { it.ability == AssistantAbility.OPEN && it.within == null && AssistantSubjects.partOf(it) in several }.takeIf { it.size in 2..MAX_ALTERNATIVES }
        }?.let { return AssistantUnderstanding.NeedsClarification(it, AssistantDoubt.AMBIGUOUS, DECIDED) }

        // "Add order flowers to my list": whichever list that is, there are things to do on it, and the rules found it.
        if (found != null && found.writes && index.parts.tasks != null && AssistantSubjects.partOf(found) == index.parts.tasks && AssistantNeeds.isToDo(query, index.language)) return null

        val shares = AssistantDecision.weigh(skills, context)
        // "Delete the task" ticks none off, makes none and deletes no note, where there is nothing to
        // delete a task with - and that it sounded like one of these says nothing for the others.
        // "Clear the list" does not say which.
        // "Der Senf ist leer" empties nothing.
        val lacks = AssistantNeeds.isLacking(query, today)
        // "Anna is off tomorrow" calls nothing off, and "Vergiss den Zahnarzt nicht" even less.
        val isLeft = isKept || AssistantTakingBack.isSomebodyOff(query, index.language, today)
        fun isOut(skill: AssistantSkill): Boolean = skill.id in notRung || tells && context.aims[skill.id] == AssistantAim.LOOK ||
            (lacks || isLeft) && context.aims[skill.id] == AssistantAim.TAKE || takesBack && skill.writes &&
            (found?.module != null && found.module != skill.module && !isHalfNamed(found, context) || TAKING_AWAY.none { isNamedAfter(skill, it, index) })
        val mostMeant = skills.indices.maxBy { shares[it] }
        val out = skills.indices.filter { isOut(skills[it]) }
        val lost = out.sumOf { shares[it].toDouble() }.toFloat()
        out.forEach { shares[it] = 0f }
        // Nothing is left that would be worth a word, and what sounded like it was ruled out: so is a guess.
        if (mostMeant in out && !isKept && (found == null || tells || lacks || notRung.isNotEmpty()) && skills.indices.all { shares[it] < WORTH_OFFERING }) {
            return AssistantUnderstanding.Unclear(suggestions(offered(index, isOffered)))
        }
        // What was meant most of all is still there, and one of the others it can be no more.
        if (mostMeant !in out && lost < 1f) shares.indices.forEach { shares[it] /= 1f - lost }
        // "The door code is 4711, remember that": an order to keep something is one for this app,
        // whatever it is that is to be kept.
        if (isKept) (1f - shares.last()).let { rest -> if (rest > 0f) shares.indices.forEach { shares[it] = if (it == shares.lastIndex) 0f else shares[it] / rest } }
        val none = shares.last()
        // Where two are as likely as each other, the one the rules found by its words is meant.
        val first = skills.indices.maxBy { shares[it] }
        val byRules = skills.indexOfFirst { it.id == found?.id }
        // "Which flashcards are up today" is no more about all of them for having their name in it.
        val isForDay = byRules >= 0 && AssistantSemanticCategory.DATE in meaning && looks && skills[byRules].ability == AssistantAbility.OPEN &&
            skills[first].module == skills[byRules].module
        if (byRules >= 0 && !isForDay && shares[first] - shares[byRules] < AS_LIKELY) shares[first] = shares[byRules].also { shares[byRules] = shares[first] }
        val likely = skills.indices.sortedByDescending { shares[it] }
        val best = skills[likely.first()]
        // Two views of the same thing - the messages, the unread ones - share a likelihood that is not
        // worth a question: neither writes anything, and the other is offered beside the one shown.
        val views = if (best.writes || best.module == null) emptyList() else
            skills.indices.filter { !skills[it].writes && skills[it].module == best.module && context.aims[skills[it].id] == context.aims[best.id] }
        val share = maxOf(shares[likely.first()], views.sumOf { shares[it].toDouble() }.toFloat())

        // What the rules found themselves has passed their checks. Anything else that writes has not:
        // in a refusal or a question about one's own state the rules keep the say, ...
        val isNew = best.id != found?.id
        if (isNew && best.id in index.doing && (refused || meaning.asksState) && best.id !in context.asked) return null
        // ... and what destroys needs a verb for it. "Erinnerungen komplett auf null" may well mean it:
        // it is asked, with the list beside it.
        if (isNew && best.destroys && share >= DECIDED && context.aim != AssistantAim.TAKE && !says(query, index, WRITING)) {
            val door = skills.firstOrNull {
                it.module == best.module && it.ability == AssistantAbility.OPEN && it.within == null
            } ?: return null
            return AssistantUnderstanding.NeedsClarification(
                candidates = listOf(door, best), doubt = AssistantDoubt.AMBIGUOUS, confidence = share
            )
        }

        // "Do the flowers need water today" waters none: what answers it is the one thing in the same
        // module that only looks. "Can you write something down" asks for it all the same.
        val asksOnly = meaning.asksYesNo && context.aim != AssistantAim.MAKE && meaning.categories.none { it.isCreating } && tokenize(query).none { it in ASKING_A_FAVOUR }
        if (asksOnly && best.module != null && !changesNothing(best, index)) {
            skills.filter { it.module == best.module && it.id !in index.doing && it.ability != AssistantAbility.OPEN }.singleOrNull()
                ?.let { return AssistantUnderstanding.Act(it, alternatives = listOf(best), confidence = maxOf(share, AssistantPolicy.SURE)) }
        }
        // "Die Glühbirne ist gewechselt": where there is a list of things to do, that ticks one off. And "Heute war
        // ich schon joggen" what one means to do every day.
        val done = when {
            refused -> null
            (share < DECIDED || none > share || best.module == index.parts.tasks) && AssistantChores.isDone(query, index.language) -> index.parts.tasks
            tells && share < DECIDED && AssistantAgenda.isPast(query, index.language) -> index.parts.writingDown(query).singleOrNull()
            else -> null
        }
        val finishing = if (done == null) emptyList() else skills.filter {
            it.writes && it.ability != AssistantAbility.OPEN && AssistantSubjects.partOf(it) == done && !isNamedAfter(it, AssistantWordGroup.CREATE, index)
        }
        // Not every catalogue teaches it being told: then it is the one that is neither made nor taken away there.
        (finishing.filter { it.id in index.told }.singleOrNull() ?: finishing.filter { context.aims[it.id] != AssistantAim.TAKE && !isNamedAfter(it, AssistantWordGroup.CANCEL, index) }.singleOrNull())
            ?.takeIf { it.id != found?.id }?.let { ticked ->
                return AssistantUnderstanding.Act(ticked, alternatives = listOf(best).filter { it.id != ticked.id }, confidence = LEARNED_WRITE_CONFIDENCE)
            }

        // "Noah was born on the ninth of October": whoever says so wants that kept, though the sentence orders nothing.
        // "I have swimming every Thursday at five" is something to go to, however much "every" sounds like being reminded.
        val isEntered = AssistantAgenda.isEntered(query, index.language, today)
        val named = context.named.filterValues { it == AssistantSubjects.WHOLE }.keys.singleOrNull()
        // "Füge mein Training am vierten um zwei hinzu": what can only be started now is put down for then.
        val part = if (isEntered && named != null && index.parts.calendar != null &&
            skills.none { AssistantSubjects.partOf(it) == named && context.aims[it.id] == AssistantAim.MAKE && !isNamedAfter(it, AssistantWordGroup.START, index) }
        ) index.parts.calendar else named
        val says = AssistantSayings.aimOf(query, index.language, today)
            ?: AssistantAim.MAKE.takeIf { part == index.parts.calendar && isEntered && (best.module == null || best.module !in context.dealtWith) }
        says?.takeIf { !refused }?.let { does ->
            skills.indices.filter { part != null && AssistantSubjects.partOf(skills[it]) == part && context.aims[skills[it].id] == does }.maxByOrNull { shares[it] }
        }?.takeIf { skills[it].id != found?.id }?.let { meant ->
            return AssistantUnderstanding.Act(
                skills[meant], alternatives = likely.filter { shares[it] >= WORTH_OFFERING && it != meant }.map { skills[it] }.take(MAX_ALTERNATIVES),
                confidence = LEARNED_WRITE_CONFIDENCE
            )
        }

        // Who calls a part of the app by its name and says what is to be done there gets that, whatever
        // else in the sentence was never heard before.
        // "Strike the cheese from the shopping list" takes something away there, however often things are added.
        // "One alarm please" opens no list of them.
        val isAgainst = context.aim == AssistantAim.TAKE && context.aims[best.id] == AssistantAim.MAKE ||
            context.aim == AssistantAim.MAKE && best.ability == AssistantAbility.OPEN && AssistantAims.isOne(query, index.language)
        fun namedAs(skill: AssistantSkill): Float = context.named[skill.id] ?: context.named[AssistantSubjects.partOf(skill)] ?: 0f
        // "Notier, dass wir später kommen": the rules, the name and what is wanted say the same, and what is to be
        // written down may sound like anything. "Schreib Klopapier auf" is no statement, and belongs on a list.
        if (!refused && isNew && found != null && AssistantRequests.reports(query) && namedAs(found) == AssistantSubjects.WHOLE && namedAs(best) == 0f && context.aim != null &&
            context.aims[found.id] == context.aim
        ) return ruled
        // "Schreib Leonie eine Karte" goes to somebody, and only half of a name says "Kundenkarte".
        val isHalf = context.aim == AssistantAim.MAKE && namedAs(best) == AssistantSubjects.HALF && context.mostNamed == AssistantSubjects.WHOLE
        // "Lies mir die Notizen nochmal vor" does not want them counted.
        if (isRead && best.id != found.id && best.module == found.module && found.ability == AssistantAbility.OPEN) return ruled
        val isSentElsewhere = index.parts.doing(AssistantSayings.MESSAGE).let { it != null && it in context.saidSo && AssistantSubjects.partOf(best) != it }
        if (!refused && (share < DECIDED || isAgainst || isHalf || isSentElsewhere)) meantBy(skills, shares, context, index, isHalf)?.let { meant ->
            return AssistantUnderstanding.Act(
                skill = meant,
                alternatives = likely.filter { shares[it] >= WORTH_OFFERING }.map { skills[it] }.filter { it.id != meant.id }.take(MAX_ALTERNATIVES),
                confidence = sureness(meant, context.aim, index)
            )
        }

        // The rules hesitate between two, the networks alone name a third, none of its words was said
        // and more of them are heard outside: too little to write anything down for.
        if (isNew && best.writes && ruled is AssistantUnderstanding.NeedsClarification && best.id !in context.asked &&
            context.points[best.id] == null && context.outside > EVEN
        ) return AssistantUnderstanding.NeedsClarification(
            candidates = (listOf(best) + ruled.candidates).distinctBy { it.id }.take(MAX_ALTERNATIVES),
            doubt = AssistantDoubt.AMBIGUOUS, confidence = share
        )

        // "What's on my list", "Clear the list": which one is not said, and there may be only one that can be meant.
        if (!refused && share < DECIDED && meaning.categories.isNotEmpty()) meantByHalves(skills, shares, context, index).let { meant ->
            if (meant.size == 1) return AssistantUnderstanding.Act(
                skill = meant.single(), alternatives = likely.filter { shares[it] >= WORTH_OFFERING }.map { skills[it] }.filter { it.id != meant.single().id }.take(MAX_ALTERNATIVES),
                confidence = sureness(meant.single(), context.aim, index)
            )
            if (meant.size > 1) return AssistantUnderstanding.NeedsClarification(meant.take(MAX_ALTERNATIVES), AssistantDoubt.AMBIGUOUS, share)
        }

        // "Nimm die Eier von der Liste" puts none on it, however often that is wanted of eggs: what takes something
        // away there is offered, and the list itself. "Dark Mode aus" is for what switches it, there is nothing else.
        if (!refused && context.aim == AssistantAim.TAKE && context.aims[best.id] == AssistantAim.MAKE) {
            val there = skills.filter { AssistantSubjects.partOf(it) == AssistantSubjects.partOf(best) }
            val taking = there.filter { context.aims[it.id] == AssistantAim.TAKE }
            val offered = taking + there.filter { it.ability == AssistantAbility.OPEN && it.within == null }
            if (taking.isNotEmpty()) return if (offered.size > 1) AssistantUnderstanding.NeedsClarification(offered.take(MAX_ALTERNATIVES), AssistantDoubt.AMBIGUOUS, share)
            else AssistantUnderstanding.Unclear(offered, nearMiss = true)
        }

        // An order wants something done, and one thing that does it stands out: that is it, and it is asked
        // about once more as whatever writes on a guess is. A question or a statement may want nothing. And nothing is
        // emptied for standing out: "trag den Müll runter".
        val standsOut = !refused && best.writes && !best.destroys && context.aim != null && !looks && context.aims[best.id].let { it == null || it == context.aim } &&
            share >= STANDING_OUT && share >= (if (isNew) none else none / 2) && share >= (likely.getOrNull(1)?.let { shares[it] } ?: 0f) * CLEARLY_BEFORE
        if (share >= DECIDED || standsOut) {
            // The same skill by two ways. A reading becomes surer by that; what writes keeps the
            // doubt the rules had, and is asked about where they would have asked.
            if (!isNew) {
                // "Should I stop the timer" stops none.
                if (asksOnly && best.id in index.doing) return ruled.copy(confidence = minOf(ruled.confidence, LEARNED_WRITE_CONFIDENCE))
                return if (best.writes) ruled else ruled.copy(confidence = maxOf(ruled.confidence, share))
            }
            return AssistantUnderstanding.Act(
                skill = best,
                alternatives = (listOfNotNull(found) + likely.drop(1).filter { shares[it] >= WORTH_OFFERING }.map { skills[it] })
                    .distinctBy { it.id }.take(MAX_ALTERNATIVES),
                confidence = sureness(best, context.aim, index, share),
                scores = (ruled as? AssistantUnderstanding.Act)?.scores.orEmpty()
            )
        }

        if (isKept && share < WORTH_OFFERING) return AssistantUnderstanding.NeedsClarification(
            candidates = likely.take(MAX_ALTERNATIVES).map { skills[it] }.filter { it.writes }.ifEmpty { return null },
            doubt = AssistantDoubt.AMBIGUOUS, confidence = share
        )
        if (1f - none < WORTH_ASKING) {
            return if (ruled is AssistantUnderstanding.Unclear && !ruled.nearMiss) ruled
            else AssistantUnderstanding.Unclear(suggestions(offered(index, isOffered)))
        }
        val choices = likely.filter { shares[it] >= WORTH_OFFERING }.map { skills[it] }
            .filterNot { it.writes && refused }.take(MAX_ALTERNATIVES)
            .ifEmpty {
                // "The meeting was dull" names the calendar and wants nothing of it: the rules went by
                // that one word, and everything else speaks for "none of these".
                val isDoubted = found != null && !refused && none >= share &&
                    skills.indexOf(found).let { it >= 0 && shares[it] < WORTH_OFFERING }
                return if (isDoubted) AssistantUnderstanding.Unclear(suggestions = listOf(found), nearMiss = true) else null
            }
        // A choice of one is no choice: it is offered as the nearest thing there is.
        return if (choices.size == 1) AssistantUnderstanding.Unclear(suggestions = choices, nearMiss = true)
        else AssistantUnderstanding.NeedsClarification(
            candidates = choices,
            doubt = if (refused) AssistantDoubt.NEGATED else AssistantDoubt.AMBIGUOUS,
            confidence = share
        )
    }

    /** What [query] may have meant, the likeliest first - for whoever says that it was not what it was taken for. */
    internal fun candidates(query: String, index: AssistantIndex, today: LocalDate, isOffered: (AssistantSkill) -> Boolean): List<AssistantSkill> {
        val skills = offered(index, isOffered).map { it.skill }.distinctBy { it.id }
        if (skills.isEmpty()) return emptyList()
        val context = contextOf(read(query, index, today, isOffered) {}, query, index, today, AssistantSemantics.read(query, index, today), null, null, isOffered = isOffered)
        val shares = AssistantDecision.weigh(skills, context)
        return skills.indices.sortedByDescending { shares[it] }.map { skills[it] }
    }

    /**
     * What [query] asks for in a talk about [topic] where it names nothing itself: "only the last one" after
     * the photos, "hab ich gemacht" after the plants. What the talk is about counts as said - and `null` where
     * the sentence leads somewhere else all the same.
     */
    internal fun goingOn(
        query: String,
        topic: AssistantSkill,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding.Act? {
        if (topic.module == null || index.parts.of(query, today).isNotEmpty() || index.parts.dealingWith(query).isNotEmpty()) return null
        val ruled = read(query, index, today, isOffered) {}
        val act = weighed(ruled, query, index, today, isOffered, about = AssistantSubjects.partOf(topic), topic = topic)
        // "Take it off again" is said of the bread, not of everything on the list.
        if (act is AssistantUnderstanding.Act && act.skill.module == topic.module) return act.takeUnless { it.skill.destroys && !takesAway(query, index) }

        val said = tokenize(query)
        val there = offered(index, isOffered).map { it.skill }.filter { it.module == topic.module && it.ability != AssistantAbility.OPEN }
        // "Schon erledigt": of all that can be done there one thing is told of when it is done.
        if (AssistantAims.isDone(said)) return there.singleOrNull { it.id in index.told }
            ?.let { AssistantUnderstanding.Act(it, confidence = LEARNED_WRITE_CONFIDENCE) }
        if (said.size > MOST_GOING_ON || there.isEmpty()) return null
        // "Who is next" after the birthdays: what the networks hear in it, of what there is to be heard here.
        val meaning = AssistantSemantics.read(query, index, today)
        if (meaning.refuses || meaning.contradicts || AssistantSemanticCategory.NEGATION in meaning) return null
        val opinion = index.intentModel.opinion(query, AssistantPeriods.words(query, today) + index.negationWords)
        val looks = AssistantAims.of(query, index.language) == AssistantAim.LOOK
        val isToGo = isToGo(query, index, today)
        // "I want to keep them all" sounds like clearing them, and says the opposite.
        val likely = there.filterNot { looks && !changesNothing(it, index) || it.destroys && !isToGo }.sortedByDescending { opinion.shares[it.id] ?: 0.0 }
        val share = opinion.shares[likely.firstOrNull()?.id] ?: 0.0
        val next = likely.getOrNull(1)?.let { opinion.shares[it.id] } ?: 0.0
        val elsewhere = opinion.shares.filterKeys { id -> there.none { it.id == id } }.values.maxOrNull() ?: 0.0
        if (share < WORTH_GOING_ON || share < CLEARLY_BEFORE * next || share < WORTH_GOING_ON * opinion.outside + elsewhere * EVEN / 2) return null
        return AssistantUnderstanding.Act(likely.first(), confidence = sureness(likely.first(), AssistantAims.of(query, index.language), index))
    }

    /**
     * How sure a reading is that the rules did not find by its words. What writes is asked about first - and so is what
     * starts or stops something where the sentence does not say so itself: "Leave it on" sounds like the timer, and like
     * stopping it. What it does say, as "Kill the timer" does, is done.
     */
    private fun sureness(skill: AssistantSkill, aim: AssistantAim?, index: AssistantIndex, share: Float = DECIDED): Float {
        val does = index.aims[skill.id]
        return if (skill.writes || skill.id in index.doing && does != null && does != aim) LEARNED_WRITE_CONFIDENCE else share
    }

    /** How many words a sentence has at most that only goes on, and how much of it the networks have to hear. */
    private const val MOST_GOING_ON = 6
    private const val WORTH_GOING_ON = 0.15

    /** Whether the part [skill] belongs to is spoken of by no more than half of its name: "the **list**". */
    private fun isHalfNamed(skill: AssistantSkill, context: AssistantDecision.Context): Boolean =
        context.named[AssistantSubjects.partOf(skill)] == AssistantSubjects.HALF

    /**
     * What a sentence may want of the parts it calls by half of their name, best first: "What's on my **list**"
     * is about the tasks or about the shopping, and "Clear the list" only about what can be cleared.
     */
    private fun meantByHalves(skills: List<AssistantSkill>, shares: FloatArray, context: AssistantDecision.Context, index: AssistantIndex): List<AssistantSkill> {
        val aim = context.aim ?: return emptyList()
        if (context.named.isEmpty() || context.named.values.any { it == AssistantSubjects.WHOLE }) return emptyList()
        return context.named.keys.mapNotNull { part ->
            skills.indices.filter { at -> AssistantSubjects.partOf(skills[at]) == part && if (aim == AssistantAim.LOOK) changesNothing(skills[at], index) else context.aims[skills[at].id] == aim }
                .maxByOrNull { shares[it] }
        }.distinct().filter { shares[it] >= WORTH_OFFERING }.sortedByDescending { shares[it] }.map(skills::get)
    }

    /**
     * What a sentence wants of the one part of the app it calls by its name: "Did my mum send me an
     * **email**" is shown the messages, "**Delete** the **alarm** for Wednesday" gets what takes one back.
     *
     * A view is a better answer than none, and changes nothing. What writes has to be the likeliest
     * thing in that part, and that part the likeliest of all.
     */
    private fun meantBy(
        skills: List<AssistantSkill>, shares: FloatArray, context: AssistantDecision.Context, index: AssistantIndex, isHalf: Boolean = false
    ): AssistantSkill? {
        val names = context.named.filterValues { it == AssistantSubjects.WHOLE }.keys
        if (names.isEmpty()) return null
        val best = skills.indices.maxBy { shares[it] }
        // "Mute the speaker": the action itself was called by its name.
        if (skills[best].id in names && skills[best].ability != AssistantAbility.OPEN && shares[best] >= WORTH_DOING) return skills[best]
        skills.indices.singleOrNull { skills[it].id in names && skills[it].ability == AssistantAbility.RUN && shares[it] >= WORTH_OFFERING }
            ?.takeIf { context.aim != AssistantAim.LOOK }?.let { return skills[it] }
        val part = names.map { name -> index.skills.firstOrNull { it.skill.id == name }?.let { AssistantSubjects.partOf(it.skill) } ?: name }.distinct().singleOrNull() ?: return null
        val there = skills.indices.filter { AssistantSubjects.partOf(skills[it]) == part }
        if (context.aim == AssistantAim.LOOK) {
            val views = there.filter { changesNothing(skills[it], index) }
            // "What did I write down about the move" asks for the search, and "the notes" for whatever fits best.
            return (views.singleOrNull { skills[it].id in names && skills[it].ability != AssistantAbility.OPEN } ?: views.maxByOrNull { shares[it] })?.let(skills::get)
        }
        val fits = there.filter { context.aims[skills[it].id] == context.aim }
        // "Leg den neuen Nachbarn an": of what is done with people, the one thing that makes a new one.
        val made = if (AssistantSemanticCategory.CREATE in context.meaning) fits.filter { isNamedAfter(skills[it], AssistantWordGroup.CREATE, index) } else emptyList()
        val meant = made.ifEmpty { fits }.maxByOrNull { shares[it] } ?: return null
        // Something of that part is to go, and there is one thing that does it. What makes something new
        // may be for another app: "Book me a parcel service".
        // "Powiadom mnie o szóstej, żebym ..." was said in so many words, whatever is to be done then.
        return if (context.aim == AssistantAim.TAKE || part in context.saidSo ||
            shares[meant] >= LEAST_NAMED && (isHalf || best in there || shares.last() > shares[best])
        ) skills[meant] else null
    }

    /**
     * Whether one of the parts of [query] orders something to be kept: "Nicht vergessen, ...", "..., merk
     * dir das". "Erinnerungen" begins like "erinnere" and orders nothing.
     */
    private fun ordersToKeep(query: String, index: AssistantIndex): Boolean = query.split(',', ';', ':', '.').any { part ->
        // "Vergiss es" keeps nothing.
        if (AssistantReferences.cancels(part)) return@any false
        val verb = tokenize(part).firstOrNull { it !in index.stopWords } ?: return@any false
        AssistantContents.keeps(listOf(verb)) && !isPlace(verb, index)
    }

    /** What only looks: a search asks for its word first, and writes as little as a screen. */
    private fun changesNothing(skill: AssistantSkill, index: AssistantIndex): Boolean =
        skill.id !in index.doing || isNamedAfter(skill, AssistantWordGroup.SEARCH, index)

    /** "Czy możesz ...", "Can you ...": the shape of a question and an order. */
    private val ASKING_A_FAVOUR = setOf(
        "kannst", "koenntest", "koennen", "koennten", "wuerdest", "can", "could", "would", "mozesz", "moglbys", "moglabys", "muzes", "mohl", "mohla"
    )

    /** From here on more speaks for "outside" than against it. */
    private const val EVEN = 0.5

    private val STOPPING = setOf(AssistantWordGroup.STOP)
    private val TAKING_AWAY = STOPPING + AssistantWordGroup.CANCEL

    /** What asks to have something read out. */
    private val READING = setOf("lies", "lese", "vorlesen", "read", "przeczytaj", "czytaj", "precti", "cti")

    /** Whether [word] is what a screen is called, or a German noun made of a verb: "Erinnerung", "Erinnerungsliste". */
    internal fun isPlace(word: String, index: AssistantIndex): Boolean = MADE_NOUN in word ||
        index.skills.any { entry -> entry.skill.ability == AssistantAbility.OPEN && entry.keywords.any { word in it.split(SPACE) } }

    private const val MADE_NOUN = "ung"

    /**
     * Whether [ruled] leaves anything to decide.
     *
     * What the grammar of a sentence settled stays settled: a refusal, a contradiction, a question
     * that wants an explanation, a correction. A noun by itself has no context
     * to weigh - "Alle Erinnerungen" is the list, whatever is said about them elsewhere - and small
     * talk and sums are no requests at all. And what a "nicht" reaches is a matter of clauses: the
     * rules follow it there, the networks only know that it was said.
     */
    private fun isOpen(
        ruled: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        meaning: AssistantMeaning,
        least: Int = 2
    ): Boolean {
        val tokens = tokenize(query)
        // "Eine Notiz bitte": a noun by itself, and what is wanted with it is said all the same.
        // And "Mein Arbeitsplan" is what is on.
        val enough = if (AssistantAims.of(query, index.language) == AssistantAim.MAKE || AssistantAgenda.isMeant(query, index.language, Assistant.today())) 1 else least
        if (tokens.count { it !in BESIDE_A_NOUN } < enough || smallTalk(query, index) != null) return false
        if (CALCULATION.containsMatchIn(normalize(query)) || corrected(query, tokens, index) != null) return false
        return when (ruled) {
            is AssistantUnderstanding.Act ->
                // "Vergiss den Termin mit Lena nicht" refuses nothing. And a number that names one thing settles which it is.
                ruled.skill.within == null && !isItem(ruled.skill, meaning, query) && (AssistantSemanticCategory.NEGATION !in meaning || AssistantAims.isNotForgotten(query, index.language))
            // Something to put down for a day, and the sentence does not say where: that is asked,
            // however likely one of the places is.
            // With a time of day as well - "Put the dentist on Friday at ten" - what it is has a say.
            is AssistantUnderstanding.NeedsClarification -> ruled.doubt == AssistantDoubt.AMBIGUOUS &&
                    (AssistantSemanticCategory.TIME in meaning || undirectedCreate(index.skills, meaning, meaning.isQuestion, emptySet()) == null)
            is AssistantUnderstanding.Unclear -> true
            is AssistantUnderstanding.Explain -> false
        }
    }

    /** "Zeig mir **alle** Notizen": every one of them is the list, and nothing else was said. */
    private fun showsAllOf(skill: AssistantSkill, tokens: List<String>, index: AssistantIndex): Boolean {
        if (skill.ability != AssistantAbility.OPEN) return false
        val own = index.skills.filter { it.skill.id == skill.id }.flatMap { it.keywords }.flatMap { it.split(SPACE) }
        return tokens.any { it in EVERY } &&
            tokens.all { it in BESIDE_A_NOUN || it in index.stopWords || it in own || says(it, index, SHOWING) }
    }

    /** "**Neue Notiz**: Liebe Nachbarn, ...": what stands in front of the colon says what it is, and behind it stands anything. */
    private fun isAnnounced(skill: AssistantSkill, query: String, index: AssistantIndex, today: LocalDate): Boolean {
        if (!skill.writes || skill.ability == AssistantAbility.OPEN) return false
        val head = query.substringBefore(':', "")
        return tokenize(head).size in 1..MAX_NAMING_HEAD && index.parts.of(head, today)[AssistantSubjects.partOf(skill)] == AssistantSubjects.WHOLE
    }

    private val EVERY = setOf("alle", "alles", "saemtliche", "all", "wszystkie", "wszystkich", "vsechny", "vsechna", "vsech")

    /** Whether [query] is nearer in meaning to [rather] than to [than], by more than [by]. */
    private fun meansRather(
        query: String,
        index: AssistantIndex,
        rather: AssistantSkill,
        than: AssistantSkill,
        by: Float
    ): Boolean {
        val near = index.intentModel.byMeaning(query)
        val one = near.firstOrNull { it.first.id == rather.id }?.second ?: return false
        val other = near.firstOrNull { it.first.id == than.id }?.second ?: return true
        return one - other > by
    }

    /** The word groups that write something - see [secondOpinion]. */
    private val WRITING = setOf(
        AssistantWordGroup.CREATE, AssistantWordGroup.REQUEST, AssistantWordGroup.TAKE,
        AssistantWordGroup.COPY, AssistantWordGroup.START, AssistantWordGroup.STOP,
        AssistantWordGroup.REPORT, AssistantWordGroup.CANCEL, AssistantWordGroup.CHANGE
    )

    /** Whether [query] has a word for deleting or calling something off. What destroys needs one. */
    internal fun takesAway(query: String, index: AssistantIndex): Boolean = says(query, index, TAKING_AWAY)

    /** Whether [query] wants something gone in whatever words: "weg damit", "brauch ich doch nicht mehr". */
    internal fun isToGo(query: String, index: AssistantIndex, today: LocalDate): Boolean =
        takesAway(query, index) || AssistantAims.of(query, index.language) == AssistantAim.TAKE || AssistantTakingBack.isMeant(query, index, today)

    /** Whether [query] has a word for stopping what runs. */
    internal fun stops(query: String, index: AssistantIndex): Boolean = says(query, index, STOPPING)

    /** Whether the sentence carries a word of one of these groups - "öffne", "trag ein", "otwórz". */
    private fun says(query: String, index: AssistantIndex, groups: Set<AssistantWordGroup>): Boolean {
        val vocabulary = AssistantVocabulary.groups(index.language)
        val openers = groups.flatMap { vocabulary[it].orEmpty() }
            .map { AssistantEngine.tokenize(it) }
        val tokens = tokenize(query)
        return openers.any { opener -> opener.isNotEmpty() && tokens.windowed(opener.size).any { it == opener } } ||
                tokens.any { token -> openers.any { it.size == 1 && token.length > 3 && sameWord(token, it[0]) } }
    }

    /**
     * How sure a match is, on a scale that means something outside the matcher.
     *
     * **Two signals, and both are needed.** How strongly the winner matched says whether the user
     * named the thing at all; how far clear of the next reading it is says whether the matcher had
     * a choice to get wrong. Either on its own is misleading: a sentence can score twenty points
     * for two capabilities at once, and a sentence that scores four for exactly one is the
     * clearest input there is.
     *
     * Nothing here is a guessed percentage (see the concept, section 14). The strength is the score
     * against [SCORE_CERTAIN], the margin is the gap as a share of the winner, and the weights say
     * which of the two counts for more.
     *
     * **Which runner-up.** The nearest reading of another **subject**, not simply the second row
     * of the ranking. Inside one module the second row is the door to the room the action happens
     * in, or the week view beside the month view; those are settled by what the user said (see
     * [preferAction]) and they are offered beside the answer anyway. Counting them as rivals made
     * one correct sentence in seven look like a coin flip - and a coin flip is queried, so the
     * assistant would have interrupted itself on sentences it had understood perfectly.
     *
     * @param points what the winner scored.
     * @param runnerUp what the nearest reading of another subject scored - `0` when there was none.
     */
    fun confidenceOf(points: Int, runnerUp: Int): Float {
        if (points <= 0) return 0f

        val strength = (points / SCORE_CERTAIN).coerceAtMost(1f)
        val margin = ((points - runnerUp).toFloat() / points).coerceIn(0f, 1f)

        return (strength * WEIGHT_STRENGTH + margin * WEIGHT_MARGIN).coerceIn(0f, 1f)
    }

    /**
     * The weights for **this** input: the catalogue's own, with the date words turned down.
     *
     * Which words were a date is only knowable per sentence - "Woche" is a subject in "Wochenansicht
     * anzeigen" and a parameter in "letzte Woche" - so it cannot be settled once in the index. See
     * [DATE_WEIGHT].
     */
    private fun weightsFor(
        query: String,
        index: AssistantIndex,
        today: LocalDate
    ): Map<String, Float> {
        if (index.weights.isEmpty()) return index.weights

        val dates = AssistantPeriods.words(query, today)

        return if (dates.isEmpty()) {
            index.weights
        } else {
            index.weights + dates.associateWith { (index.weights[it] ?: 1f) * DATE_WEIGHT }
        }
    }

    /** A scored ranking, best first. */
    private fun scores(ranked: List<Pair<AssistantSkillEntry, Int>>): List<AssistantScore> =
        ranked.map { (entry, points) -> AssistantScore(entry.skill, points) }

    /**
     * Whether two capabilities are about the same thing.
     *
     * The module says so, or the screen: an action hangs on the screen of its feature, and a host
     * without modules has nothing else to say it with. There "Erinnere mich morgen um 9" counted
     * the list of the reminders as a rival, and a clear sentence was asked about once more before
     * anything began. Two skills with neither in common are two subjects, however alike their
     * names look.
     */
    private fun sameSubject(one: AssistantSkill, other: AssistantSkill): Boolean =
        (one.module != null && one.module == other.module) || (one.route != null && one.route == other.route)

    /**
     * Matches an input.
     *
     * @param query the user's input, raw.
     * @param index the lookup index from the screen.
     * @param isOffered which skills may be offered at all - see `AssistantSkill.isOffered`. A
     * question rather than a flag, because there is more than one reason a skill falls away (the
     * demo state, a module not released) and the matcher is to know none of them. The default
     * offers everything, which is what the matcher tests want.
     * @param today the day relative dates are counted from - the semantic layer reads them (see
     * [AssistantSemantics]). A parameter so a test does not have to wait for tomorrow.
     */
    fun understand(
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        isOffered: (AssistantSkill) -> Boolean = { true }
    ): AssistantUnderstanding = interpret(query, index, today, isOffered).result

    /**
     * The same reading, with the work it took counted.
     *
     * Every number comes from this one pass - what was tokenised, what it meant, how much of the
     * catalogue was looked at, how long it ran. Nothing is estimated and nothing is repeated to be
     * measured; see [AssistantTurnUsage].
     *
     * @param conversation which conversation the turn belongs to, for the log. `0` for a caller
     * that keeps none.
     * @param lessons what this person's own choices taught (see [AssistantLessons]).
     */
    fun interpret(
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        isOffered: (AssistantSkill) -> Boolean = { true },
        conversation: Long = 0L,
        lessons: AssistantLessons = AssistantLessons.NONE
    ): AssistantReading {
        val started = System.nanoTime()
        var counted = AssistantCount()
        val query = AssistantSelfCorrection.settled(AssistantPoliteness.without(query, index.language), index, today)

        // What this person showed the same words to mean goes before what the app wrote.
        val owners = if (lessons.same(query, today) != null) emptyList() else index.writtenFor(query).filter { skill -> offered(index, isOffered).any { it.skill.id == skill.id } }
        val written = owners.singleOrNull()
        val read = written?.let { skill -> asWritten(skill, read(query, index, today, isOffered) { counted = it }) }
            ?: several(query, index, today, isOffered, lessons) { counted += it }
            ?: one(query, index, today, isOffered, lessons) { counted = it }
        fun again(said: String) = one(said, index, today, isOffered, lessons) { more -> counted += more }
        // Of a refusal no other wording is tried: "schick ihr nichts" is no message that says "nichts".
        val isRefusal = read is AssistantUnderstanding.Unclear && read.suggestions.isEmpty()
        val result = if (written != null || isRefusal) read else oneOf(owners, plainly(read, query, index, today, ::again)).let { plain ->
            // "Neue notz Wlan geht nicht": the slip hides what the rest of it is about.
            if (plain is AssistantUnderstanding.Act || plain is AssistantUnderstanding.Explain) plain
            else index.parts.spelled(query)?.takeIf { said -> AssistantAims.of(said, index.language).let { it == AssistantAim.MAKE || it == AssistantAim.TAKE } }
                ?.let(::again)?.let { it as? AssistantUnderstanding.Act }
                ?.let { if (it.skill.writes) it.copy(confidence = minOf(it.confidence, LEARNED_WRITE_CONFIDENCE)) else it } ?: plain
        }
        val micros = (System.nanoTime() - started) / NANOS_PER_MICRO

        return AssistantReading(
            unknownWords = AssistantSemantics.read(query, index, today).tokens
                .filter { it.category == AssistantSemanticCategory.UNKNOWN }
                .map { it.rawValue }
                .distinct(),
            result = result,
            usage = AssistantTurnUsage(
                at = System.currentTimeMillis(),
                conversation = conversation,
                inputTokens = counted.inputTokens,
                semanticTokens = counted.semanticTokens,
                comparedPhrases = counted.comparedPhrases,
                comparedTexts = counted.comparedTexts,
                microseconds = micros,
                outcome = AssistantUsageOutcome.of(result),
                skill = when (result) {
                    is AssistantUnderstanding.Act -> result.skill.id
                    is AssistantUnderstanding.Explain -> result.skill?.id
                    is AssistantUnderstanding.NeedsClarification ->
                        result.candidates.firstOrNull()?.id

                    is AssistantUnderstanding.Unclear -> null
                },
                confidence = when (result) {
                    is AssistantUnderstanding.Act -> result.confidence
                    is AssistantUnderstanding.NeedsClarification -> result.confidence
                    else -> 0f
                }
            )
        )
    }

    /** What the app itself wrote down for [skill] is that and nothing else; what the rules [read] in it is offered beside it. */
    private fun asWritten(skill: AssistantSkill, read: AssistantUnderstanding): AssistantUnderstanding.Act {
        val found = read as? AssistantUnderstanding.Act
        return if (found?.skill?.id == skill.id) found.copy(confidence = 1f)
        else AssistantUnderstanding.Act(skill, alternatives = listOfNotNull(found?.skill), scores = found?.scores.orEmpty())
    }

    /** The app wrote the same words down for all of [owners]: where nothing tells clearly which one is meant, the person does. */
    private fun oneOf(owners: List<AssistantSkill>, read: AssistantUnderstanding): AssistantUnderstanding =
        if (owners.isEmpty() || read is AssistantUnderstanding.Explain || read is AssistantUnderstanding.Act && read.confidence >= CLEARLY) read
        else AssistantUnderstanding.NeedsClarification(owners.take(MAX_ALTERNATIVES), AssistantDoubt.AMBIGUOUS, AssistantPolicy.DOUBT)

    /** Reads [query] as one request, whatever stands in it - or as one of [several], when it [isPart] of a sentence. */
    private fun one(
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean,
        lessons: AssistantLessons,
        isPart: Boolean = false,
        count: (AssistantCount) -> Unit
    ): AssistantUnderstanding {
        val ruled = read(query, index, today, isOffered, count)
        // "Nein, zapomnij o tym": nothing is to be forgotten there. A single "cancel" may be what an app can do.
        if (AssistantReferences.cancels(query) && tokenize(query).size > 1 && !stops(query, index)) return AssistantUnderstanding.Unclear(emptyList())
        // "Schick ihr bloß nichts" has all the words of a message in it, and wants none.
        if (AssistantAims.isUnwanted(query, index.language)) return AssistantUnderstanding.Unclear(emptyList())
        // The part the rules went by is the part the model is asked about: what was said no to in
        // front of it would only lead it astray.
        val asked = corrected(query, tokenize(query), index) ?: query
        // "Wie entferne ich einen Rotweinfleck": the way to something nothing here has to do with.
        if (ruled is AssistantUnderstanding.NeedsClarification && ruled.doubt == AssistantDoubt.NEGATED && AssistantAims.isWay(query, index.language) &&
            index.parts.of(query, today).isEmpty() && index.parts.dealingWith(query).isEmpty()
        ) return AssistantUnderstanding.Unclear(suggestions(offered(index, isOffered)))
        val read = weighed(ruled, asked, index, today, isOffered, isPart = isPart) ?: shown(
            secondOpinion(withinScope(ruled, query, index, isOffered), asked, index, today, isOffered),
            query, index, isOffered
        )
        val named = named(narrowed(read, query, index, today, isOffered), query, index, today, isOffered)
        val found = takenBack(named, query, index, today, isOffered)
        return taught(if (isPart) found else certainly(found, ruled, query, index, today, isOffered), query, index, today, isOffered, lessons)
    }

    /**
     * [found], unless whoever knows how people talk is certain that it is something else ([AssistantAcquaintance]).
     *
     * The rules, and what the app was taught, end where they never heard the like: at a word misspelt, a sum in the middle
     * of a note, a "no" that refuses nothing - "bis morgen früh will ich nichts hören". What kind of wish that is, is no
     * question for anybody who knows people. Which of the skills for it is meant, the app knows best.
     */
    private fun certainly(
        found: AssistantUnderstanding,
        ruled: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        if (found is AssistantUnderstanding.Explain || found is AssistantUnderstanding.Act && found.requests.isNotEmpty()) return found
        val known = index.intentModel.acquaintance.of(query)
        val act = found as? AssistantUnderstanding.Act
        // "Lass alle Wecker an" sounds like stopping them to everybody who only hears what it is about.
        if (act != null && index.aims[act.skill.id] == AssistantAim.TAKE && AssistantAims.isHeld(query) && AssistantAims.of(query, index.language) != AssistantAim.TAKE) {
            return AssistantUnderstanding.Unclear(act.alternatives.filter { index.aims[it.id] == AssistantAim.LOOK }, nearMiss = true)
        }
        // "I go running before dinner" tells of a habit, and nobody has the address of Santa Claus. What begins this
        // very moment is meant by none of them, and what is only put down may well be, where it is certain enough.
        fun isIdle(skill: AssistantSkill): Boolean = tokenize(query).let { said ->
            skill.id in index.doing && AssistantAims.of(query, index.language) == null && AssistantAims.isBeforeOrAfter(said) &&
                (skill.id !in known.kind || known.certainty < NO_HABIT || isNamedAfter(skill, AssistantWordGroup.START, index)) ||
                index.aims[skill.id] != AssistantAim.MAKE && AssistantNames.isHomeInATale(said)
        }
        if (act != null && act.confidence < AssistantPolicy.SURE && isIdle(act.skill)) return AssistantUnderstanding.Unclear(emptyList())
        // "Kallender": a single word that is the name of something here, misspelt or not, is that.
        if (act != null && tokenize(query).size == 1) return found
        // "My sister has a hundred unread messages": it is about something the app shows, and nobody wants to see it.
        val shown = when (found) {
            is AssistantUnderstanding.Act -> listOf(found.skill)
            is AssistantUnderstanding.NeedsClarification -> found.candidates.takeIf { found.doubt != AssistantDoubt.CONTRADICTION && found.doubt != AssistantDoubt.NEGATED }
            is AssistantUnderstanding.Unclear -> found.suggestions.takeIf { found.nearMiss && it.isNotEmpty() }
            is AssistantUnderstanding.Explain -> null
        }
        if (shown != null && tokenize(query).size > A_WORD_AND_ANOTHER && known.nothing >= NOT_MEANT && shown.all(index.intentModel.acquaintance::knowsWell) && (act == null || act.confidence < 1f || known.nothing >= SURELY_NOT) &&
            (AssistantAims.of(query, index.language) == null || known.nothing >= if (act == null || act.confidence <= AssistantPolicy.SURE) NOTHING_ORDERED else SURELY_NOT) && corrected(query, tokenize(query), index) == null
        ) return AssistantUnderstanding.Unclear(emptyList())
        // "Note from" is what the app calls one of them, word for word. Whoever only knows people does not choose another.
        if (found is AssistantUnderstanding.NeedsClarification) {
            val written = found.candidates.filter { isWrittenIn(it, query, index) }
            if (written.isNotEmpty() && found.candidates.maxBy { known.shares[it.id] ?: 0f } !in written) return found
        }
        // Of several looks at the same thing the one that is wanted, and no question about it: nothing happens by it.
        // "Und dann noch Klara" goes on with what was said before, and is no sentence to go by.
        if (act == null && shown != null && tokenize(query).size >= A_SENTENCE && known.certainty >= WORTH_A_LOOK && shown.all { it.id in known.kind && changesNothing(it, index) }) {
            val fits = shown.maxBy { known.shares[it.id] ?: 0f }
            // As good as each other: then the one the app thought of first.
            val look = shown.first().takeIf { (known.shares[it.id] ?: 0f) * ABOUT_AS_GOOD >= (known.shares[fits.id] ?: 0f) } ?: fits
            return AssistantUnderstanding.Act(look, alternatives = shown - look, confidence = AssistantPolicy.SURE)
        }
        // Whether something is meant that it never heard of it cannot say.
        if (known.certainty < (if (act == null) PERHAPS else CERTAINLY_ELSE) || act != null && (act.skill.id in known.kind || act.skill.id in known.strange)) return found
        if (AssistantReferences.refuses(query) || AssistantReferences.isEnough(query) || AssistantReferences.undoes(query) || AssistantMeasures.converts(query) ||
            AssistantAims.isUnwanted(query, index.language)
        ) return found

        val meaning = AssistantSemantics.read(query, index, today)
        val skills = offered(index, isOffered).map { it.skill }.distinctBy { it.id }
        val context = contextOf(ruled, query, index, today, meaning, about = null, topic = null, isOffered = isOffered)
        val shares = AssistantDecision.weigh(skills, context)
        // What a sentence is about it hears better than whether that is to stay.
        val stays = AssistantAims.isToStay(query, index.language) || AssistantAims.isHeld(query)
        fun isOut(skill: AssistantSkill): Boolean = stays && (skill.destroys || skill.id in index.doing || index.aims[skill.id] == AssistantAim.TAKE) ||
            skill.destroys && known.certainty < GONE && (AssistantSemanticCategory.NEGATION in meaning || !takesAway(query, index))
        val likely = skills.indices.filter { skills[it].id in known.kind && !isOut(skills[it]) }.sortedByDescending { shares[it] }.map { skills[it] }
        val meant = likely.firstOrNull()?.takeUnless(::isIdle) ?: return found
        // Neither is certain by itself, and both think of the same.
        if (known.certainty < CERTAINLY && act == null && (tokenize(query).size < A_SENTENCE || shares[skills.indexOfFirst { it.id == meant.id }] < AGREED)) return found
        // "Put down mowing the lawn for tomorrow" is a task as much as an appointment: that is asked, and not guessed.
        if (meant.writes && found is AssistantUnderstanding.NeedsClarification && found.candidates.any { it.id != meant.id && (known.shares[it.id] ?: 0f) * A_LEAD > (known.shares[meant.id] ?: 0f) }) return found
        // Two orders against each other are asked about, and so is a "no" to the very thing the app's own words are about.
        val doubted = found as? AssistantUnderstanding.NeedsClarification
        if (doubted?.doubt == AssistantDoubt.CONTRADICTION || doubted?.doubt == AssistantDoubt.NEGATED &&
            doubted.candidates.any { it.id == meant.id } && (meant.writes || (context.named[meant.id] ?: 0f) == AssistantSubjects.WHOLE)
        ) return found
        // "Bloß keinen Dunkelmodus": a no in front of the name of it. Without the name, "ich will nichts hören", it is no no.
        if (AssistantSemanticCategory.NEGATION in meaning && known.certainty < NO_REFUSAL && meant.writes && (context.named[meant.id] ?: 0f) == AssistantSubjects.WHOLE) return found
        // "Kate is off on Monday" calls nothing off.
        if (index.aims[meant.id] == AssistantAim.TAKE && AssistantTakingBack.isSomebodyOff(query, index.language, today)) return found
        // "Der Tank ist leer" sounds like something to buy.
        if (meant.writes && AssistantNeeds.isLackingNoGoods(query)) return found
        // "Bark mode": of two words one is unknown to an app that was taught nothing. Then that is what it hangs on.
        if (!index.isTaught && AssistantSemanticCategory.UNKNOWN in meaning && tokenize(query).size <= A_WORD_AND_ANOTHER) return found
        if (act != null) {
            // "Schreib auf, dass Anna kommt" is a note by its own words. And where the app
            // itself never thought of it, there is a reason for that.
            val isOrdered = act.skill.writes && (ruled as? AssistantUnderstanding.Act)?.skill?.id == act.skill.id
            if (isOrdered || skills[skills.indices.maxBy { shares[it] }].id !in known.kind) return found
        } else if (shares.last() > known.certainty + SURER) {
            // "Wann kommt die nächste Bahn" sounds like the trips, and the app is just as sure that it is nothing of its own.
            return if (found is AssistantUnderstanding.NeedsClarification) found.copy(candidates = (listOf(meant) + found.candidates).distinctBy { it.id }.take(MAX_ALTERNATIVES))
            else AssistantUnderstanding.Unclear(likely.take(MAX_ALTERNATIVES), nearMiss = true)
        }
        return AssistantUnderstanding.Act(
            skill = meant,
            alternatives = (listOfNotNull(act?.skill) + likely.drop(1)).take(MAX_ALTERNATIVES),
            confidence = sureness(meant, context.aim, index)
        )
    }

    /**
     * [found], or where that left the matter open, what the same thing means said more plainly:
     *
     * - "Zahnpasta ist leer" is "Wir brauchen Zahnpasta" (see [AssistantNeeds]).
     * - "Tell Mike I'm running ten minutes late" is "Tell Mike", and no timer for ten minutes.
     * - "Ich bin gleich im Kino, mach das Handy leise" is the order at its end; the rest is why.
     *
     * What writes is asked about first. The sentence itself stays what it was for the host.
     */
    private fun plainly(
        found: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        read: (String) -> AssistantUnderstanding
    ): AssistantUnderstanding {
        // "What do I still have to buy" asks for the shopping, however much it sounds like the things to do.
        AssistantNeeds.asked(query, index.language)?.let(read)?.let { if (it is AssistantUnderstanding.Act && !it.skill.writes) return it }
        if (asksQuestion(query, index.language) || query.trimEnd().endsWith('?')) return found
        val whole = listOfNotNull(AssistantRequests.orderBehindReason(query, index, today), query)
        val told = whole.firstNotNullOfOrNull { AssistantContents.tellsAnother(it, today) }?.let { AssistantContents.tell(it, index.language) }
        val within = AssistantWithin.of(query, today)
        if (found is AssistantUnderstanding.Act) {
            bought(found, query, within, index).asSequence().map(read).filterIsInstance<AssistantUnderstanding.Act>().firstOrNull()
                ?.takeIf { it.skill.writes && it.skill.id != found.skill.id && (within?.isLacking == true || !isRather(found.skill, it.skill, query, index, today)) }
                ?.let { return it.copy(confidence = minOf(it.confidence, LEARNED_WRITE_CONFIDENCE)) }
            // "Noah was born on the ninth, put that in": what is to be put in was said, and where.
            val isNamed = index.parts.of(query, today)[AssistantSubjects.partOf(found.skill)] == AssistantSubjects.WHOLE
            val isElse = told != null && !isNamed && found.requests.isEmpty() || !found.skill.writes && AssistantNeeds.isLacking(query, today)
            if (isElse) return (listOfNotNull(told) + AssistantNeeds.plainly(query, index.language, today)).asSequence().map(read)
                .filterIsInstance<AssistantUnderstanding.Act>().firstOrNull { it.skill.writes }
                ?.takeIf { it.skill.id != found.skill.id }?.let { it.copy(confidence = minOf(it.confidence, LEARNED_WRITE_CONFIDENCE)) } ?: found
            // "Zeig mir lieber die Notizen": what is said beside the order was taken for what to look for.
            if (found.confidence < AssistantPolicy.SURE) query.replace(RATHER, "").takeIf { it != query }?.let(read)
                ?.let { it as? AssistantUnderstanding.Act }?.takeIf { it.confidence > found.confidence }?.let { return it }
            // "I've got a meeting, put the phone on silent": what is written may be the reason, and the order
            // behind it something else.
            if (!found.skill.writes || found.requests.isNotEmpty()) return found
            val behind = within?.written ?: AssistantRequests.orderBehindReason(query, index, today, isWhole = true) ?: return found
            if (isNamed && index.parts.of(behind, today).isEmpty()) return found
            val order = (read(behind) as? AssistantUnderstanding.Act)?.takeIf { it.skill.id != found.skill.id } ?: return found
            // "Ich hab eine neue Kundenkarte, nimm die mit auf" is one matter, and what it is about was said first.
            if (within?.written != null && found.confidence >= AssistantPolicy.SURE && order.confidence < found.confidence && order.skill.module != found.skill.module) return found
            return if (order.confidence >= found.confidence || (read(query.removeSuffix(behind)) as? AssistantUnderstanding.Act)?.skill?.id == found.skill.id) order else found
        }
        if (found is AssistantUnderstanding.Explain) return found
        val missing = AssistantNeeds.plainly(
            query, index.language, today, isUnheard = found is AssistantUnderstanding.Unclear
        ).asSequence().map { plain ->
            // Said in the plainest way it is still only close: then what puts something there is meant.
            when (val it = if (plain == query) found else read(plain)) {
                is AssistantUnderstanding.Unclear -> it.suggestions.firstOrNull()
                    ?.takeIf { skill -> it.nearMiss && skill.writes && isNamedAfter(skill, AssistantWordGroup.CREATE, index) }
                    ?.let { skill -> AssistantUnderstanding.Act(skill, confidence = LEARNED_WRITE_CONFIDENCE) }
                is AssistantUnderstanding.NeedsClarification -> it.candidates.singleOrNull()
                    ?.takeIf { skill -> skill.writes && isNamedAfter(skill, AssistantWordGroup.CREATE, index) }
                    ?.let { skill -> AssistantUnderstanding.Act(skill, confidence = LEARNED_WRITE_CONFIDENCE) }
                else -> it
            }
        }
        val others = (listOfNotNull(AssistantNeeds.shoppingList(query, index.language), within?.written, AssistantTakingBack.calledOff(within?.written ?: query, index.language, today)) + AssistantContents.beforeTold(query, index.language, today) + listOfNotNull(
            AssistantRequests.orderBehindReason(query, index, today, isAnyReason = found is AssistantUnderstanding.Unclear)
        ))
            .asSequence().filter { it != query }.map(read)
        return (missing + others).filterIsInstance<AssistantUnderstanding.Act>().firstOrNull()?.let {
            it.copy(
                requests = emptyList(),
                confidence = if (it.skill.writes) minOf(it.confidence, LEARNED_WRITE_CONFIDENCE) else it.confidence
            )
        } ?: found
    }

    /**
     * "Schreib Butter auf die Liste", "Der Kaffee ist alle, setz den auf die Liste": the same with the thing
     * needed, where [found] may be the list of things to do. Empty where no such list is meant.
     */
    private fun bought(found: AssistantUnderstanding.Act, query: String, within: AssistantWithin.Found?, index: AssistantIndex): List<String> {
        if (!found.skill.writes || found.requests.isNotEmpty()) return emptyList()
        val thing = if (within?.isLacking == true && within.isListed) within.thing else AssistantNeeds.listed(query, index.language)
        return thing?.let { AssistantNeeds.needed(it, index.language) }.orEmpty()
    }

    /** Whether what goes on the list is by its meaning rather for [skill] than for [other]: "Steuererklärung" is nothing to buy. */
    private fun isRather(skill: AssistantSkill, other: AssistantSkill, query: String, index: AssistantIndex, today: LocalDate): Boolean {
        val near = index.intentModel.byMeaning(AssistantContents.named(query, today = today) ?: return false).toMap()
        return (near[skill] ?: 0f) - (near[other] ?: 0f) >= CLEARLY_NEARER
    }

    /**
     * "Cancel my next appointment" is no question about the next one, "Morgen brauche ich keinen
     * Wecker" none for the list of alarms, and "The meeting on Thursday is off" does not open the
     * calendar.
     *
     * Nearly every word of such a sentence speaks for what reads or shows the thing, so no weighing
     * finds it: the one that takes it away is grammar (see [AssistantTakingBack]). Where the module
     * has exactly one action for that, it is meant - and what writes is always asked about first.
     */
    private fun takenBack(
        read: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        val found = when (read) {
            is AssistantUnderstanding.Act -> listOf(read.skill)
            is AssistantUnderstanding.NeedsClarification -> read.candidates
            is AssistantUnderstanding.Unclear -> if (read.nearMiss) read.suggestions else emptyList()
            is AssistantUnderstanding.Explain -> emptyList()
        }
        if (!AssistantTakingBack.isMeant(query, index, today)) return read
        // "I don't want Netflix any more, get rid of it": where nothing was found, what it speaks of says where to look.
        // And what will not take place on a day takes place in the calendar: "Swimming on Wednesday is off".
        val dated = index.parts.calendar.takeIf { AssistantTakingBack.isNoMore(query, index.language, today) && AssistantPeriods.words(query, today).isNotEmpty() }
        val named = index.parts.spokenOf(query, today)
        // "I never watch Netflix, get rid of it" was heard as clearing something else, and says itself what.
        val isElse = read is AssistantUnderstanding.Act && index.aims[read.skill.id] == AssistantAim.TAKE && named.isNotEmpty() &&
            AssistantSubjects.partOf(read.skill) !in named && index.parts.of(query, today).isEmpty()
        val spoken = if (read is AssistantUnderstanding.Act && !isElse) emptyList() else (named + listOfNotNull(dated)).distinct()
        if (found.isEmpty() && spoken.isEmpty()) return read

        val entries = offered(index, isOffered)
        // What makes something new was found by its own verb: "Neue Notiz: Termin absagen".
        if (read is AssistantUnderstanding.Act && read.skill.writes && !isElse &&
            entries.none { it.skill.id == read.skill.id && isCalledBy(it, AssistantWordGroup.SEARCH, index) }
        ) return read

        fun taker(module: Any, group: AssistantWordGroup): AssistantSkill? = entries.filter {
            it.skill.module == module && it.skill.ability != AssistantAbility.OPEN && isCalledBy(it, group, index)
        }.singleOrNull()?.skill
        // An alarm is switched off where an appointment is cancelled - at once, so only where it was
        // found by its name, and not because an event will not be.
        val switchesOff = read !is AssistantUnderstanding.Unclear && !AssistantTakingBack.isNoMore(query, index.language, today)
        val taker = (spoken + found.mapNotNull { it.module }).distinct().firstNotNullOfOrNull {
            taker(it, AssistantWordGroup.CANCEL) ?: if (switchesOff) taker(it, AssistantWordGroup.STOP) else null
        } ?: return read
        return AssistantUnderstanding.Act(
            skill = taker,
            alternatives = found.filterNot { it.id == taker.id }.take(MAX_ALTERNATIVES),
            confidence = if (taker.writes) LEARNED_WRITE_CONFIDENCE else AssistantPolicy.SURE
        )
    }

    /** Whether [skill] is named after a verb of [group]: "delete note" after taking something away. */
    internal fun isNamedAfter(skill: AssistantSkill, group: AssistantWordGroup, index: AssistantIndex): Boolean =
        index.skills.any { it.skill.id == skill.id && isCalledBy(it, group, index) }

    /** Whether [query] has a name of [skill] in it that is more than a word. */
    private fun isWrittenIn(skill: AssistantSkill, query: String, index: AssistantIndex): Boolean = " ${normalize(query)} ".let { said ->
        index.skills.any { entry -> entry.skill.id == skill.id && entry.keywords.any { ' ' in it && " $it " in said } }
    }

    /** Whether one of the names of [entry] carries a verb of [group]: the "delete" of "delete note". */
    private fun isCalledBy(entry: AssistantSkillEntry, group: AssistantWordGroup, index: AssistantIndex): Boolean {
        val verbs = AssistantVocabulary.groups(index.language)[group].orEmpty().map { " ${normalize(it)} " }
        return entry.keywords.any { keyword -> verbs.any { it in " $keyword " } }
    }

    /**
     * What this person showed the sentence to mean goes before what the catalogue makes of it.
     *
     * The very words again are taken at their word. A sentence that only resembles them is one
     * more guess, so it is asked only where the reading had no answer of its own - and never where
     * it understood a refusal or a contradiction.
     */
    private fun taught(
        read: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean,
        lessons: AssistantLessons
    ): AssistantUnderstanding {
        val isOpen = read is AssistantUnderstanding.Unclear ||
            read is AssistantUnderstanding.NeedsClarification && read.doubt == AssistantDoubt.AMBIGUOUS
        val same = lessons.same(query, today)
        val id = same ?: (if (isOpen) lessons.like(query, index, today) else null) ?: return read
        val skill = offered(index, isOffered).firstOrNull { it.skill.id == id }?.skill ?: return read
        val found = (read as? AssistantUnderstanding.Act)?.skill
        if (found?.id == id && read.confidence >= AssistantPolicy.SURE) return read

        // An operation asks for its values and confirms them by itself. An action does not, and
        // what only resembles a lesson is asked about in either case.
        val isCertain = !skill.writes || same != null && skill.ability == AssistantAbility.FLOW
        return AssistantUnderstanding.Act(
            skill = skill,
            alternatives = listOfNotNull(found?.takeIf { it.id != id }),
            confidence = if (isCertain) AssistantPolicy.SURE else LEARNED_WRITE_CONFIDENCE
        )
    }

    /**
     * "Die Einkaufsliste" and nothing else is the list, not something to put on it.
     *
     * The matcher compares without the small words, and without them the "auf die Einkaufsliste" of
     * the action is the same as the list's own name. Where the whole sentence is the name of a
     * place, as the catalogue writes it, and nothing the action is called stands there as written,
     * the place is meant - opening it changes nothing.
     *
     * The same settles a doubt: "Zeig mir alle Notizen" has nothing in it but looking and the name. And
     * with a day beside it, "die Notizen für morgen", there is still nothing to search the list for.
     */
    private fun named(
        read: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        val words = tokenize(query)
        val content = words.filterNot { it in index.stopWords }
        val said = " ${words.joinToString(SPACE)} "
        fun isCalled(entry: AssistantSkillEntry, isAll: Boolean, content: List<String>) = entry.keywords.any { keyword ->
            " $keyword " in said && (!isAll || keyword.split(SPACE).filterNot { it in index.stopWords } == content)
        }
        val entries = offered(index, isOffered)
        fun besidesLooking(): List<String> {
            val looking = AssistantVocabulary.groups(index.language)
                .let { it[AssistantWordGroup.SHOW].orEmpty() + it[AssistantWordGroup.OPEN].orEmpty() }.map { normalize(it) }
            return content.filterNot { word -> word in EVERYTHING || looking.any { isFormOf(it, word) } }
        }
        val search = (read as? AssistantUnderstanding.Act)?.skill?.takeIf { isNamedAfter(it, AssistantWordGroup.SEARCH, index) }
        if (search != null && !says(query, index, setOf(AssistantWordGroup.SEARCH))) {
            val dates = AssistantPeriods.words(query, today)
            val thing = besidesLooking().filterNot { it in dates }
            entries.firstOrNull { it.skill.ability == AssistantAbility.OPEN && it.skill.module == search.module && isCalled(it, isAll = true, thing) }?.skill
                ?.let { door -> return read.copy(skill = door, alternatives = (listOf(search) + read.alternatives - door).take(MAX_ALTERNATIVES)) }
        }
        if (read is AssistantUnderstanding.NeedsClarification && read.doubt == AssistantDoubt.AMBIGUOUS) {
            val thing = besidesLooking()
            val door = entries.firstOrNull { entry ->
                entry.skill.ability == AssistantAbility.OPEN && thing.size < words.size && isCalled(entry, isAll = true, thing) &&
                    read.candidates.any { it.id == entry.skill.id }
            }?.skill ?: return read
            return AssistantUnderstanding.Act(
                skill = door, alternatives = read.candidates - door, confidence = maxOf(read.confidence, AssistantPolicy.SURE)
            )
        }
        val action = (read as? AssistantUnderstanding.Act)?.skill?.takeIf { it.writes } ?: return read
        if (content.isEmpty() || entries.any { it.skill.id == action.id && isCalled(it, isAll = false, content) }) return read
        // "Eine Notiz bitte" names only the thing, and wants one more of it.
        if (AssistantAims.of(query, index.language) == AssistantAim.MAKE) return read
        val door = entries.firstOrNull {
            it.skill.ability == AssistantAbility.OPEN && it.skill.module == action.module && isCalled(it, isAll = true, content)
        }?.skill ?: return read
        return read.copy(skill = door, alternatives = (listOf(action) + read.alternatives - door).take(MAX_ALTERNATIVES))
    }

    /**
     * "Zeig mir alle Notizen über Kochen" - a list with what it is to be about is a search for it.
     *
     * Everything in the sentence but one small word speaks for the list, so no weighing finds it: it
     * is grammar. Right behind the door's own word stands one that says "about", and behind that
     * something that is no day - "die Notizen für morgen" are no topic.
     */
    private fun narrowed(
        read: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        val door = (read as? AssistantUnderstanding.Act)?.skill ?: return read
        if (door.ability != AssistantAbility.OPEN || door.within != null || door.module == null) return read
        val words = tokenize(query)
        val about = ABOUT[index.language].orEmpty()
        val dates = AssistantPeriods.words(query, today)
        val entries = offered(index, isOffered)
        val named = entries.firstOrNull { it.skill.id == door.id } ?: return read
        val isNarrowed = words.indices.any { at ->
            words[at] in about && at > 0 && hasStrongKeyword(named, listOf(words[at - 1]), index.stopWords) &&
                words.drop(at + 1).any { it !in index.stopWords && it !in dates && it.none(Char::isDigit) }
        }
        if (!isNarrowed) return read
        val search = entries.firstOrNull { entry ->
            entry.skill.module == door.module && entry.skill.ability != AssistantAbility.OPEN && !entry.skill.destroys &&
                isCalledBy(entry, AssistantWordGroup.SEARCH, index)
        }?.skill ?: return read
        return read.copy(skill = search, alternatives = (listOf(door) + read.alternatives).take(MAX_ALTERNATIVES))
    }

    /** What makes no other thing of a list: "**alle** Notizen". */
    private val EVERYTHING = setOf("alle", "saemtliche", "all", "every", "wszystkie", "vsechny")

    /** What stands between a list and what it is to be about. */
    private val ABOUT = mapOf(
        "de" to setOf("ueber", "mit", "zu", "zum", "zur"), "en" to setOf("about", "with", "on", "regarding"),
        "pl" to setOf("o", "z", "ze", "dotyczace"), "cs" to setOf("o", "s", "se", "k", "ohledne")
    )

    /**
     * Every thing a chained sentence asks for, in the order said - or `null` when it asks for one.
     *
     * **Why.** "Trag mir morgen einen Termin ein und zeig mir meine Aufgaben" read as one sentence
     * was a third thing that was neither: the points of both halves landed on whichever capability
     * shared words with both. Now each request is read by itself, with everything that is known -
     * see [AssistantRequests] for where one ends and the next begins.
     */
    private fun several(
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean,
        lessons: AssistantLessons,
        count: (AssistantCount) -> Unit
    ): AssistantUnderstanding.Act? {
        if (corrected(query, tokenize(query), index) != null) return null
        val requests = AssistantRequests.of(query, index, today) { piece ->
            one(piece, index, today, isOffered, lessons, isPart = true, count) as? AssistantUnderstanding.Act
        } ?: return null
        val skills = requests.map { it.second.skill }
        return requests.first().second.copy(
            also = skills[1], further = skills.drop(2), requests = requests.map { it.first }
        )
    }

    /** Whether [word] is one of the verbs a sentence orders something with, in any of its forms. */
    internal fun isVerb(word: String, index: AssistantIndex): Boolean =
        index.commandWords.any { isFormOf(it, word) }

    /** Whether [word] is [verb] in one of its forms: "lösch" and "löschst" are "lösche". */
    internal fun isFormOf(verb: String, word: String): Boolean = verb == word || shares(verb, word) && isEnding(verb, word)

    /** Whether [word] is what [skill] does and no name of a place: the "loeschen" of "notizen loeschen". */
    internal fun isCalledWith(word: String, skill: AssistantSkill, index: AssistantIndex): Boolean {
        fun says(entry: AssistantSkillEntry) = entry.keywords.any { keyword ->
            keyword.split(SPACE).any { isSameWord(it, word) }
        }
        return index.skills.any { it.skill.id == skill.id && says(it) } &&
            index.skills.none { it.skill.ability == AssistantAbility.OPEN && says(it) }
    }

    /**
     * What one reading looked at.
     *
     * A small carrier rather than four parameters handed back through a callback each: the reading
     * fills it once, at the point where all four are known, and nothing else in the matcher has to
     * be aware of it.
     */
    private data class AssistantCount(
        val inputTokens: Int = 0,
        val semanticTokens: Int = 0,
        val comparedPhrases: Int = 0,
        val comparedTexts: Int = 0
    ) {
        operator fun plus(other: AssistantCount) = AssistantCount(
            inputTokens + other.inputTokens, semanticTokens + other.semanticTokens,
            comparedPhrases + other.comparedPhrases, comparedTexts + other.comparedTexts
        )
    }

    /**
     * Two numbers joined by an arithmetic word, normalised - a calculation in any of the four
     * languages ("17 mal 23", "5 plus 3", "20 geteilt durch 4", "6 times 7", "3 razy 4", "2 krat 8").
     */
    private val CALCULATION = Regex(
        """\b\d+\s*(mal|x|plus|minus|geteilt|durch|hoch|times|divided|razy|podzielone|krat|deleno)\s*\d+\b"""
    )

    /** From how sure a reading on it needs no question, although the app wrote the words down for several skills. */
    private const val CLEARLY = 0.7f

    /** How many nanoseconds go into a microsecond. */
    private const val NANOS_PER_MICRO = 1_000L

    private fun read(
        query: String,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean,
        count: (AssistantCount) -> Unit
    ): AssistantUnderstanding {
        val allTokens = tokenize(query)
        val available = offered(index, isOffered)
        val tokens = dated(
            named(
                lookedFor(words(allTokens, index.stopWords, index.language, query), allTokens, index, available),
                allTokens, query, index, available
            ),
            query, today, index.language
        )
        val normalized = normalize(query)
        val meaning = AssistantSemantics.read(query, index, today)

        // **"Nicht die Notizen, sondern die Aufgaben" asks for the tasks.** The refusal took the
        // whole sentence with it and the notes were offered back - the one thing it said no to.
        // What follows the correction is read on its own; when that says nothing, the sentence is
        // read whole as before.
        corrected(query, allTokens, index)
            ?.let { read(it, index, today, isOffered, count) }
            ?.takeIf { it !is AssistantUnderstanding.Unclear }
            ?.let { return it }

        count(
            AssistantCount(
                inputTokens = allTokens.size,
                semanticTokens = meaning.tokens.size,
                comparedPhrases = available.sumOf { it.keywords.size },
                comparedTexts = index.help.size
            )
        )

        // A greeting asks for nothing. "Gute Nacht" is one, and the "nacht" in it begins
        // "nachtragen" - the conversation answers a greeting before it gets here, and a reading
        // that is asked anyway must not turn the good night into a time entry.
        if (tokens.isEmpty() || available.isEmpty() || smallTalk(query, index) != null) {
            return AssistantUnderstanding.Unclear(suggestions(available))
        }

        // **A sum is not a request.** "Wie viel ist 17 mal 23" read the two numbers as a time and
        // the "wie viel" as a question about a balance, and carried out whatever counted things.
        // No catalogue calculates; the sentence is turned away as plainly as the weather.
        if (CALCULATION.containsMatchIn(normalized)) {
            return AssistantUnderstanding.Unclear(suggestions(available))
        }

        // **What follows "to" is what the request is about, not a second request.** "Remind me to
        // call the bank" scored the reminder on "remind me" and the call on "call" alike, and asked
        // which of the two was meant. The main clause says what to do; the rest is its content.
        // Read on its own only when it names something by itself - "Add to my list" has no main
        // clause worth the name, and is read whole.
        val clause = mainClause(allTokens, index.language)
            ?.let { words(it, index.stopWords, index.language) }
            ?.takeIf { clauseTokens ->
                available.any { entry ->
                    scoreSkill(entry, clauseTokens, normalized, index.stopWords) >= SKILL_THRESHOLD
                }
            }
        val scored = clause ?: tokens
        val weights = weightsFor(query, index, today)

        val skillScores = available
            .map { entry ->
                entry to scoreSkill(
                    entry,
                    scored,
                    normalized,
                    index.stopWords,
                    weights
                )
            }
            .filter { it.second > 0 }
            // Level on points, the module whose own name was said comes first: "Stunden" is a
            // keyword of the working times, and a tie with two figures that merely contain the
            // word used to be settled by the order of the catalogue.
            .sortedWith(
                compareByDescending<Pair<AssistantSkillEntry, Int>> { it.second }
                    .thenByDescending { (entry, _) -> namesDoor(entry, tokens, index.stopWords) }
            )
            // A stand-in is scored twice - by its own words and by those of the capability it
            // stands in for; the better of the two is its score.
            .distinctBy { it.first.skill.id }

        // The help is read with the words that were **said** (and the particles put back): the
        // "suchen" a "Wo ist ..." stands for is the matcher's reading of a request, and in a help
        // text it found "Die eigenen Aktivitäten suchen" for "Wo ist die Niederlassung in Kassel".
        // Nor the words of a date: "dieses Jahr" is when the question is about, not what - and it
        // reached "Urlaubsstand eines Jahres" for "Wie lange war ich dieses Jahr auf Dienstreise".
        val dateWords = AssistantPeriods.words(query, today)
        val helpTokens = words(allTokens, index.stopWords, query = query).filterNot { it in dateWords }

        val helpScores = index.help
            .filter { it.isOfferedWith(available) }
            .map { entry -> entry to scoreHelp(entry, helpTokens, index.stopWords) }
            .filter { it.second > 0 }
            // **Which answer, by BM25F** (see [AssistantHelpRanker]): a rare word in a short
            // heading says more than a common one in a long paragraph. The points stay what the
            // answer is weighed against a capability with; only the order among answers changes.
            // Level there, the one whose heading carries the word **as said**: "Wie funktioniert
            // die Führerscheinkontrolle" tied "Ablauf der Führerscheinkontrolle" with "Besitz
            // eines Führerscheins melden", and the order of the file decided.
            //
            // **A heading the question reached comes first** - the one it reached with more of its
            // words before the one it reached with fewer. "Ist meine neue Bankverbindung schon
            // durch?" reached "Adresse oder Bankverbindung ändern" in its heading; BM25F put the
            // settings first on the rare word "durch" in their text, and the answer shown was
            // not the one that had earned the points. Among answers on the same side of that line
            // BM25F still decides.
            .let { scored ->
                val fit = index.helpRanker.rank(helpTokens).toMap()
                scored.sortedWith(
                    compareByDescending<Pair<AssistantHelpEntry, Int>> { (entry, _) ->
                        helpTitleHits(entry, helpTokens, index.stopWords)
                    }
                        .thenByDescending { (entry, _) -> fit[entry] ?: 0.0 }
                        .thenByDescending { it.second }
                        .thenByDescending { (entry, _) ->
                            exactTitleHits(entry, helpTokens, index.stopWords)
                        }
                )
            }

        // Does the sentence name something being **done**, or ask? Checked against the same words
        // the matcher scores with, so that "faengt an" counts as "anfangen" here too.
        val isQuestion = asksQuestion(query, index.language)
        val hasAction = tokens.any { token ->
            index.commandWords.any { it == token || (shares(it, token) && isEnding(it, token)) }
        }

        val bestSkill = skillScores.firstOrNull()
            ?.let { best -> preferAction(best, skillScores, tokens, index.stopWords) }
            ?.let { best -> preferReading(best, skillScores, meaning) }
            ?.let { best -> preferItem(best, skillScores, available, meaning, query) }
            ?.let { best -> implied(best, available, meaning, hasAction, isQuestion) }
            ?.let { best -> dateTaker(best, skillScores, available, meaning, isQuestion) }
        val bestHelp = helpScores.firstOrNull()

        // **A sentence that says "no" starts nothing, and one that says both starts even less.**
        // "Ich will keinen Urlaub beantragen" carries every word the request is recognised by -
        // the one place where being wrong costs more than an unhelpful answer. The winner used to
        // be dropped in silence and the module behind it answered instead, which reads as the
        // assistant having misheard. It is asked about now: what was understood is offered, and
        // the tap is the consent.
        // What stops a timer counts as well, though it writes nothing down.
        if (bestSkill != null && bestSkill.first.skill.id in index.doing) {
            val doubt = when {
                meaning.contradicts -> AssistantDoubt.CONTRADICTION

                // The refusal has to reach something. "Trag mir Urlaub ein, aber nicht fuer
                // Montag" carries a "nicht" and is an instruction all the same - see
                // [AssistantMeaning.refuses].
                meaning.refuses -> AssistantDoubt.NEGATED

                else -> null
            }

            if (doubt != null) {
                return AssistantUnderstanding.NeedsClarification(
                    candidates = harmless(bestSkill.first.skill, skillScores, available, index),
                    doubt = doubt
                )
            }

            // **A question that nothing in this app answers is still not an order.** "Muss ich
            // noch etwas nachtragen" asks after a state; where a capability reads that state,
            // [preferReading] has already handed the answer to it. Where none does, the choice is
            // between writing something nobody asked for and saying so - and the writing skill is
            // offered as a chip, so a tap is the consent the sentence never gave.
            if (meaning.asksState) {
                return AssistantUnderstanding.NeedsClarification(
                    candidates = skillScores.take(MAX_ALTERNATIVES).map { it.first.skill },
                    doubt = AssistantDoubt.QUESTION
                )
            }
        }

        // **A "no" to a door opens nothing either.** "Ich mag keine Notizen" refuses the very
        // subject the door is named after, and asks for nothing and orders nothing. Opening the
        // notes answered a sentence nobody said; what was understood is offered instead, and the
        // tap is the consent - as for a refused action above. A question ("Warum habe ich keine
        // ...") and an instruction carry their own intent and go the normal way. And the "no" has
        // to stand **before the door's own word**: in "Ich kann heute nicht kommen, weil ich krank
        // bin" it belongs to the coming, and the sick note is exactly what was meant.
        if (bestSkill != null && bestSkill.first.skill.ability == AssistantAbility.OPEN &&
            meaning.refuses && !meaning.isQuestion && !meaning.asksYesNo && !hasAction &&
            refusesDoor(allTokens, bestSkill.first, index)
        ) {
            return AssistantUnderstanding.NeedsClarification(
                candidates = listOf(bestSkill.first.skill),
                doubt = AssistantDoubt.NEGATED
            )
        }

        // A question wants to be explained. "How do I request leave?" should bring the help text -
        // and not start a request unasked.
        // Checked against **all** words and not against the filtered ones: "how" and "what" are on
        // the stop word list themselves - on their own they say nothing about the topic, but a
        // great deal about this being a question rather than an instruction.
        //
        // **Only for an answer whose heading the question reached.** A paragraph that shares one
        // filler word with the question - "diesen", "Jahr", "durch" - collected the bonus all the
        // same and answered "Auf welche Aufträge hab ich diesen Monat gebucht?" with the sign-in
        // of another app. And not against a capability that reads the asked state: "Sind meine
        // Fehlermeldungen schon bearbeitet?" wants the reports, not the text about which is which.
        //
        // **"Wo sind die Dokumente?" wants the documents.** Where a thing is, in an app, is the
        // screen it is on; a capability that opens it by its own word answers the question, and a
        // paragraph about where things are kept does not get the bonus over it.
        val asksWhereDoor = allTokens.any { it in WHERE } &&
                skillScores.firstOrNull()?.let { namesDoor(it.first, tokens, index.stopWords) } == true
        // A question for a number - "wie viele", "how many" - asks for a figure, never for a way.
        val counts = AssistantSemanticCategory.BALANCE in meaning
        val helpBonus = if (
            isQuestion && bestHelp != null && allTokens.none { it in OWN } && !asksWhereDoor && !counts &&
            helpTitleHits(bestHelp.first, helpTokens, index.stopWords) > 0 &&
            !(meaning.asksState && (skillScores.firstOrNull()?.second ?: 0) >= SKILL_THRESHOLD)
        ) QUESTION_HELP_BONUS else 0

        // And the other way round from the question: an instruction wants to be carried out (see
        // [COMMAND_ACTION_BONUS]).
        val commandBonus = if (!isQuestion && hasAction) COMMAND_ACTION_BONUS else 0

        // **"Wie beantrage ich Urlaub?" is not an instruction to file one.** A question that names
        // an action is asking how the action is done - the one case where the help is not merely
        // an alternative to carrying it out but the only right answer. The flat bonus could not
        // settle it: the action scores on the very words the question is asked with ("urlaub" and
        // "beantragen" are the request's own keywords), so question and answer came out level at
        // fourteen points each and a tie went to the action.
        //
        // What decides instead is **what the help matched on**. An answer whose heading the
        // question wrote out is the answer to that question; one that merely shares a noun with it
        // is not - see [HELP_TITLE_ANSWER]. So "Wie beantrage ich Urlaub?" finds the topic called
        // "Urlaub beantragen" and explains, while "Wie trage ich eine Arbeitszeit nach?" - which
        // this catalogue has no answer for - still opens the form rather than explaining the
        // statistics.
        // "Was bedeutet versendet?" asks after a word, and the figure behind the word is not its
        // meaning: a question for a definition is explained like a question for a way.
        // And "Wie gebe ich Feedback?" asks for a way as plainly as one with a verb of the
        // catalogue in it - see [asksHow].
        val explains = isQuestion &&
                (hasAction || asksMeaning(allTokens) || asksHow(allTokens)) && bestHelp != null &&
                helpScores.any {
            helpTitleHits(it.first, helpTokens, index.stopWords) >= HELP_TITLE_ANSWER
        }

        val skillPoints = bestSkill?.second ?: 0
        // How strongly the help side matched at all - the best points of any answer, whichever
        // answer the ranking put first. The choice between explaining and acting stays exactly
        // what it was; BM25F only chooses which explanation.
        val helpPoints = (helpScores.maxOfOrNull { it.second } ?: 0) + helpBonus

        // **A question whose answer is a figure gets the figure.** "Wie steht mein Urlaubskonto"
        // named the leave balance outright - "urlaubskonto" is its own keyword - and was explained
        // instead, because a question hands the help its bonus and a paragraph about accounts
        // collected the rest. A capability that reads the number from the backend answers the
        // question better than any text about where the number stands. Only when the help's
        // heading was written out (`explains`) does the explanation stay the answer.
        val readsFigure = isQuestion && !explains && bestSkill != null &&
                skillPoints >= SKILL_THRESHOLD &&
                bestSkill.first.skill.ability == AssistantAbility.RUN &&
                !bestSkill.first.skill.writes &&
                hasStrongKeyword(bestSkill.first, tokens, index.stopWords)

        // **A question after one's own state wants the state.** "Welche Meldungen sind noch nicht
        // erledigt?" names the reports and asks where they stand; a paragraph about which report
        // is which shares the noun and answers nothing that was asked. Where a capability holds
        // the subject, it answers - unless the question wrote out the heading of an explanation.
        //
        // **And a statement is not a question.** "Ich will mich intern bewerben" asks nothing; the
        // job postings it named are the answer, not the paragraph about internal news that shares
        // a word with it. Only where the capability's own word was said outright: "Ich brauche
        // meine Lohnsteuerbescheinigung" reached the documents on "bescheinigung" inside the
        // compound, and the answer about the payslip is still what is wanted.
        val asksOwnState = skillPoints >= SKILL_THRESHOLD && (
                meaning.asksState ||
                        (isQuestion && AssistantSemanticCategory.REMAINDER in meaning) ||
                        (!isQuestion && bestSkill != null &&
                                hasStrongKeyword(bestSkill.first, tokens, index.stopWords))
                )

        return when {
            explains || !readsFigure && !asksOwnState && bestHelp != null &&
                    helpPoints >= HELP_THRESHOLD && helpPoints > skillPoints + commandBonus ->
                AssistantUnderstanding.Explain(
                    entry = bestHelp.first,
                    skill = offerFor(bestHelp.first, bestSkill?.first?.skill, available),
                    more = related(bestHelp.first, helpScores)
                )

            bestSkill != null && skillPoints >= SKILL_THRESHOLD -> {
                val winner = bestSkill.first.skill
                val runnerUp = skillScores.firstOrNull {
                    it.first.skill.id != winner.id && !sameSubject(it.first.skill, winner)
                }
                val confidence = confidenceOf(skillPoints, runnerUp?.second ?: 0)

                // **Two readings, one of which writes, and nothing to choose between them.** The
                // matcher is allowed to guess - it has to be, nobody speaks in keywords - but not
                // where the wrong guess leaves a booking behind that somebody has to delete by
                // hand. A near miss inside one module is not this case: that is the door against
                // the action, and [preferAction] settles it on the words the user really said.
                val ambiguous = winner.writes &&
                        runnerUp != null &&
                        runnerUp.second >= skillPoints - AMBIGUOUS_MARGIN &&
                        confidence < AssistantPolicy.SURE

                // **A coin flip that writes nothing is still a coin flip.** "Zeit" scored five for
                // the takeover and five for the time accounts; the first in the list was opened.
                // Offered as "Meintest du ...?" instead - see [AssistantPolicy.DOUBT].
                val doubtful = !winner.writes && runnerUp != null &&
                        confidence < AssistantPolicy.DOUBT &&
                        !namesDoor(bestSkill.first, tokens, index.stopWords)

                if (doubtful) {
                    AssistantUnderstanding.Unclear(
                        suggestions = skillScores.take(MAX_ALTERNATIVES).map { it.first.skill },
                        nearMiss = true
                    )
                } else if (ambiguous) {
                    AssistantUnderstanding.NeedsClarification(
                        candidates = skillScores.take(MAX_ALTERNATIVES).map { it.first.skill },
                        doubt = AssistantDoubt.AMBIGUOUS,
                        confidence = confidence
                    )
                } else {
                    AssistantUnderstanding.Act(
                        skill = winner,
                        // Only readings that came near the winner: "Offene Stellen anzeigen" offered
                        // the working times beside the job postings, on nothing but "anzeigen". A
                        // button the sentence never meant is a guess the person has to read past.
                        alternatives = skillScores
                            .filter { it.first.skill.id != winner.id }
                            .filter { it.second * ALTERNATIVE_SHARE > skillPoints }
                            .take(MAX_ALTERNATIVES)
                            .map { it.first.skill },
                        confidence = confidence,
                        scores = scores(skillScores)
                    )
                }
            }

            // Even when it was not enough: whatever matched **something** is the better suggestion
            // than the ever-same starting list. Whoever types "hours" should be offered the
            // working times and not the leave.
            else -> undirectedCreate(available, meaning, isQuestion, index.parts.dealingWith(query))
                ?: learnedClarification(query, index, available, meaning, today)
                ?: meaningfulGuess(query, index, available, meaning, today)
                ?: skillScores
                    .take(MAX_ALTERNATIVES)
                    .map { it.first.skill }
                    .filterNot { it.writes && refusesLearning(meaning) }
                    .let { near ->
                        val known = meaning.tokens.none {
                            it.category == AssistantSemanticCategory.UNKNOWN
                        }
                        AssistantUnderstanding.Unclear(
                            suggestions = near.ifEmpty {
                                suggestions(available)
                                    .filterNot { it.writes && refusesLearning(meaning) }
                            },
                            nearMiss = near.isNotEmpty() && known
                        )
                    }
        }
    }

    /**
     * Something is to be put down for a day, and the sentence does not say where.
     *
     * "Nächste Woche Dienstag Friseur eintragen" carries a verb of creating and a day and names no
     * subject the app knows - "Friseur" is what the entry is about, not where it goes. Nothing
     * reached the threshold, and "not understood" threw away the two things that were plain. The
     * actions a day implies (see [AssistantSkill.impliedBy]) are offered instead; the tap is the
     * choice and the consent. Never for a question, a refusal or a sentence that named a subject:
     * those said something else, or said too much for this guess.
     *
     * Where one of them [dealsWith] what is put down, that is where it goes: whoever has a hairdresser
     * on Tuesday has an appointment, and need not be asked whether it is a task.
     */
    private fun undirectedCreate(
        available: List<AssistantSkillEntry>,
        meaning: AssistantMeaning,
        isQuestion: Boolean,
        dealsWith: Set<Any>
    ): AssistantUnderstanding? {
        if (AssistantSemanticCategory.CREATE !in meaning || AssistantSemanticCategory.DATE !in meaning) {
            return null
        }
        if (isQuestion || meaning.asksYesNo || meaning.refuses || meaning.contradicts) return null
        if (AssistantSemanticCategory.SUBJECT in meaning) return null

        val candidates = available
            .filter { AssistantSemanticCategory.DATE in it.skill.impliedBy }
            .map { it.skill }
            .take(MAX_ALTERNATIVES)

        candidates.singleOrNull { AssistantSubjects.partOf(it) in dealsWith }?.let { meant ->
            return AssistantUnderstanding.Act(meant, alternatives = candidates - meant, confidence = LEARNED_WRITE_CONFIDENCE)
        }
        return candidates.takeIf { it.isNotEmpty() }?.let {
            AssistantUnderstanding.NeedsClarification(candidates = it, doubt = AssistantDoubt.AMBIGUOUS)
        }
    }

    /** Learned evidence may ask a question or answer one, but never writes on its own. */
    private fun learnedClarification(
        query: String,
        index: AssistantIndex,
        available: List<AssistantSkillEntry>,
        meaning: AssistantMeaning,
        today: LocalDate
    ): AssistantUnderstanding? {
        val allowed = available.map { it.skill.id }.toSet()
        // The fallback may recognize a subject unknown to the semantic reader. Any refusal is
        // therefore enough to exclude writes here, even when its scope could not be established.
        val refused = refusesLearning(meaning)
        val parameters = AssistantPeriods.words(query, today) + index.negationWords
        // Nothing of the rules backs this question, so the model alone must be of one mind: when
        // its networks put different skills first, the sentence is most likely not for the app.
        if (!index.intentModel.agreed(query, parameters)) return null
        val candidates = index.intentModel.predict(query, parameters)
            .filter { it.skill.id in allowed && (!refused || !it.skill.writes) }
            .take(MAX_ALTERNATIVES + 1)
            .map { it.skill }
        if (candidates.isEmpty()) return null

        // **A choice of one is no choice.** "Was ist noch zu tun" was asked back with nothing but
        // the open tasks to tap. Where the single reading left changes nothing and the meaning of
        // the sentence puts it first as well, two signals agree - and it is answered.
        val only = candidates.singleOrNull()
        if (only != null && !only.writes && !refused &&
            index.intentModel.byMeaning(query).firstOrNull()?.first?.id == only.id
        ) {
            return AssistantUnderstanding.Act(skill = only, confidence = MEANING_CONFIDENCE)
        }

        return AssistantUnderstanding.NeedsClarification(
            candidates = candidates,
            doubt = when {
                meaning.contradicts -> AssistantDoubt.CONTRADICTION
                refused -> AssistantDoubt.NEGATED
                else -> AssistantDoubt.AMBIGUOUS
            }
        )
    }

    /**
     * The last resort before "not understood": what the sentence **means**.
     *
     * The rules found nothing and the learned model stayed silent - mostly because the person
     * used words the catalogue never wrote. The meaning vectors ([AssistantVectors]) know those
     * words, and the two skills nearest in meaning hold the right one most of the time. So the
     * assistant asks between them instead of giving up. Only when the nearest is far clear of the
     * next and writes nothing does it act - and never on a sentence that refuses or contradicts.
     */
    private fun meaningfulGuess(
        query: String,
        index: AssistantIndex,
        available: List<AssistantSkillEntry>,
        meaning: AssistantMeaning,
        today: LocalDate
    ): AssistantUnderstanding? {
        // When the model knew every word and found two skills equally likely, the sentence is
        // ambiguous - the meaning is no reason to overrule that. Words it never saw leave the
        // choice to the meaning.
        val parameters = AssistantPeriods.words(query, today) + index.negationWords
        if (index.intentModel.abstention(query, parameters)?.startsWith(UNKNOWN_WORD) != true) {
            if (index.intentModel.tied(query, parameters, MEANING_TIE)) return null
        }
        // A single word has no neighbours to give it a meaning: "Kantine" alone is no request.
        if (query.trim().split(Regex("\\s+")).size < GUESS_WORDS) return null
        val allowed = available.map { it.skill.id }.toSet()
        val refused = refusesLearning(meaning)
        val near = index.intentModel.byMeaning(query)
            .filter { it.first.id in allowed && !(refused && it.first.writes) }
        val best = near.firstOrNull() ?: return null
        val next = near.getOrNull(1)?.second ?: 0f
        // Two skills that mean the same are no choice the meaning could settle, and a question
        // after a day that names no subject ("Was habe ich morgen eingetragen") is not asked back.
        if (best.second < MEANING_LEAST || best.second - next < MEANING_ASK_MARGIN) return null
        // Nearer to a question nobody asks this app than to any skill: small talk, the weather.
        val vector = AssistantVectors.of(query)
        val outside = index.outsideMeanings.maxOfOrNull { AssistantVectors.similarity(vector, it) } ?: -1f
        if (best.second - outside < MEANING_OUTSIDE_MARGIN) return null
        if (meaning.isQuestion && AssistantSemanticCategory.DATE in meaning) return null
        if (!refused && !best.first.writes && best.second - next >= MEANING_ACT_MARGIN &&
            best.second - outside >= MEANING_ACT_OUTSIDE_MARGIN
        ) {
            return AssistantUnderstanding.Act(
                skill = best.first,
                alternatives = near.drop(1).take(MAX_ALTERNATIVES - 1).map { it.first },
                confidence = MEANING_CONFIDENCE
            )
        }
        return AssistantUnderstanding.NeedsClarification(
            candidates = near.take(MEANING_CHOICES).map { it.first },
            doubt = if (refused) AssistantDoubt.NEGATED else AssistantDoubt.AMBIGUOUS
        )
    }

    private fun refusesLearning(meaning: AssistantMeaning): Boolean =
        meaning.refuses || meaning.contradicts || meaning.tokens.any {
            it.category == AssistantSemanticCategory.NEGATION ||
                    it.category == AssistantSemanticCategory.CANCEL
        }

    /**
     * A reading, unless the sentence is from outside the app - see [AssistantScopeModel].
     *
     * Only ever turns a reading into "not understood": nothing is started or chosen by it. Small
     * talk and an already plain "not understood" pass untouched.
     */
    private fun withinScope(
        result: AssistantUnderstanding,
        query: String,
        index: AssistantIndex,
        isOffered: (AssistantSkill) -> Boolean
    ): AssistantUnderstanding {
        if (result is AssistantUnderstanding.Unclear && !result.nearMiss) return result
        // A sure reading stands: the catalogue's own words outvote a class learned from a
        // hundred sentences. The class is there for the weak readings a stray word produced.
        if (result is AssistantUnderstanding.Act && result.confidence >= AssistantPolicy.SURE) return result
        if (index.outOfScopeExamples.isEmpty()) return result
        if (index.scopeModel.outside(query) < OUT_OF_SCOPE) return result
        return AssistantUnderstanding.Unclear(suggestions(offered(index, isOffered)))
    }

    /**
     * How sure the scope model has to be before a reading is dropped. High on purpose: a wrong
     * "outside" costs a request that was meant, a wrong "inside" only a weak answer.
     */
    private const val OUT_OF_SCOPE = 0.9

    /**
     * The further answers offered under an explanation: only ones about the same part of the app.
     *
     * "Wie melde ich mich mit Fingerabdruck an" was followed by the reporting of a driving licence
     * as "see also" - "melde" had scored for it. An answer about no module is followed only by
     * others about no module.
     */
    private fun related(
        best: AssistantHelpEntry,
        scores: List<Pair<AssistantHelpEntry, Int>>
    ): List<AssistantHelpEntry> = scores
        .drop(1)
        .map { it.first }
        .filter { it.module == best.module }
        .take(MAX_ALTERNATIVES)

    /**
     * The capabilities on offer, each absent one replaced by the one standing in for it.
     *
     * The absent one keeps its words and takes the stand-in's identity, so "Portal öffnen" reaches
     * the portal's sign-in while the module itself is not offered (see [AssistantSkill.standsInFor]).
     */
    private fun offered(
        index: AssistantIndex,
        isOffered: (AssistantSkill) -> Boolean
    ): List<AssistantSkillEntry> {
        val standIns = index.skills
            .filter { it.skill.standsInFor != null && isOffered(it.skill) }
            .associateBy { it.skill.standsInFor }

        return index.skills.mapNotNull { entry ->
            if (isOffered(entry.skill)) entry
            else standIns[entry.skill.id]?.let { entry.copy(skill = it.skill) }
        }
    }

    /**
     * What an answer offers to open.
     *
     * **What the answer itself names comes first.** An entry that carries a capability id was
     * written about that capability. Without one, the matcher's best guess is offered only when it
     * lies in the entry's own module, and the module's screen is the last resort.
     *
     * **An entry about no module offers nothing.** "Wie melde ich mich mit Fingerabdruck an" was
     * answered correctly and then offered to open the reports - "melde" had scored for them. A
     * guess from outside the subject of the answer is a button to the wrong place.
     */
    private fun offerFor(
        entry: AssistantHelpEntry,
        guess: AssistantSkill?,
        available: List<AssistantSkillEntry>
    ): AssistantSkill? {
        entry.skillId?.let { named ->
            available.firstOrNull { it.skill.answersFor(named) }?.let { return it.skill }
        }
        val module = entry.module ?: return null

        return guess?.takeIf { it.module == module }
            ?: available.firstOrNull {
                it.skill.module == module && it.skill.ability == AssistantAbility.OPEN
            }?.skill
    }

    private val WHITESPACE = Regex("""\s+""")

    private const val HYPHEN = '-'

    /**
     * Everything belonging to one module - for the module help.
     *
     * With it the assistant answers "What can I do in the working times?": the actions from the
     * catalogue and the answers of the help catalogue, both for the same module.
     */
    fun moduleHelp(
        skill: AssistantSkill,
        index: AssistantIndex
    ): List<AssistantHelpEntry> {
        val module = skill.module ?: return emptyList()
        return index.help.filter { it.module == module }
    }

    /**
     * What may still be offered once the writing skill has fallen away.
     *
     * The door to the module the refused action belongs to comes first - it is where the sentence
     * was heading, minus the part that writes - followed by whatever else scored and changes
     * nothing. A refusal must never be answered with a row of things that write.
     */
    private fun harmless(
        best: AssistantSkill,
        scores: List<Pair<AssistantSkillEntry, Int>>,
        available: List<AssistantSkillEntry>,
        index: AssistantIndex
    ): List<AssistantSkill> {
        val opener = best.module?.let { module ->
            available.firstOrNull {
                it.skill.module == module && it.skill.ability == AssistantAbility.OPEN
            }?.skill
        }

        return (listOfNotNull(opener) + scores.map { it.first.skill }.filterNot { it.id in index.doing })
            .distinct()
            .take(MAX_ALTERNATIVES + 1)
    }

    /** The suggestions when **nothing at all** matched: the starters first, then the rest. */
    private fun suggestions(available: List<AssistantSkillEntry>): List<AssistantSkill> =
        available.map { it.skill }
            .sortedByDescending { it.isStarter }
            .take(MAX_ALTERNATIVES + 1)

    /** A skill's score. */
    /**
     * An action beats the door to the room it happens in.
     *
     * **The case this is for.** "Trage mir für heute Urlaub ein" used to answer "Urlaub kann ich
     * dir öffnen." The opener for the leave module carries the plain noun as a keyword and its
     * title *is* that noun, so it scored on "urlaub" twice over - while the request, whose whole
     * point is that sentence, scored on nothing at all. Every module has this: the opener owns the
     * subject word, and the subject word is in every sentence about the subject.
     *
     * **The rule.** When the best match only opens something, and a skill of the **same module**
     * that actually does something was named **outright** - see [hasStrongKeyword] - that one
     * wins. The condition is deliberately a keyword and not a score: a keyword is a word somebody
     * wrote down for this skill, while a title bleeds the subject noun into every skill of the
     * module - which is the very thing being corrected here.
     *
     * So "Urlaub" on its own still opens the module - nothing beyond the noun was said. "Urlaub
     * eintragen" files a request, because "eintragen" was written down for it.
     *
     * **And only from close behind.** The correction is for a near miss, which is what the module
     * noun causes; without a limit it reached arbitrarily far down the list. "Zeig mir die
     * Wochenansicht der Arbeitszeiten" scored the week view 32 and the report 6, and the rule
     * happily handed the answer to the 6 - because the report happened to carry a keyword the
     * sentence contained. A skill that far behind lost on merit.
     */
    private fun preferAction(
        best: Pair<AssistantSkillEntry, Int>,
        scores: List<Pair<AssistantSkillEntry, Int>>,
        tokens: List<String>,
        stopWords: Set<String>
    ): Pair<AssistantSkillEntry, Int> {
        if (best.first.skill.ability != AssistantAbility.OPEN) return best

        val module = best.first.skill.module ?: return best

        return scores.firstOrNull { (entry, points) ->
            entry.skill.ability != AssistantAbility.OPEN &&
                    entry.skill.module == module &&
                    points >= best.second - PREFER_ACTION_MARGIN &&
                    hasStrongKeyword(entry, tokens, stopWords)
        } ?: best
    }

    /**
     * A bare subject with a value beside it means the action that value belongs to.
     *
     * **The case.** "Urlaub vom 12.10. bis 16.10." and "Arbeitszeit von 7 bis 16 Uhr auf 4711"
     * name a subject, a value and no verb. They opened the module - never wrong, never what was
     * meant: a reader takes leave on a stretch of days for a request and a span of hours for a
     * booking. The catalogue says which action a value implies ([AssistantSkill.impliedBy]); this
     * rule only reads it.
     *
     * **Narrow on purpose.** Only the module's own door is replaced - a reading capability that
     * won on its words ("nächster Urlaub") has been named and keeps the sentence. Nothing happens
     * when the sentence carries a verb of its own or asks, refuses, or looks at a state: those say
     * what they want themselves. A time counts only as a **span** of two times; one time of day is
     * as often a question about it as an order. The action is handed the score of the door, so
     * the confirmation rule judges it on what was really said (see [AssistantPolicy]).
     */
    private fun implied(
        best: Pair<AssistantSkillEntry, Int>,
        available: List<AssistantSkillEntry>,
        meaning: AssistantMeaning,
        hasAction: Boolean,
        isQuestion: Boolean
    ): Pair<AssistantSkillEntry, Int> {
        val asks = isQuestion || meaning.asksYesNo || meaning.asksState
        if (asks || meaning.refuses || meaning.contradicts) return best

        // **A verb of creating is no verb of its own here.** "Trag mir für Freitag einen
        // Urlaubstag ein" says "eintragen" and a day, and the action a day implies is exactly an
        // entry - the verb agrees with it rather than saying something else. Any other verb does
        // say something else, and keeps the sentence.
        val creates = AssistantSemanticCategory.CREATE in meaning
        if (hasAction && !creates) return best

        val module = best.first.skill.module ?: return best
        val spansTime = meaning.tokens.count { it.category == AssistantSemanticCategory.TIME } >= 2

        // **And a statement with a span of hours is an entry.** "Ich hab am Montag von 6 bis 15
        // Uhr gearbeitet" reached the report on "gearbeitet"; nobody tells the app when they
        // worked in order to be shown it. Only a reading capability gives way, only to a span of
        // hours - one time of day or a day alone is as often asked about as written down.
        val door = best.first.skill.ability == AssistantAbility.OPEN
        val reader = !best.first.skill.writes && spansTime
        if (!door && !reader) return best

        val carried = buildSet {
            if (door && AssistantSemanticCategory.DATE in meaning) add(AssistantSemanticCategory.DATE)
            if (spansTime) add(AssistantSemanticCategory.TIME)
        }
        if (carried.isEmpty()) return best

        return available.firstOrNull { entry ->
            entry.skill.module == module && entry.skill.impliedBy.any { it in carried } &&
                    (!creates || entry.skill.writes)
        }?.let { it to best.second } ?: best
    }

    /**
     * A day said to a door that takes none belongs to the action of another subject that does.
     *
     * **The case.** "Am Freitag an Geburtstag von Lisa erinnern" opened the birthdays: the subject
     * scored more than the reminding verb. A birthday list cannot do anything with Friday - a
     * reminder is exactly what a day is for there, and the catalogue says so
     * ([AssistantSkill.impliedBy] with [AssistantSemanticCategory.DATE]).
     *
     * **Narrow on purpose.** Only a door gives way, only when no capability of its own module
     * takes a day, never in a question, a refusal or a look at a state, and only to an action
     * that scored at least half of the door on words of its own. The action is handed the score of
     * the door, so the confirmation rule judges it on what was said (see [AssistantPolicy]).
     */
    private fun dateTaker(
        best: Pair<AssistantSkillEntry, Int>,
        scores: List<Pair<AssistantSkillEntry, Int>>,
        available: List<AssistantSkillEntry>,
        meaning: AssistantMeaning,
        isQuestion: Boolean
    ): Pair<AssistantSkillEntry, Int> {
        val door = best.first.skill
        if (door.ability != AssistantAbility.OPEN || AssistantSemanticCategory.DATE !in meaning) return best
        if (isQuestion || meaning.asksYesNo || meaning.asksState || meaning.refuses || meaning.contradicts) return best
        val module = door.module ?: return best
        if (available.any { it.skill.module == module && AssistantSemanticCategory.DATE in it.skill.impliedBy }) return best
        return scores.firstOrNull { (entry, score) ->
            entry.skill.module != module && AssistantSemanticCategory.DATE in entry.skill.impliedBy &&
                    score >= SKILL_THRESHOLD && 2 * score >= best.second
        }?.let { it.first to best.second } ?: best
    }

    /**
     * A question about a stock beats the action that would spend it.
     *
     * **The case this is for.** "Kann ich noch zehn Tage Urlaub nehmen" opened the leave form. The
     * sentence names the subject and carries a [AssistantWordGroup.TAKE] verb, so the request
     * scored twenty against the calculator's five - and on the words alone it was right to. What
     * it missed is the one word that changes what the sentence is: "noch" asks after what is
     * there, and nobody asks after a thing in order to be handed a form for it.
     *
     * **The rule.** When the sentence asks after a state - see [AssistantMeaning.asksState] - and
     * the best match **writes**, the best reading capability of the **same module** answers
     * instead. Same module, because the question is about that subject and no other; reading,
     * because the answer to a question is an answer.
     *
     * **How good that capability has to be depends on what the sentence gave away.** A counted
     * amount names the calculation - "noch zehn Tage" is the leave calculator's own question - so
     * whatever of that module reads may answer it. A bare yes-or-no question names nothing of the
     * sort; it only says that something is being asked. Then the substitute has to be a real
     * contender - at least [SKILL_THRESHOLD] and at least half of what the winner scored - or the
     * assistant is guessing which of five readings was meant. Where it would be guessing, it asks
     * instead (see `AssistantDoubt.QUESTION`).
     *
     * **And not the module's own door either.** "Habe ich noch zehn Tage Urlaub" reached the leave
     * screen - safe, and just as useless: the number the question asks for is in the data, and a
     * skill that fetches it is what this catalogue has capabilities for. Opening counts here for
     * the same reason writing does. Only when the module offers no reading capability at all is
     * the winner left as it stands.
     *
     * **And it keeps the score.** The points say how strongly the sentence named the **subject** -
     * they were earned on "Urlaub", which every capability of the module shares. This rule does not
     * doubt that; it only says which capability of that subject answers. Handing the reading skill
     * its own smaller score instead let a help paragraph overtake it, and "Habe ich noch zehn Tage
     * Urlaub" was explained rather than answered - the same wrong turn the flat bonuses exist to
     * stop.
     *
     * The mirror of [preferAction], and it needs no margin: a sentence that asks after a stock is
     * not to be carried out at any distance.
     */
    private fun preferReading(
        best: Pair<AssistantSkillEntry, Int>,
        scores: List<Pair<AssistantSkillEntry, Int>>,
        meaning: AssistantMeaning
    ): Pair<AssistantSkillEntry, Int> {
        val answers = best.first.skill.writes ||
                best.first.skill.ability == AssistantAbility.OPEN

        // **A question about a day wants that day's data.** "Was habe ich morgen für Termine"
        // named the calendar and a day, and opened the calendar - safe, and not what was asked:
        // the answer for that day is what a reading capability of the module fetches. The day
        // names the reading the way a counted amount does, so it is taken on the same terms.
        val asksAboutDay = (meaning.isQuestion || meaning.asksYesNo) &&
                best.first.skill.ability == AssistantAbility.OPEN &&
                AssistantSemanticCategory.DATE in meaning

        // **"How many" writes nothing.** "Wie viele Einträge sind in meinen Notizen" tied the count
        // with creating a note on "Einträge" - a word of entering - and the tie went to the writer.
        val counts = best.first.skill.writes && AssistantSemanticCategory.BALANCE in meaning

        if (!answers || !(meaning.asksState || asksAboutDay || counts)) return best

        val module = best.first.skill.module ?: return best
        val named = AssistantSemanticCategory.NUMBER in meaning || asksAboutDay

        return scores.firstOrNull { (entry, points) ->
            entry.skill.module == module &&
                    !entry.skill.writes &&
                    entry.skill.ability != AssistantAbility.OPEN &&
                    (named || (points >= SKILL_THRESHOLD && points * 2 >= best.second))
        }?.let { (entry, _) -> entry to best.second } ?: best
    }

    /**
     * **A door's word with a long number names one item behind the door.** "<list> 2027003" said
     * the word of a module's list and a number nobody counts with: a list cannot open one of its
     * entries, so the door was a reading that ignored half the sentence.
     *
     * **Which capability takes the item.** The one of the same module the catalogue says a number
     * implies ([AssistantSkill.impliedBy] with [AssistantSemanticCategory.NUMBER]) - a lookup that
     * takes an item by its reference. Without such a declaration, a reading capability of the
     * module that scored close enough on its own words; with neither the door stays. A capability
     * that writes is never chosen this way. Unlike [implied], a verb or a question does not stop
     * it: "Zeig mir <list> 2027003" and "Wo ist <list> 2027003" want the item all the same.
     *
     * **Why only a long number.** "Zeig mir 3 Einträge" or "die letzten 10" count; an amount or a
     * year is no name of an item. Five digits and more in one word is a reference - an order, a case,
     * an article - and nothing anyone counts with in a sentence to a phone. A lookup whose records
     * are numbered from one says from how many digits ([AssistantSkill.referenceDigits]); a shorter
     * number then refers only as the last word ("<list> 23"), where no amount stands.
     */
    private fun preferItem(
        best: Pair<AssistantSkillEntry, Int>,
        scores: List<Pair<AssistantSkillEntry, Int>>,
        available: List<AssistantSkillEntry>,
        meaning: AssistantMeaning,
        query: String
    ): Pair<AssistantSkillEntry, Int> {
        if (best.first.skill.ability != AssistantAbility.OPEN || best.first.skill.writes) return best
        if (meaning.refuses) return best
        val module = best.first.skill.module ?: return best

        val declared = available.firstOrNull { entry ->
            entry.skill.module == module &&
                    !entry.skill.writes &&
                    AssistantSemanticCategory.NUMBER in entry.skill.impliedBy
        }
        val digits = (declared?.skill?.referenceDigits ?: ITEM_DIGITS).coerceIn(1, ITEM_DIGITS)
        val last = tokenize(query).lastOrNull()
        if (meaning.tokens.none { namesItem(it, digits, last) }) return best
        if (declared != null) return declared to best.second

        return scores.firstOrNull { (entry, points) ->
            entry.skill.module == module &&
                    !entry.skill.writes &&
                    entry.skill.ability != AssistantAbility.OPEN &&
                    points >= SKILL_THRESHOLD &&
                    points * 2 >= best.second
        }?.let { (entry, _) -> entry to best.second } ?: best
    }

    /** Whether [query] names by its number the one thing [skill] looks up: "Auftrag 2027003". */
    private fun isItem(skill: AssistantSkill, meaning: AssistantMeaning, query: String): Boolean =
        skill.ability != AssistantAbility.OPEN && !skill.writes && tokenize(query).lastOrNull().let { last ->
            val digits = if (AssistantSemanticCategory.NUMBER in skill.impliedBy) skill.referenceDigits.coerceIn(1, ITEM_DIGITS) else ITEM_DIGITS
            meaning.tokens.any { namesItem(it, digits, last) }
        }

    /**
     * A number of [ITEM_DIGITS] digits and more within one word - a reference, not an amount. One of
     * at least [digits] digits refers as well when it is the [last] word of the sentence.
     */
    private fun namesItem(token: AssistantSemanticToken, digits: Int, last: String?): Boolean {
        if (token.category != AssistantSemanticCategory.NUMBER) return false
        if (token.rawValue.any(Char::isWhitespace)) return false
        val count = token.rawValue.count(Char::isDigit)

        return count >= ITEM_DIGITS ||
                (count >= digits && last != null && tokenize(token.rawValue).lastOrNull() == last)
    }

    /** From how many digits a number names an item rather than counting something. */
    private const val ITEM_DIGITS = AssistantSkill.REFERENCE_DIGITS

    /**
     * Whether a negation of the input stands right before one of the door's own words - "keine
     * Notizen", "kein Kalender". Up to two words after it, for "keine neuen Notizen".
     */
    private fun refusesDoor(words: List<String>, entry: AssistantSkillEntry, index: AssistantIndex): Boolean =
        words.indices.any { at ->
            AssistantSemantics.isNegation(words[at], index) &&
                    words.drop(at + 1).take(REFUSED_DOOR_REACH).any { word ->
                        hasStrongKeyword(entry, listOf(word), index.stopWords)
                    }
        }

    /** How many words after a negation may still carry the door's word it refuses. */
    private const val REFUSED_DOOR_REACH = 2

    /** Whether this is a module's door and the user said one of its own words outright. */
    private fun namesDoor(
        entry: AssistantSkillEntry,
        tokens: List<String>,
        stopWords: Set<String>
    ): Boolean = entry.skill.ability == AssistantAbility.OPEN &&
            hasStrongKeyword(entry, tokens, stopWords)

    /**
     * Whether the user said a keyword of this skill **outright**.
     *
     * Outright means the word itself, or every word of a keyword made of several. A shared
     * beginning does not count here, however long: "urlaubsantrag" begins with "urlaub", so a bare
     * "Urlaub" would otherwise look like naming the request - and every skill of the module carries
     * some word starting with the module's noun. That is precisely the bleed [preferAction] exists
     * to stop, so it must not walk back in through the prefix rule.
     *
     * Scoring is more generous on purpose (see [INFLECTION_LENGTH]): getting a plural onto the
     * right skill is worth a near miss, while taking a module's door away from it is not.
     */
    private fun hasStrongKeyword(
        entry: AssistantSkillEntry,
        tokens: List<String>,
        stopWords: Set<String>
    ): Boolean = entry.wordings(stopWords).keywords.any { words ->
        when {
            words.isEmpty() -> false
            words.size > 1 -> words.all { carriedBy(it, tokens) }

            // The word that is left, not the keyword as written - the same slip that made six
            // keywords unmatchable made "trag ein" invisible here, so "trag mir eine Arbeitszeit
            // für heute ein" went on losing to the module it happens in.
            //
            // Inflections count, compounds and bare beginnings do not. "Auswertung" and
            // "auswerten" are one word, and the catalogue writes nouns while people speak verbs -
            // demanding the exact spelling here left "Arbeitszeiten auswerten" with the module.
            // "Urlaubsantrag" against "Urlaub" stays excluded, which is the whole point of this
            // check: a compound is not the word, and the module's noun bleeds into every skill
            // it has (see [preferAction]).
            else -> words.single().let { word ->
                tokens.any { token -> word == token || sameWord(word, token) }
            }
        }
    }

    private fun scoreSkill(
        entry: AssistantSkillEntry,
        tokens: List<String>,
        normalized: String,
        stopWords: Set<String>,
        weights: Map<String, Float> = emptyMap()
    ): Int {
        var score = scoreKeywords(entry, tokens, normalized, stopWords, weights)

        score += matchWords(entry.wordings(stopWords).title, tokens) * SCORE_TITLE

        return score
    }

    /**
     * What one keyword word is worth against the input.
     *
     * Three tiers, and the order between them is the point:
     *
     * - **Written out** - the word itself is in the input. The strongest evidence there is.
     * - **The same word in another shape** - "Lohnabrechnungen" against "lohnabrechnung",
     *   "Anlagen" against "Anlage", "beginnt" against "beginnen". German puts an ending on nearly
     *   everything, so this has to count: either the leftover is an ending ([isEnding]), or the
     *   two share a stem ([isSameStem]), or what they have in common is simply long enough that
     *   they are hardly ever two words ([INFLECTION_LENGTH]).
     * - **A shared beginning and nothing more** - "woche" begins "wochenansicht" too, and those
     *   really are two different things.
     *
     * The first tier stands **above** the second on purpose. Both were worth the same once, and
     * then "Kontakt" opened the contact **points** rather than the contact screen: one skill has
     * the word itself, the other merely begins with it, and a draw was decided by whichever stood
     * first in the catalogue.
     */
    private fun scoreWord(word: String, tokens: List<String>): Int = best(word, tokens).points

    /**
     * What one word of a keyword is worth against one word of the input.
     *
     * **The whole ladder, in one place.** It used to be written out three times - once for
     * scoring, once for finding which word answered, once for the words of a phrase - and the
     * three drifted apart the moment a rung was added. The typo rule was in the first and not in
     * the second, so a misspelling scored three points and was then thrown away again because
     * nothing could say which word it had scored against. From here on a new rung reaches all
     * three or none.
     */
    private fun match(
        word: String,
        token: String,
        inPhrase: Boolean = false,
        spoken: Boolean = true
    ): Int = when {
        word == token -> SCORE_KEYWORD

        sameWord(word, token) -> SCORE_KEYWORD_INFLECTED

        shares(word, token) && shared(word, token) >= INFLECTION_LENGTH -> SCORE_KEYWORD_INFLECTED

        // **Only when the keyword stands alone.** A compound says what a sentence is about, which
        // is the whole of the evidence when one word is all there is. It is not the word itself,
        // though, and a phrase claims words: "Stundenkonto anzeigen" would otherwise satisfy the
        // evaluation's "stunden anzeigen" and take a sentence that names the time accounts
        // outright. The head of a German compound is at its end, and "Stundenkonto" is a Konto.
        isCompound(word, token) -> if (inPhrase || !spoken) 0 else SCORE_KEYWORD_INFLECTED

        // **The other end of a compound is its head**, and the head is what the word *is*: a
        // "Jahresurlaubsantrag" is an Urlaubsantrag, a "Firmenmitarbeiterliste" a
        // Mitarbeiterliste. That is why this one may stand inside a phrase where a front
        // compound may not ("Sommerurlaubsantrag stellen" is "urlaubsantrag stellen"). Only long
        // keywords, so that "konto" never turns an "Überstundenkonto" into the user account.
        spoken && isHeadCompound(word, token) -> SCORE_KEYWORD_INFLECTED

        // **Never a guess about a guess.** A reconstructed word is already the matcher's own work
        // (see [words]), and letting the typo rule loose on one multiplies two uncertainties.
        // It did: "lege an" became the word "anlege", which is one letter from "Anlage", and a
        // bare verb with no subject in it opened a module. A word the matcher built itself is
        // matched as itself or as an inflection of itself, and not by resemblance.
        // **A word one may say for the other** (see [AssistantConcepts]): "Verabredung" for the
        // "Termin" a catalogue wrote, "paystub" for its "payslip". Worth what an inflection is -
        // the meaning is the same, the word is not - and never for a word the matcher built.
        spoken && AssistantConcepts.related(word, token) -> SCORE_KEYWORD_INFLECTED

        isTypo(word, token) -> if (spoken) SCORE_KEYWORD_TYPO else 0

        // **A particle is a word of its own, not the start of one.** "nach", "unter", "vor" begin
        // half the language - "Nachtmodus", "Unterlagen", "Vorlage" - and "Ich fahre nach Hause"
        // switched the dark mode on because the night mode begins with the word for "to". Only
        // the keyword may be the shorter of the two then: a particle written as a keyword still
        // begins the words that continue it.
        //
        // **Nor is a short word the start of one a letter longer.** "time" is not "timer", "plan"
        // is not "plane": at four letters one more letter makes another word as often as another
        // form, and the forms of such words are matched as themselves.
        shares(word, token) && !(token in PARTICLES && token.length < word.length) &&
                !(token.length == MIN_PREFIX_LENGTH && word.length == token.length + 1) ->
            SCORE_KEYWORD_PREFIX

        // **Last, and only for a word long enough to have a sound of its own.** Below six letters
        // the phonetic code collapses half the language into the same number - "az" and "as" are
        // one sound and two different things. The same two guards as the typo rule otherwise: never
        // on a word the matcher built itself, and never as one of the words of a phrase, because a
        // phrase claims that several things were **said**.
        !inPhrase && spoken && word.length >= MIN_SOUND_LENGTH &&
                token.length >= MIN_SOUND_LENGTH &&
                AssistantPhonetics.sameSound(word, token) -> SCORE_KEYWORD_SOUND

        else -> 0
    }

    /**
     * Whether the input glued this keyword into a longer word.
     *
     * German builds nouns by sticking them together, and the result means the thing the keyword
     * names: a "Stundennachweis" is about hours, a "Fuehrerscheinkontrolle" about the licence.
     * The plain shared-beginning rule gives those two points, which is under the threshold, so a
     * compound nobody thought to write down reached nothing at all.
     *
     * Two conditions keep it from swallowing the pairs [INFLECTION_LENGTH] exists to separate. The
     * keyword has to be a **whole** noun of its own - six letters, so "woche" does not qualify and
     * "wochenansicht" stays a different thing - and what follows has to be a word too, four
     * letters at least, rather than an ending. It stays below a word written out in full: a
     * compound is evidence about a subject, not proof that this exact thing was named.
     */
    private fun isCompound(word: String, token: String): Boolean =
        word.length >= MIN_COMPOUND_LENGTH && token.startsWith(word) &&
                token.length - word.length >= MIN_COMPOUND_REST

    /** Whether the input ends in this keyword behind a modifier of its own - see [match]. */
    private fun isHeadCompound(word: String, token: String): Boolean =
        word.length >= MIN_HEAD_LENGTH && token.endsWith(word) &&
                token.length - word.length >= MIN_HEAD_MODIFIER

    /**
     * Whether the two are the same word with one slip in it.
     *
     * **Where the slips come from.** Speech recognition hands over what it heard in a hall with a
     * concrete mixer running, and a thumb on a phone on a building site is not a thumb at a desk.
     * "Krankmledung", "Ueberstuden", "Fuehrerschien", "Resturlab" - every one of those is
     * unmistakable to a reader and was worth nothing at all to the matcher, which is the kind of
     * failure that makes people stop using a thing.
     *
     * **One slip, and only in a long word.** Exactly one letter inserted, dropped, changed, or two
     * neighbours swapped - the four ways a hand and an ear go wrong. From five letters up, because
     * below that one letter is most of the word: "az" and "ab" are not each other's typo, they are
     * two words. Five and not six: "Urlab" is the commonest slip of the commonest
     * word, and the 44 sentences that must reach nothing stayed unanswered with it. The first
     * letter has to stand, which is both a real property of slips and what keeps this from
     * comparing everything with everything.
     *
     * **Worth less than the word itself** (see [SCORE_KEYWORD_TYPO]). A guess about what was meant
     * must not outrank something that was actually said.
     */
    internal fun isTypo(word: String, token: String): Boolean = when {
        word.isEmpty() || token.isEmpty() || word.first() != token.first() -> false

        // **A short word keeps only the slips that cannot be another word.** Two neighbours
        // swapped ("drak", "taks" for "dark", "task") or one letter dropped from the middle of a
        // five-letter word ("taks" for "tasks") leave every letter of it in place; a changed
        // letter in four makes a new word as often as a slip ("Haus", "Hals").
        word.length < MIN_TYPO_LENGTH || token.length < MIN_TYPO_LENGTH -> shortSlip(word, token)

        word.length == token.length -> oneSubstitution(word, token)

        word.length == token.length + 1 -> oneDeletion(word, token)

        token.length == word.length + 1 -> oneDeletion(token, word)

        else -> false
    }

    /** A slip in a word of four letters - see [isTypo]. */
    private fun shortSlip(word: String, token: String): Boolean = when {
        // One of a pair left out: every letter still stands there. "cal" for "call", "kan" for "kann".
        word.length == token.length + 1 && token.length >= MIN_PAIR_TYPO_LENGTH &&
                word.indices.any { at -> at > 0 && word[at] == word[at - 1] && word.removeRange(at, at + 1) == token } -> true

        minOf(word.length, token.length) < MIN_SHORT_TYPO_LENGTH -> false

        word.length == token.length -> word.indices.filter { word[it] != token[it] }.let { at ->
            at.size == 2 && at[1] == at[0] + 1 &&
                    word[at[0]] == token[at[1]] && word[at[1]] == token[at[0]]
        }

        word.length == token.length + 1 -> word.last() == token.last() && oneDeletion(word, token)

        else -> false
    }

    /** Same length: one letter changed, or two neighbours swapped. */
    private fun oneSubstitution(word: String, token: String): Boolean {
        val differing = word.indices.filter { word[it] != token[it] }

        return when (differing.size) {
            1 -> true

            2 -> differing[1] == differing[0] + 1 &&
                    word[differing[0]] == token[differing[1]] &&
                    word[differing[1]] == token[differing[0]]

            else -> false
        }
    }

    /** One letter longer: the shorter one is the longer with a single letter taken out. */
    private fun oneDeletion(longer: String, shorter: String): Boolean {
        var skipped = false
        var index = 0

        shorter.forEach { character ->
            if (index < longer.length && longer[index] != character) {
                if (skipped) return false
                skipped = true
                index++
            }
            if (index >= longer.length || longer[index] != character) return false
            index++
        }

        return true
    }

    /**
     * Whether one of the two words begins the other, far enough in to mean anything.
     *
     * The length was asked of the **keyword** here for a long time, and only of the keyword. So
     * "nachweis" counted as met by the word "nach", "auslagen" by "au", "nachrichten" by "nach" -
     * a four-letter word walking into every long noun that happens to start with it. It cost
     * nothing while keywords were nouns somebody typed; the moment whole phrases were composed
     * from them, "Ich gehe jetzt nach Hause" was scoring twenty-seven points for the security pass.
     *
     * What the rule always meant is the **shared** part, which is the shorter of the two - see
     * [shared].
     */
    private fun shares(word: String, token: String): Boolean =
        shared(word, token) >= MIN_PREFIX_LENGTH &&
                (token.startsWith(word) || word.startsWith(token))

    /** How much of a beginning the two words have in common - the shorter one, at most. */
    private fun shared(word: String, token: String): Int = minOf(word.length, token.length)

    /**
     * Whether the two are the same word - written out, or in another shape of itself.
     *
     * The one rung of the ladder the semantic layer needs (see [AssistantSemantics]): a word group
     * writes "eintragen", a person says "trage ein" or "eingetragen", and a reading that demanded
     * the exact spelling would be a second, worse matcher beside this one.
     */
    fun isSameWord(word: String, token: String): Boolean = word == token || sameWord(word, token)

    /** Whether the two are one word in two shapes - by its ending, or by its stem. */
    private fun sameWord(word: String, token: String): Boolean =
        (shares(word, token) && isEnding(word, token)) || isSameStem(word, token)

    /**
     * Whether the two words are the same verb with two different endings.
     *
     * [isEnding] gets the pairs where one word simply continues the other - "Anlage", "Anlagen".
     * A conjugated verb is not like that: "beginnen" and "beginnt" part company at the seventh
     * letter and neither begins the other, so nothing that compares beginnings will ever put them
     * together. "Meine Schicht **beginnt** jetzt" therefore reached nothing, while the catalogue
     * had written down "schicht beginnen".
     *
     * Both words are cut back to their stem and the stems compared. The cut is one ending from a
     * closed list and only when at least four letters are left, which is what keeps "Zeit" from
     * becoming "Zei" and colliding with everything.
     */
    private fun isSameStem(word: String, token: String): Boolean =
        word.length > MIN_PREFIX_LENGTH && token.length > MIN_PREFIX_LENGTH &&
                (stem(word) == stem(token) || word.regionMatches(0, token, 0, MIN_SLAVIC_STEM) &&
                        slavicStem(word) == slavicStem(token))

    /**
     * One Polish or Czech case ending off the end - a light stemmer in the spirit of the ones the
     * research literature uses for these languages (Dolamic and Savoy for Czech): no dictionary,
     * one ending from a closed list, longest first.
     *
     * **Why it is needed.** German inflects by adding to a word, which [isEnding] reads. Polish
     * and Czech replace the ending: "koszty" and "kosztów", "přesčasy" and "přesčasů" share the
     * stem and neither begins with the other. **Why it is safe for German.** It only cuts where at
     * least [MIN_SLAVIC_STEM] letters stay - five, where German stems that differ in a vowel at
     * the end are short words the other rules already handle - and the German corpus was measured
     * with it switched on: not one sentence moved.
     */
    private fun slavicStem(word: String): String = slavicStems[word]

    private val slavicStems = AssistantMemo<String, String>(MOST_WORDS) { word ->
        val ending = SLAVIC_ENDINGS.firstOrNull {
            word.endsWith(it) && word.length - it.length >= MIN_SLAVIC_STEM
        }
        if (ending == null) word else word.dropLast(ending.length)
    }

    /** One verb ending off the end, longest first, and never below [MIN_PREFIX_LENGTH]. */
    private fun stem(word: String): String = stems[word]

    private val stems = AssistantMemo<String, String>(MOST_WORDS) { word ->
        val ending = STEM_ENDINGS.firstOrNull {
            word.endsWith(it) && word.length - it.length >= MIN_PREFIX_LENGTH
        }

        if (ending == null) word else word.dropLast(ending.length)
    }

    /**
     * Whether the two words differ by nothing but a German ending.
     *
     * **The length rule alone was too blunt.** [INFLECTION_LENGTH] says two words sharing eight
     * characters are the same word - true, but it also said the opposite about every shorter one,
     * and German inflects short words as eagerly as long ones. "Anlage" against "Anlagen", "Alarm"
     * against "Alarme", "Kollege" against "Kollegen", "gehen" against "gehe": each of those is one
     * word in two shapes, each was worth two points, and two points is under the threshold - so
     * every one of them reached nothing at all.
     *
     * What separates those from the pairs the length rule exists to keep apart is not length but
     * **what is left over**. "Woche" begins "Wochenansicht" and the leftover is a whole second
     * noun; "Kontakt" begins "Kontaktstellen" the same way. An ending is at most two letters and
     * comes from a list this language has had for centuries. So the leftover is what is asked
     * about, and the length rule stays behind it for everything else.
     */
    private fun isEnding(word: String, token: String): Boolean {
        val longer = if (token.length > word.length) token else word
        val shorter = if (token.length > word.length) word else token

        return longer.length > shorter.length && longer.substring(shorter.length) in ENDINGS
    }

    /**
     * Only what the catalogue wrote down for this skill.
     *
     * Kept apart from title and description because the two answer different questions. Title and
     * description tell how close a skill is to the subject; the keywords tell whether the user
     * actually named **this** skill. Choosing between an action and the door to the room it happens
     * in needs the second question, not the first - see [preferAction].
     */
    private fun scoreKeywords(
        entry: AssistantSkillEntry,
        tokens: List<String>,
        normalized: String,
        stopWords: Set<String>,
        weights: Map<String, Float>
    ): Int {
        // **What each input word earned, at most once.** Not a running total, because a skill with
        // "urlaubstage", "urlaubskonto" and "urlaubsanspruch" in its list would otherwise collect
        // three payments for the single word "Urlaub" - and then the length of a keyword list is
        // what decides the answer, not how well it fits. "Urlaub" went to the leave *balance* for
        // exactly that reason, while the leave screen, which is what the word means, came second.
        val earned = mutableMapOf<String, Int>()

        val wordings = entry.wordings(stopWords)
        entry.keywords.forEachIndexed { at, keyword ->
            val words = wordings.keywords[at]

            when {
                words.isEmpty() -> Unit

                // A keyword of several words is worth more than a single one, because it is more
                // specific: "arbeitszeit erfassen" names an action, "arbeitszeit" only a subject.
                // Without that, the skill that merely *opens* the working times won every sentence
                // about creating one - it carries the noun, and the noun was all that counted.
                //
                // These do add up: two different phrases matching is two different things the user
                // said, not the same word paid for twice.
                words.size > 1 -> {
                    // A keyword that **is** the period - "diese woche" - is said when the period
                    // is, word for word; the damping of [AssistantWords.dated] is for a word of a
                    // date standing in for something else.
                    val period = tokens is AssistantWords &&
                            words.all { it in tokens.dated && it in tokens } ||
                            writtenOut(keyword, words, tokens, normalized)
                    val consumed = if (period) words else words.map { carriedToken(it, tokens) }

                    // Each word of the phrase by a word of its own: "Arbeitsanweisungen zeigen"
                    // satisfied "zeiten zeigen" with the single "zeigen" - once as itself, once as
                    // a slip of "zeiten" - and the working times took the work instructions.
                    if (consumed.none { it == null } && consumed.distinct().size == consumed.size) {
                        // Written exactly that way is the strongest form there is. Scattered still
                        // counts - "arbeitszeit **fuer heute** erstellen" is how people talk, and
                        // demanding the words side by side made the assistant miss its own main
                        // operation - it is only worth a little less.
                        val points = SCORE_KEYWORD * words.size +
                                if (normalized.contains(keyword)) SCORE_PHRASE else 0

                        // **Filed under the words it answered to, not added up.** Two phrases that
                        // consumed the same input words are one piece of evidence written twice,
                        // and a skill must not be paid twice for it. It matters far more since the
                        // catalogue composes its wordings: "arbeitszeiten zeigen", "arbeitszeiten
                        // anzeigen" and "zeige arbeitszeiten" are one sentence in three shapes, and
                        // adding them up let the evaluation beat the week view on a sentence that
                        // actually said "Wochenansicht" - on nothing but the number of ways there
                        // are to say the other thing. Two phrases consuming **different** words do
                        // still add up: that is two things the user said.
                        val evidence = consumed.filterNotNull().distinct().sorted()
                            .joinToString(SPACE)

                        earned[evidence] =
                            maxOf(earned[evidence] ?: 0, weigh(points, words, weights))
                    }
                }

                // **The one word that is left**, not the keyword it was written as. A keyword made
                // mostly of filler collapses to a single word here - "bin ich eingestempelt" is
                // "eingestempelt", "wie gestern" is "gestern" - and comparing the *written* form
                // against single input words could then never match at all. Six keywords in the
                // catalogue were dead for that reason, among them the one the status question is
                // usually asked with.
                else -> {
                    val word = words.single()
                    val token = matchedToken(word, tokens)
                    val points = if (writtenOut(keyword, words, tokens, normalized)) SCORE_KEYWORD
                    else scoreWord(word, tokens)

                    if (token != null && points > 0) {
                        earned[token] =
                            maxOf(earned[token] ?: 0, weigh(points, listOf(word), weights))
                    }
                }
            }
        }

        return earned.values.sum()
    }

    /**
     * Whether a keyword holding a word of a date stands in the sentence word for word.
     *
     * Then the date word is part of the name - "week view", "diese woche" - and counts in full;
     * the damping of [AssistantWords.dated] is for a date word standing in for something else.
     */
    private fun writtenOut(
        keyword: String,
        words: List<String>,
        tokens: List<String>,
        normalized: String
    ): Boolean = tokens is AssistantWords && words.any { it in tokens.dated } &&
            (" $normalized ").contains(" $keyword ")

    /**
     * The words of a keyword that carry evidence - with a trailing particle glued back on.
     *
     * **The particle is the meaning.** "was steht an" lost "was" and "an" as stop words and was
     * left as "steht" - and then every sentence with a "steht" in it asked for the next
     * appointment, "Was steht auf meiner Liste" included. The input has its particles put back in
     * front of the verb (see [words]), so the keyword is read the same way: "ansteht" against
     * "ansteht", and "aufsteht" is something else.
     */
    internal fun keywordWords(keyword: String, stopWords: Set<String>): List<String> {
        val all = keyword.split(SPACE).filterNot { it.isBlank() }
        val words = all.filterNot { it in stopWords }
        val particle = all.lastOrNull()
            ?.takeIf { all.size > 1 && it in stopWords && it in PARTICLES }
            ?: return words
        val verb = all.dropLast(1)
            .lastOrNull { it !in stopWords && it !in PARTICLES && it.length >= MIN_STEM_LENGTH }
            ?: return words

        return words.map { if (it == verb) particle + it else it }
    }

    /**
     * What a match is worth once the distinctiveness of its words is counted in.
     *
     * The weight of a wording is the weight of its **most distinctive** word, not the average: a
     * phrase is as telling as the rarest thing in it, and averaging would let a filler word dilute
     * the one word that settles the question. Without weights - a hand-built index in a test - it
     * is the plain score (see [AssistantWeights]).
     */
    private fun weigh(points: Int, words: List<String>, weights: Map<String, Float>): Int {
        if (weights.isEmpty() || points <= 0) return points

        val weight = words.maxOfOrNull { weights[it] ?: 1f } ?: 1f

        return kotlin.math.round(points * weight).toInt()
    }

    /**
     * Which word of the input carried this keyword word **inside a phrase** - `null` when none did.
     *
     * Stricter than [scoreWord] on purpose: a phrase claims that several things were said, so each
     * of them has to be the word itself in some shape - written out, inflected, glued into a
     * compound or mistyped - and not merely something that starts the same way. A bare shared
     * beginning is evidence enough to score two points on its own; it is not evidence enough to be
     * counted as one of three words the user supposedly said. That line is the score itself: every
     * rung above [SCORE_KEYWORD_PREFIX] counts, the last one does not.
     */
    private fun carriedToken(word: String, tokens: List<String>): String? {
        fun find() = tokens.firstOrNull { matchIn(word, it, tokens, inPhrase = true) >= SCORE_KEYWORD_TYPO }
        if (tokens !is AssistantWords) return find()
        val known = tokens.found.carried
        return (known[word] ?: AssistantWords.Match(find(), 0).also { known[word] = it }).token
    }

    /**
     * Whether the input carries [word] - written out, or inside a longer word.
     *
     * **German glues words together.** "Arbeitszeiteintrag" is one token and contains
     * "arbeitszeit"; "erstelle" is "erstellen" with the ending eaten. A phrase like "arbeitszeit
     * erstellen" demanded both words exactly, so a sentence that said the same thing in the way
     * people actually write it matched nothing at all - and "Erstelle mir für morgen einen
     * Arbeitszeiteintrag von 6 bis 14 Uhr" ended up starting the clock instead, because the word
     * "Uhr" happened to be a keyword somewhere else.
     *
     * **Only long words are allowed to be found inside another.** From eight characters up, two
     * words sharing a beginning are the same word; below that they are not - "woche" begins
     * "wochenansicht", and a phrase would otherwise be satisfied by a word nobody said. That is the
     * same line [scoreWord] draws, and for the same reason.
     */
    private fun carriedBy(word: String, tokens: List<String>): Boolean =
        carriedToken(word, tokens) != null

    /** Which word of the input a keyword word answered to best - `null` when none did. */
    private fun matchedToken(word: String, tokens: List<String>): String? = best(word, tokens).token

    /** The word of the input that answers best to [word], the first of several alike. */
    private fun best(word: String, tokens: List<String>): AssistantWords.Match {
        fun find(): AssistantWords.Match {
            var token: String? = null
            var points = 0
            tokens.forEach { said ->
                val scored = matchIn(word, said, tokens)
                if (scored > points) {
                    token = said
                    points = scored
                }
            }
            return AssistantWords.Match(token, points)
        }
        if (tokens !is AssistantWords) return find()
        val known = tokens.found.best
        return known[word] ?: find().also { known[word] = it }
    }

    /**
     * [match] for a word of this input. A word the matcher joined itself - the parts of a
     * hyphenated word - is evidence only as itself or inflected: "emailadresse" begins with
     * "email", and a shared beginning is not what was said.
     */
    private fun matchIn(word: String, token: String, tokens: List<String>, inPhrase: Boolean = false): Int =
        if (tokens is AssistantWords && token in tokens.dated) {
            // **A date says when, not what.** "Trag nächste Woche einen Termin ein" read the
            // "nächste" of the week as the "nächster" of "nächster Termin" and answered with the
            // next appointment, sure of itself - and "Add an appointment next week" did the same
            // with the word written out. A word that is only part of a date counts for little:
            // half when written out - a keyword that is itself the period ("diese woche") still
            // carries - and a point inflected. A word that is a date by itself ("heute",
            // "today") is not marked (see [dated]).
            when {
                word == token -> SCORE_KEYWORD_PREFIX
                sameWord(word, token) -> SCORE_KEYWORD_SOUND
                else -> 0
            }
        } else if (tokens is AssistantWords && token in tokens.exact) {
            when {
                word == token -> SCORE_KEYWORD
                sameWord(word, token) -> SCORE_KEYWORD_INFLECTED
                else -> 0
            }
        } else {
            match(word, token, inPhrase = inPhrase, spoken = spoken(tokens, token))
        }

    /**
     * Whether this word was really said, or put together by [words].
     *
     * A plain list - a test that builds its own words, a caller from outside - is taken at its
     * word: everything in it was said.
     */
    private fun spoken(tokens: List<String>, token: String): Boolean =
        tokens !is AssistantWords || token in tokens.spoken

    /** A help answer's score. */
    private fun scoreHelp(
        entry: AssistantHelpEntry,
        tokens: List<String>,
        stopWords: Set<String>
    ): Int {
        val title = helpTitleHits(entry, tokens, stopWords)
        val text = matchWords(entry.text, tokens, stopWords)
        return title * SCORE_HELP_TITLE + text * SCORE_HELP_TEXT
    }

    /** How many words of the input stand in a help answer's heading exactly as they were said. */
    private fun exactTitleHits(
        entry: AssistantHelpEntry,
        tokens: List<String>,
        stopWords: Set<String>
    ): Int {
        val words = tokenize(entry.title).toSet()
        return tokens.count { it.length >= MIN_PREFIX_LENGTH && it !in stopWords && it in words }
    }

    /**
     * How many words of the input stand in a help answer's **heading**.
     *
     * The heading and the path it hangs under ("Startseite > Urlaub > Neuerstellung"), not the
     * answer's text: a paragraph collects words nobody weighted, and this number is asked precisely
     * when it has to say whether the answer is **about** the question - see [HELP_TITLE_ANSWER].
     */
    private fun helpTitleHits(
        entry: AssistantHelpEntry,
        tokens: List<String>,
        stopWords: Set<String>
    ): Int = matchWords(entry.title + SPACE + entry.group, tokens, stopWords)

    /**
     * Whether an answer may be shown at all.
     *
     * **An answer about a module is as private as the module itself.** The safety passport and the
     * trainee area hang on a release the backend grants per person, and whoever has none must not
     * be told what stands in there either: explaining a module nobody can open says the same thing
     * as offering it, only in more words. The capabilities were filtered this way from the start
     * (`AssistantSkill.isOffered`); the answers were not, and both the built-in help and the
     * knowledge base carry the same module marks.
     *
     * Read off what is on offer rather than asked of the host again: the module of an answer is
     * released exactly when a capability of that module is. An answer that names a single
     * capability hangs on that one - a released module can still keep an action to itself.
     *
     * Fail closed. An answer whose module no capability carries is dropped, because there is then
     * nothing to read the release off, and a wrong guess here is the one that costs something.
     */
    private fun AssistantHelpEntry.isOfferedWith(available: List<AssistantSkillEntry>): Boolean =
        (module == null || available.any { it.skill.module == module }) &&
                (skillId == null || available.any { it.skill.answersFor(skillId) })

    /**
     * Whether this capability is the one an answer names, or stands in for it at the moment.
     *
     * The answers about a separate sign-in area name that area. Without its sign-in they are still worth reading - how the
     * search works does not change with the session - and they then offer the way to the sign-in.
     */
    private fun AssistantSkill.answersFor(id: String): Boolean = this.id == id || standsInFor == id

    /**
     * How many of the input's words appear in this text.
     *
     * **Both sides have to be long enough.** The prefix is there for what German does to a word -
     * "urlaub" inside "urlaubstage", "melde" inside "meldung" - and that only means something
     * between words of some length. The length was asked of the input alone, and so a two-letter
     * word standing anywhere in an answer swallowed every long word of a question that happened to
     * begin with it: "Danke" matched a heading because "da" stood in it, and the assistant replied
     * to a thank-you with the safety passport. [MIN_PREFIX_LENGTH] is asked of the answer's word
     * too now, which leaves the compounds and drops the coincidences.
     */
    private fun matchWords(text: String, tokens: List<String>, stopWords: Set<String>): Int =
        matchWords(textWords(text, stopWords), tokens)

    /** The words of a text that are long enough to be compared, and say something. */
    internal fun textWords(text: String, stopWords: Set<String>): Set<String> = tokenize(text)
        .filterNot { it in stopWords || it.length < MIN_PREFIX_LENGTH }
        .toSet()

    private fun matchWords(words: Set<String>, tokens: List<String>): Int {
        if (words.isEmpty()) return 0

        return tokens.count { token ->
            token.length >= MIN_PREFIX_LENGTH &&
                    words.any { it == token || it.startsWith(token) || token.startsWith(it) }
        }
    }

    /**
     * The words an input is compared with: its own, minus the ones that say nothing, plus the ones
     * German hid.
     *
     * Two things are put back here, and both are the same fault seen twice: a word the user said is
     * standing in the sentence in a shape no keyword list will ever contain.
     *
     * **The particle walked off.** German pulls a verb apart and puts its front at the end -
     * "anfangen" becomes "ich fange jetzt an", "aufhoeren" becomes "ich hoere auf". The catalogue
     * writes the infinitive, because that is what a word list contains, and so the commonest way
     * anybody says "I am starting now" matched nothing at all. Every particle actually standing in
     * the sentence is therefore glued back onto every other word: "fange" plus "an" gives
     * "anfange", which is "anfangen" inflected and scores as such.
     *
     * **The particle swallowed a "zu".** "auszustempeln", "einzutragen" - the infinitive with "zu"
     * wedged in behind the particle. Taking it out again gives the word the list has.
     *
     * Nothing is ever taken away by this, only added: a synthetic word can raise a score, never
     * lower one, and it can only be built from words the user actually said.
     */
    internal fun words(
        allTokens: List<String>,
        stopWords: Set<String>,
        language: String = "",
        query: String = ""
    ): AssistantWords {
        val spoken = allTokens.filterNot { it in stopWords }
        val particles = allTokens.filter { it in PARTICLES }

        val rejoined = allTokens.flatMap { token ->
            when {
                token in PARTICLES || token.length < MIN_STEM_LENGTH -> emptyList()
                else -> particles.map { particle -> particle + token }
            }
        }

        // "auszustempeln" -> "ausstempeln". The particle is its own beginning here, so this one
        // needs nothing else from the sentence.
        val unwedged = allTokens.mapNotNull { token ->
            val particle = PARTICLES.firstOrNull { particle ->
                token.length > particle.length + ZU.length + MIN_STEM_LENGTH &&
                        token.startsWith(particle + ZU)
            }
            particle?.let { it + token.substring(it.length + ZU.length) }
        }

        // **"Wo ist meine Notiz" is a search.** Both words are stop words and leave nothing
        // behind, so the sentence named the notes and nothing else, and opened the list. Asked
        // after **one** thing, the place of it is what is searched for; "Wo sind meine Notizen"
        // asks after the whole list and still opens it.
        val searched = WHERE_ONE[language]
            ?.takeIf { (where, one) ->
                // Czech puts its "se" in between: "Kde se nachází ...".
                allTokens.filterNot { it in REFLEXIVE }.zipWithNext()
                    .any { (first, second) -> first == where && second in one }
            }
            ?.let { (_, _, word) -> listOf(word) }
            .orEmpty()

        val joined = hyphenJoins(query, stopWords)


        // **"Vergiss nicht ..." asks to be reminded.** The refusal of forgetting is read as no
        // refusal at all (see `AssistantSemantics`), but that alone left "Don't let me forget to
        // buy milk" with nothing to match: the sentence never says "remind". It is said here, in
        // the word a catalogue writes for it.
        val reminded = REMIND[language]
            ?.takeIf { AssistantSemantics.refusesToForget(allTokens) }
            ?.let { listOf(it) }
            .orEmpty()

        return AssistantWords(
            spoken + rejoined + unwedged + searched + joined + reminded,
            spoken.toSet(),
            (joined.toSet() - spoken.toSet())
        )
    }

    /**
     * The words a hyphen split, put back together.
     *
     * "E-Mail-Adresse" reached the matcher as "e", "mail" and "adresse", and the address of a
     * facility took it - the catalogue that knows "email" and "mailadresse" never heard either.
     * Every run of neighbouring parts is joined: "email", "mailadresse", "emailadresse".
     */
    private fun hyphenJoins(query: String, stopWords: Set<String>): List<String> =
        query.split(WHITESPACE).filter { HYPHEN in it }.flatMap { word ->
            val parts = word.split(HYPHEN).map(::normalize).filter { it.isNotBlank() }
            (parts.indices).flatMap { from ->
                (from + 2..parts.size).map { to -> parts.subList(from, to).joinToString("") }
            }
        }.filterNot { it in stopWords }.distinct()

    /**
     * "Where" and the singular "is" in each language, and the [AssistantWordGroup.SEARCH] word
     * the pair stands for (see [words]).
     */
    /**
     * What a correction asks for instead - `null` when the sentence corrects nothing.
     *
     * A refusal followed by "sondern", "but", "ale", "nur" and their kind: the part after it. A
     * sentence that **starts** with its refusal ("Nicht die Notizen, die Aufgaben", "Not the notes,
     * the tasks") is corrected at its comma, too; in the middle of a sentence a comma is just a
     * comma ("Ich kann nicht kommen, weil ich krank bin") - unless an order to show something
     * follows it: "Ich will nicht in den Kalender, zeig mir die Notizen" says no to the one and
     * asks for the other.
     */
    private fun corrected(query: String, words: List<String>, index: AssistantIndex): String? {
        val refusal = words.indexOfFirst { AssistantSemantics.isNegation(it, index) }
        if (refusal < 0 || AssistantSemantics.takesBack(words.getOrNull(refusal + 1))) return null
        // "**Nie idę** jutro do fryzjera, wykreśl to": the Polish "no" is a "not" before a verb.
        if (words[refusal] == "nie" && words.getOrNull(refusal + 1) in DOING) return null
        // "Nicht vergessen, morgen ..." takes nothing back.
        if (AssistantSemantics.refusesToForget(words)) return null

        val turn = (refusal + 1 until words.size).firstOrNull { words[it] in CORRECTIONS }
        if (turn != null) {
            return words.drop(turn + 1).takeIf { it.isNotEmpty() }?.joinToString(SPACE)
        }
        if (COMMA !in query) return null
        if (refusal != 0) {
            val parts = query.split(COMMA)
            val refused = parts.indexOfFirst { part -> tokenize(part).any { AssistantSemantics.isNegation(it, index) } }
            val order = (refused + 1 until parts.size).firstOrNull { at ->
                tokenize(parts[at]).firstOrNull { it !in index.stopWords }?.let { says(it, index, SHOWING) } == true
            } ?: return null
            return tokenize(parts.drop(order).joinToString(COMMA)).joinToString(SPACE)
        }
        // "Don't delete the note, I still need it" says why, and wants nothing else.
        val rest = query.substringAfter(COMMA)
        if (AssistantAims.isToStay(query.substringBefore(COMMA), index.language) && !AssistantAims.opensWithOrder(rest, index.language)) return null
        return tokenize(rest).takeIf { it.isNotEmpty() }?.joinToString(SPACE)
    }

    private val DOING = setOf("ide", "pojde", "jade", "pojade", "moge", "dam", "zdaze", "przyjde", "mam", "bede")

    /** The words that turn a refusal into what is wanted instead, normalised. */
    private val CORRECTIONS = setOf(
        "sondern", "aber", "nur", "lieber", "but", "rather", "instead", "only", "just",
        "ale", "lecz", "tylko", "raczej", "jen", "pouze", "spis"
    )

    private val SHOWING = setOf(AssistantWordGroup.SHOW, AssistantWordGroup.OPEN)

    private const val COMMA = ","

    /**
     * **"Gibt es eine Notiz zum Garten" looks for one.** Asked whether **a** thing exists, and the
     * thing is a module's own noun, the thing is searched for in it - as with "Wo ist ...". Only
     * then: "Gibt es eine Zugangsbeschränkung am Standort X" asks for a fact a capability of its
     * own answers, and "Gibt es offene Aufgaben" names no single one.
     */
    private fun lookedFor(
        words: AssistantWords,
        allTokens: List<String>,
        index: AssistantIndex,
        available: List<AssistantSkillEntry>
    ): AssistantWords {
        val (shape, one, search) = EXISTS[index.language] ?: return words
        val at = allTokens.windowed(shape.size + 1).indexOfFirst { it.dropLast(1) == shape && it.last() in one }
        val thing = allTokens.getOrNull(at + shape.size + 1)?.takeIf { at >= 0 } ?: return words
        val door = available.any {
            it.skill.ability == AssistantAbility.OPEN && hasStrongKeyword(it, listOf(thing), index.stopWords)
        }
        val ownedElsewhere = available.any {
            it.skill.ability != AssistantAbility.OPEN && hasStrongKeyword(it, listOf(thing), index.stopWords)
        }
        return if (door && !ownedElsewhere) AssistantWords(words + search, words.spoken, words.exact, words.dated) else words
    }

    /**
     * What a sentence does by naming the kind of thing, or by asking after something written.
     *
     * **Naming the kind is creating it.** "Ich muss den Müll rausbringen, als Aufgabe", "Speicher
     * das als Notiz", "Neues To-do: Zaun streichen", "Keep this in a note": no verb of creating,
     * and every reader hears one. When "als"/"as"/"in a" or a colon puts the subject of a door
     * beside the content, the word of creating is added - an instruction only, never a question
     * ("Was hab ich alles als Erinnerung gestellt" asks after what exists).
     *
     * **Asking whether something was written is searching.** "Hab ich mir irgendwo was zu Pizza
     * notiert", "Where did I write down the measurements": a verb of writing in the past, in a
     * question - the thing exists, and the person is looking for it. The verb becomes the word of
     * searching.
     */
    private fun named(
        words: AssistantWords,
        allTokens: List<String>,
        query: String,
        index: AssistantIndex,
        available: List<AssistantSkillEntry>
    ): AssistantWords {
        val (create, search) = NAMING_WORDS[index.language] ?: return words
        val question = asksQuestion(query, index.language) || asksYesOrNo(query, index.language) ||
                PAST_AUXILIARY in allTokens
        if (question) {
            val written = WRITTEN[index.language].orEmpty()
            // "Wie viele Notizen sind gespeichert" counts what was written; it looks for nothing.
            val past = (index.language != "en" || PAST_AUXILIARY in allTokens) && allTokens.none { it in HOW_MANY }
            // In English the verb is the word after "did I" - "note" is also the thing noted.
            val verb = allTokens.indexOf(PAST_AUXILIARY).takeIf { it >= 0 }?.let { allTokens.getOrNull(it + 2) }
            fun isWritten(token: String) = token in written && (verb == null || token == verb)
            if (!past || words.none(::isWritten)) return words
            return AssistantWords(words.map { if (isWritten(it)) search else it }, words.spoken, words.exact, words.dated)
        }
        val doors = available.filter { it.skill.ability == AssistantAbility.OPEN }
        fun isSubject(token: String?) = token != null &&
                doors.any { hasStrongKeyword(it, listOf(token), index.stopWords) }
        val markers = NAMING_MARKERS[index.language].orEmpty()
        val marked = allTokens.indices.any { at ->
            allTokens[at] in markers &&
                    isSubject(allTokens.getOrNull(at + 1)?.takeUnless { it in NAMING_ARTICLES } ?: allTokens.getOrNull(at + 2))
        }
        val creating = AssistantVocabulary.groups(index.language)[AssistantWordGroup.CREATE].orEmpty()
            .map(::tokenize)
            // "leg an" is read as "anleg": the particle is glued back in front (see [words]).
            .flatMap { if (it.size == 2) listOf(it[1] + it[0]) else it.takeIf { one -> one.size == 1 }.orEmpty() }
            .toSet()
        if (words.none { it in creating } && create !in words) {
            about(words, allTokens, doors, available, index, search)?.let { return it }
        }
        val head = query.substringBefore(':', "").takeIf { query.contains(':') }
            ?.let(::tokenize)?.takeIf { it.size <= MAX_NAMING_HEAD }
        // A title may also be the thing an action makes - "Spotkanie: księgowa czwartego".
        val titled = head != null && query.substringAfter(':').isNotBlank() && head.any { token ->
            isSubject(token) || available.any { hasStrongKeyword(it, listOf(token), index.stopWords) }
        }
        // **And after the colon is the title, not the request.** "Notiere: Reifen wechseln" made a
        // trip because "Reifen" is one letter from "Reisen" - the words after the colon are what
        // is to be written, and they choose nothing.
        val named = if (titled) {
            val tail = tokenize(query.substringAfter(':')).toSet() - head.orEmpty().toSet()
            AssistantWords(words.filterNot { it in tail }, words.spoken, words.exact, words.dated)
        } else {
            words
        }
        return if ((marked || titled) && create !in named) {
            AssistantWords(named + create, named.spoken, named.exact, named.dated)
        } else {
            named
        }
    }

    /**
     * "Notizen mit Kochen", "Welche Notizen habe ich zum Thema Reisen", "notes about cooking",
     * "notes mentioning travel": the subject of a door, then what the things are about. Showing
     * all of them is not what was asked - looking through them is. Only where the door's subject
     * has a capability that searches; a calendar with no search keeps "Termine mit Anna".
     */
    private fun about(
        words: AssistantWords,
        allTokens: List<String>,
        doors: List<AssistantSkillEntry>,
        available: List<AssistantSkillEntry>,
        index: AssistantIndex,
        search: String
    ): AssistantWords? {
        val topics = TOPIC_MARKERS[index.language] ?: return null
        // One word may stand between: "Które notatki są o podróży", "v poznámkách něco o pračce".
        fun subjectBefore(at: Int): String? = allTokens.getOrNull(at - 1)?.let { before ->
            if (before in TOPIC_BRIDGES) allTokens.getOrNull(at - 2) else before
        }?.takeIf { token -> doors.any { hasStrongKeyword(it, listOf(token), index.stopWords) } }
        val at = allTokens.indices.firstOrNull { at ->
            allTokens[at] in topics && allTokens.getOrNull(at + 1) != null && subjectBefore(at) != null
        } ?: return null
        val subject = subjectBefore(at) ?: return null
        // A subject and its marker written as a keyword of their own say what the app means by
        // the pair - and that is not looking through the things.
        val pair = listOf(subject, allTokens[at])
        if (available.any { entry -> entry.keywords.any { tokenize(it) == pair } }) return null
        val door = doors.first { hasStrongKeyword(it, listOf(subject), index.stopWords) }
        val searches = available.any { entry ->
            entry.skill.ability != AssistantAbility.OPEN && entry.skill.module == door.skill.module &&
                    entry.keywords.any { search in tokenize(it) }
        }
        return if (searches && search !in words) AssistantWords(words + search, words.spoken, words.exact, words.dated) else null
    }

    /** What follows a subject when it says what the things are about. */
    private val TOPIC_MARKERS = mapOf(
        "de" to setOf("mit", "ueber", "zum", "zur", "zu", "von", "wegen"),
        "en" to setOf("about", "on", "mentioning", "with", "containing", "regarding"),
        "pl" to setOf("o", "z", "ze", "na"),
        "cs" to setOf("o", "s", "se", "k")
    )

    /** The words that may stand between the subject and its topic. */
    private val TOPIC_BRIDGES = setOf(
        "sind", "ist", "was", "etwas", "are", "is", "anything", "something",
        "sa", "jest", "cos", "jsou", "je", "neco"
    )

    /** The word of creating and the word of searching each language's rules above add. */
    private val NAMING_WORDS = mapOf(
        "de" to ("erstellen" to "suchen"),
        "en" to ("create" to "search"),
        "pl" to ("utworz" to "szukaj"),
        "cs" to ("vytvor" to "hledej")
    )

    /** "als Aufgabe", "as a task", "in a note", "jako zadanie", "jako úkol". */
    private val NAMING_MARKERS = mapOf(
        "de" to setOf("als"),
        "en" to setOf("as", "in"),
        "pl" to setOf("jako"),
        "cs" to setOf("jako")
    )

    private val NAMING_ARTICLES = setOf("a", "an", "the", "ein", "eine", "einen", "einer", "einem", "die", "der", "den", "das")

    /** The words in front of a colon that may still be a title - "Neues To-do: ...". */
    private const val MAX_NAMING_HEAD = 6

    /** The words a question after a number is asked with. */
    private val HOW_MANY = setOf("viele", "wieviele", "wievielen", "many", "ile", "kolik")

    /** The English question about the past is asked with "did". */
    private const val PAST_AUXILIARY = "did"

    /** Verbs of writing as a question about the past uses them. */
    private val WRITTEN = mapOf(
        "de" to setOf("notiert", "aufgeschrieben", "geschrieben", "gespeichert", "festgehalten", "eingetragen", "aufgenommen"),
        "en" to setOf("write", "note", "jot", "save", "put", "record"),
        "pl" to setOf("zapisalem", "zapisalam", "zanotowalem", "zanotowalam", "zapisal", "zapisala"),
        "cs" to setOf("zapsal", "zapsala", "poznamenal", "poznamenala", "ulozil", "ulozila")
    )

    /** The words with the words of the input's dates marked - see [AssistantWords.dated]. */
    private fun dated(words: AssistantWords, query: String, today: LocalDate, language: String): AssistantWords =
        // Only in an instruction. "Habe ich für nächste Woche schon Urlaub beantragt" asks after
        // the next leave, and its "nächste" is the very word of that question.
        if (asksQuestion(query, language) || asksYesOrNo(query, language)) words
        else AssistantPeriods.words(query, today)
            .filter { AssistantPeriods.words(it, today).isEmpty() }
            .toSet().takeIf { it.isNotEmpty() }
            ?.let { AssistantWords(words, words.spoken, words.exact, it) }
            ?: words

    /** The reflexive pronouns that stand between "where" and its verb. */
    private val REFLEXIVE = setOf("se", "sie", "sich")

    /** "Is there a ...": the question, the article of one thing, and the word of searching. */
    private val EXISTS = mapOf(
        "de" to Triple(listOf("gibt", "es"), setOf("ein", "eine", "einen"), "suchen"),
        "en" to Triple(listOf("is", "there"), setOf("a", "an"), "search")
    )

    /** What a refusal of forgetting asks for, in each language: the verb of reminding. */
    private val REMIND = mapOf(
        "de" to "erinnere",
        "en" to "remind",
        "pl" to "przypomnij",
        "cs" to "pripomen"
    )

    private val WHERE_ONE = mapOf(
        // "Wo liegt", "wo befindet sich": the place of one thing, asked another way.
        "de" to Triple("wo", setOf("ist", "liegt", "befindet"), "suchen"),
        "en" to Triple("where", setOf("is", "s"), "search"),
        "pl" to Triple("gdzie", setOf("jest", "lezy", "znajduje"), "szukaj"),
        "cs" to Triple("kde", setOf("je", "lezi", "nachazi"), "hledej")
    )

    /**
     * The words before an infinitive that carries the content of the request - `null` when there
     * is none.
     *
     * "Remind me **to** call the bank", "Przypomnij mi, **żeby** zadzwonić", "Připomeň mi, **abych**
     * zavolal". The marker has to have something before it and a word after it that says
     * something: "to my list" and "to 5 pm" are a place and a time, not a clause. German wedges
     * its "zu" into the verb; its clause starts at "daran" or "dass".
     */
    private fun asksMeaning(allTokens: List<String>): Boolean {
        if (allTokens.any { it in MEANING_WORDS }) return true
        val shape = DEFINITIONS.firstOrNull { allTokens.size > it.size && allTokens.take(it.size) == it }
            ?: return false
        val next = allTokens[shape.size]
        // Polish and Czech have no articles: any word but "my" makes it a general question.
        return next in ARTICLES || (shape.first() in ARTICLELESS && next !in OWN)
    }

    private val ARTICLELESS = setOf("co", "czym")

    /** "Was ist das E-Lab", "What is the ...", "Co to jest", "Co je" - a question for a definition. */
    private val DEFINITIONS = listOf(
        listOf("was", "ist"), listOf("was", "sind"), listOf("what", "is"), listOf("what", "s"),
        listOf("what", "are"), listOf("co", "to"), listOf("co", "je"), listOf("czym", "jest")
    )

    /** What has to follow the shape for it to ask about a thing in general, not about "mein ...". */
    private val ARTICLES = setOf(
        "das", "der", "die", "ein", "eine", "the", "a", "an", "jest", "je", "to"
    )

    /**
     * Whether the question asks for a way: "Wie gebe ich Feedback", "How do I ...", "Jak ...".
     * Not "wie viele", "wie lange", "wie ist" - those ask for a figure or a state.
     */
    private fun asksHow(allTokens: List<String>): Boolean =
        allTokens.firstOrNull() in HOW && allTokens.getOrNull(1) !in NOT_A_WAY

    private val HOW = setOf("wie", "how", "jak")

    private val NOT_A_WAY = setOf(
        "viel", "viele", "lange", "oft", "spaet", "alt", "weit", "ist", "sind", "steht", "stehen",
        "much", "many", "long", "often", "late", "old", "far", "is", "are",
        "dlugo", "czesto", "jest", "dlouho", "casto", "je", "moc", null
    )

    /** "Where", in the four languages. */
    private val WHERE = setOf("wo", "where", "gdzie", "kde")

    /**
     * The words a person names their own things with. A question about **my** reports asks after
     * data, and knowledge answers about the app; the question bonus is not for it (see read).
     */
    private val OWN = setOf(
        "mein", "meine", "meinen", "meinem", "meiner", "meines", "my", "mine",
        "moj", "moja", "moje", "moich", "moim", "mojego"
    )

    /** What stands beside a noun and adds nothing to it. */
    private val BESIDE_A_NOUN = OWN + setOf(
        "alle", "alles", "saemtliche", "die", "der", "das", "unsere", "bitte",
        "all", "the", "our", "please", "wszystkie", "wszystkich", "nasze", "prosze",
        "vsechny", "vsechna", "vsech", "nase", "prosim"
    )

    /** "What does it mean", in the four languages. */
    private val MEANING_WORDS = setOf(
        "bedeutet", "bedeuten", "bedeutung", "meaning", "mean", "means", "oznacza", "znaczy", "znamena"
    )

    private fun mainClause(allTokens: List<String>, language: String): List<String>? {
        val markers = CLAUSE_MARKERS[language] ?: return null
        val at = allTokens.indexOfFirst { it in markers }
        if (at <= 0 || at == allTokens.lastIndex) return null

        val next = allTokens[at + 1]
        if (next.any(Char::isDigit) || next in CLAUSE_NOT_A_VERB) return null

        return allTokens.take(at)
    }

    private val CLAUSE_MARKERS = mapOf(
        // German has no word that is only a "to": "Erinnere mich **daran**, die Mama anzurufen",
        // "Schreib auf, **dass** ich Milch brauche". What follows them is what to be reminded of
        // or what to write down - the call in it is content, not a second request.
        "de" to setOf("daran", "dass"),
        "en" to setOf("to"),
        "pl" to setOf("zeby", "abym", "abys", "aby"),
        "cs" to setOf("abych", "abys", "aby")
    )

    /** What follows "to" when it is a place or a person rather than a verb. */
    private val CLAUSE_NOT_A_VERB = setOf(
        "my", "the", "a", "an", "your", "our", "this", "that", "me", "him", "her", "them", "us"
    )

    /**
     * Whether the input is a question of knowledge rather than an instruction.
     *
     * Asked of the **raw** words and not of the filtered ones: "wie" and "was" are stop words
     * themselves - on their own they say nothing about the topic, but a great deal about this
     * being a question. Public because the semantic layer reads the same signal, and two readings
     * of "is this a question" would drift apart on the first word added to either.
     */
    /**
     * Whether a sentence is a yes-or-no question - "Habe ich ... beantragt", "Do I have ...".
     *
     * It carries no question word, only its order: an auxiliary verb first, a pronoun after it.
     * Read only where a question has to be told from an instruction without a question mark.
     */
    internal fun asksYesOrNo(query: String, language: String): Boolean {
        val (verbs, pronouns) = YES_NO[language] ?: return false
        val words = tokenize(query)
        return words.size > 2 && words[0] in verbs && words[1] in pronouns
    }

    private val YES_NO = mapOf(
        "de" to (setOf("habe", "hab", "hast", "hat", "haben", "bin", "bist", "ist", "sind", "gibt", "kann", "muss", "wird", "war")
                to setOf("ich", "du", "es", "er", "sie", "wir", "man", "ihr")),
        "en" to (setOf("do", "does", "did", "have", "has", "am", "is", "are", "was", "can", "will")
                to setOf("i", "you", "there", "we", "it", "he", "she", "they"))
    )

    fun asksQuestion(query: String, language: String = "de"): Boolean =
        tokenize(query).any { isQuestionWord(it, language) } || query.trimEnd().endsWith(QUESTION_MARK)

    /**
     * Whether this word of the input is one of the words a question is asked with.
     *
     * The German words count in every language, as they always have; the index's own language adds
     * its words. Per language, because the slack would let a short word of one language claim a
     * word of another - the Polish "co" would take the English "copy".
     */
    private fun isQuestionWord(token: String, language: String): Boolean =
        token !in NO_QUESTION_WORDS[language].orEmpty() &&
            (QUESTION_WORDS + QUESTION_WORDS_BY_LANGUAGE[language].orEmpty()).any { word ->
                token == word || word.length >= LONG_QUESTION_WORD && token.startsWith(word) &&
                    token.length <= word.length + QUESTION_WORD_SLACK
            }

    /**
     * Whether a sentence is nothing but a greeting - "Hallo", "Servus", "Guten Morgen".
     *
     * Every word has to be a greeting word or a filler: "Hallo, wie viel Urlaub habe ich noch?"
     * carries a question and goes the normal way. A plain "Hallo" was answered with "Das habe ich
     * nicht verstanden".
     */
    fun isGreeting(text: String, index: AssistantIndex): Boolean =
        smallTalk(text, index) == AssistantSmallTalk.GREETING

    /**
     * Whether a sentence is nothing but a greeting, a goodbye or a thank-you - and which.
     *
     * Every word has to belong to one of the three lists or be a filler, so "Danke, und wie viel
     * Urlaub habe ich?" goes the normal way. Where a sentence mixes them the thanks wins over the
     * goodbye and the goodbye over the hello: "Danke, tschüss" is a thank-you that ends the talk,
     * "Hallo und gute Nacht" a goodbye.
     */
    fun smallTalk(text: String, index: AssistantIndex): AssistantSmallTalk? {
        val words = tokenize(text)
        // "Ich hab mal eine Frage", "Can I ask you something": they want to be told to go on.
        if (HAS_QUESTION.any { it.matches(words.joinToString(SPACE)) } && index.skills.none { entry -> entry.keywords.any { it in ASKING_ONE } }) {
            return AssistantSmallTalk.GREETING
        }
        val social = index.greetingWords + index.farewellWords + index.thanksWords
        if (words.isEmpty() || !words.all { it in social || it in index.stopWords } || index.isItsOwn(text)) return null

        return when {
            words.any { it in index.thanksWords } -> AssistantSmallTalk.THANKS
            words.any { it in index.farewellWords } -> AssistantSmallTalk.FAREWELL
            words.any { it in index.greetingWords } -> AssistantSmallTalk.GREETING
            else -> null
        }
    }

    private val HAS_QUESTION = listOf(
        "(?:(?:hey|hallo|du|sag mal) )?(?:ich )?(?:(?:hab|habe|haette|haett) )?(?:ich )?(?:(?:mal|da|noch|kurz) )*(?:eine|ne) (?:(?:kurze|kleine|schnelle) )?frage(?: an dich)?",
        "(?:kann|darf|koennte|duerfte) ich dich (?:(?:mal|kurz) )*(?:was|etwas) fragen",
        "(?:hey )?(?:i (?:have|ve got|ve|got) )?(?:just )?(?:(?:a|one) )?(?:(?:quick|small|little) )?question(?: for you)?",
        "(?:can|could|may) i ask (?:you )?(?:something|a question)",
        "(?:hej )?(?:mam )?(?:(?:jedno|szybkie|krotkie|male) )?pytanie(?: do ciebie)?", "(?:(?:czy )?(?:moge|moglbym|moglabym) )(?:cie )?o cos (?:spytac|zapytac)",
        "(?:hej )?(?:mam )?(?:(?:jednu|jeden|rychlou|rychly|malou|maly) )?(?:otazku|otazka|dotaz)(?: na tebe)?", "(?:muzu|mohu|mohl bych|mohla bych) se (?:te )?(?:na neco )?zeptat"
    ).map(::Regex)
    private val ASKING_ONE = setOf("frage", "eine frage", "frage stellen", "question", "ask a question", "pytanie", "otazka", "dotaz")

    /**
     * Splits a text into comparable words.
     *
     * A word that is two words written together is split back into them, in the input and in the
     * keywords alike: "Wieviele Notizen" is "wie viele Notizen", and a catalogue that wrote the
     * question the official way must not lose the person who wrote it the common way.
     */
    fun tokenize(text: String): List<String> =
        normalize(text).split(SPACE).filter { it.isNotBlank() }
            .flatMap { CLOSED_UP[it] ?: listOf(it) }
            .fold(mutableListOf<String>()) { words, word ->
                // "don't" loses its apostrophe to the normaliser and comes apart into "don" and
                // "t" - and with it the one word that says "not". Put back together, "dont" is
                // the negation the language's list has always held.
                val last = words.lastOrNull()
                if (word == CONTRACTED_NOT && last != null && last.endsWith('n')) {
                    words[words.lastIndex] = last + word
                } else {
                    words += word
                }
                words
            }

    /** What is left of an English "n't" behind its apostrophe. */
    private const val CONTRACTED_NOT = "t"

    /** Two words written as one, and the two they are. */
    private val CLOSED_UP = mapOf(
        "wieviel" to listOf("wie", "viel"),
        "wieviele" to listOf("wie", "viele"),
        "wievielen" to listOf("wie", "vielen"),
        "wielange" to listOf("wie", "lange"),
        "wieoft" to listOf("wie", "oft"),
        "cannot" to listOf("can", "not")
    )

    /**
     * Normalises a text for matching.
     *
     * Umlauts are spelled out, because nobody on a building site switches the keyboard to type
     * "Fuehrerschein" with a U-umlaut - "fuehrerschein" and "fuhrerschein" should both match.
     */
    fun normalize(text: String): String = if (text.length > MOST_REMEMBERED) spelled(text) else spellings[text]

    // Lazy, like [MARKS_REGEX]: a word may be normalised before this line is reached.
    private val spellings by lazy { AssistantMemo(MOST_TEXTS, ::spelled) }
    private const val MOST_TEXTS = 2_048

    /** A longer text is an answer of the help and not worth the room. */
    private const val MOST_REMEMBERED = 80

    /** How many words are kept with what was worked out about them - more than a catalogue has. */
    private const val MOST_WORDS = 8_192

    private fun spelled(text: String): String = buildString {
        text.lowercase().forEach { character ->
            when (character) {
                'ä' -> append("ae")
                'ö' -> append("oe")
                'ü' -> append("ue")
                'ß' -> append("ss")
                // The Polish l with a stroke is no letter with an accent and does not decompose.
                'ł' -> append('l')
                else -> if (character.isLetterOrDigit()) append(withoutAccent(character)) else append(
                    SPACE
                )
            }
        }
    }.trim()

    /**
     * A letter without its accent - "ý" is "y", "č" is "c", "ę" is "e".
     *
     * Czech and Polish are typed on telephones without them as often as with them, and the help
     * texts carry them: "Kde je moje vyplatni paska" found nothing, while "výplatní páska" stood in
     * the heading of the answer. German keeps its umlauts spelled out above, as it always has.
     */
    private fun withoutAccent(character: Char): String =
        if (character.code < ASCII_LIMIT) {
            character.toString()
        } else {
            Normalizer.normalize(character.toString(), Normalizer.Form.NFD).replace(MARKS_REGEX, "")
        }

    private const val ASCII_LIMIT = 128

    // Lazy: the object's own initialisers may normalise a word before this line is reached.
    private val MARKS_REGEX by lazy { Regex("""\p{M}+""") }

    /**
     * The endings German puts on a word without making it another word.
     *
     * At most two letters, and a closed list - that is the whole safeguard. Anything longer is a
     * second morpheme and stays with the length rule (see [isEnding]).
     */
    private val ENDINGS = setOf("e", "n", "s", "en", "er", "es", "em", "ne", "te", "st", "et")

    /**
     * The endings a German verb takes, longest first - see [stem].
     *
     * "ung" is in there because German turns a verb into a noun with it, and the catalogue is
     * written in nouns while people speak in verbs: "Auswertung" against "auswerten", "Meldung"
     * against "melden", "Unterweisung" against "unterweisen", "Abrechnung" against "abrechnen".
     * Neither word begins the other, so nothing that compares beginnings ever put them together -
     * and every one of those pairs is a capability of this app against the sentence somebody uses
     * to ask for it.
     */
    private val STEM_ENDINGS = listOf("ung", "en", "st", "et", "te", "t", "e", "n")

    /**
     * Polish and Czech case endings, as [tokenize] spells them (diacritics folded), longest first
     * - see [slavicStem].
     */
    private val SLAVIC_ENDINGS = listOf(
        "owac", "ach", "ami", "ich", "ych", "ymi", "ego", "emu", "iec", "out", "ow", "om", "ej",
        "ie", "em", "ou", "um", "ac", "at", "it", "ij", "uj", "a", "u", "y", "i", "e", "o"
    )

    /** The shortest stem [slavicStem] leaves. */
    private const val MIN_SLAVIC_STEM = 5

    /**
     * The fronts German verbs walk off with.
     *
     * Every one of them is a stop word too, and that is the point: on its own it carries no
     * subject and the matcher is right to drop it. Back in front of the verb it came from it
     * carries the whole meaning - "machen" is anything, "mitmachen" is one thing.
     */
    private val PARTICLES = setOf(
        "an", "auf", "aus", "ein", "nach", "mit", "ab", "vor", "bei", "zu", "um", "durch",
        "ueber", "unter", "weg", "her", "hin", "los", "fest", "frei", "zurueck", "zusammen"
    )

    /** How short a word may be and still be glued back onto a particle. */
    private const val MIN_STEM_LENGTH = 3

    /** What an infinitive wedges in behind the particle. */
    private const val ZU = "zu"

    private const val SPACE = " "
    private const val QUESTION_MARK = "?"
}