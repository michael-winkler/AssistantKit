package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What the assistant is still waiting on.
 *
 * **Why so little.** The concept asks for a context that carries the pending intent, the values
 * already collected and the ones still missing. Two of those three already exist and are better
 * kept where they are: an operation (`AssistantFlow`) holds its own values and knows which question
 * comes next, because only it knows what its backend needs. A second copy in here would be a second
 * truth about the same booking.
 *
 * One missing case is that the assistant asked **which** of several readings
 * was meant, and the answer to that question is a sentence that means nothing on its own. "Doch",
 * "den Antrag", "beantragen": each of them is noise to the matcher and unmistakable to a reader who
 * knows what was just asked. The pending choices and their request stay here.
 *
 * A parameter-only request may also wait briefly for its subject. The original value is kept in
 * [unresolved] and joined to the next named skill only after the full sentence is checked again.
 *
 * The ordinary case is what the last answer was
 * **about**. "Wie viele Stunden habe ich diese Woche gearbeitet?" - "Und letzte Woche?" is two
 * sentences and one question, and the second of them says nothing at all on its own. What makes it
 * safe is that it is consulted **only** where the matcher placed nothing (see
 * [AssistantContextResolver]): a follow-up can never take a sentence that means something.
 *
 * @property query the sentence the question came from - it still holds the date, the time and the
 * cost unit the user already said, and the operation reads them again once the reading is settled.
 * @property pending the readings that were offered, best first.
 * @property doubt why the question was asked.
 * @property topic what the last answer was about - the subject a follow-up inherits.
 * @property unresolved a parameter-only request awaiting its subject.
 * @property asking whether the last answer was [topic] asking for a value it still lacks - "which
 * period?" (see [AssistantJobResult.asks]). The reply that brings one goes back to [topic].
 */
data class AssistantContext(
    val query: String = "",
    val pending: List<AssistantSkill> = emptyList(),
    val doubt: AssistantDoubt? = null,
    val topic: AssistantSkill? = null,
    val unresolved: String = "",
    val asking: Boolean = false
) {

    /** Whether an answer to a question of the assistant's own is expected. */
    val isWaiting: Boolean
        get() = pending.isNotEmpty()

    /** Whether the assistant asked which subject a parameter belongs to. */
    val isRepairing: Boolean
        get() = unresolved.isNotBlank()

    /**
     * The same conversation, now about [skill].
     *
     * Every answer sets it, so a follow-up always refers to the **last** thing that happened and
     * never to something three turns back that the user has long forgotten.
     */
    fun about(skill: AssistantSkill, said: String): AssistantContext =
        AssistantContext(query = said, topic = skill)

    /**
     * The same conversation, with [topic] waiting for the value it just asked for.
     *
     * Lasts one turn: whatever the next answer is about sets a new context through [about].
     */
    fun asked(): AssistantContext = copy(asking = topic != null)

    /** Nothing pending any more - after an answer, and on every change of subject. */
    fun cleared(): AssistantContext = AssistantContext(topic = topic, query = query)

    /** Nothing at all - a new conversation. */
    fun forgotten(): AssistantContext = AssistantContext()
}

/**
 * Reads an answer to the assistant's own question.
 *
 * **Two questions, asked at two different moments.**
 *
 * [followUp] runs **before** the matcher and answers one shape of input: a sentence that names no
 * subject and no action at all - "Und letzte Woche?", "Und am Montag" - and can therefore not be
 * about a capability in the first place. Whatever such a sentence scores is a coincidence: "woche"
 * stands inside the week view's keywords, so the matcher confidently answered a question about the
 * week view that nobody asked. It has to go first for exactly that reason.
 *
 * [answer] runs **after** the matcher and only on what the matcher placed nowhere. A reply to a
 * question of the assistant's own is an ordinary word - "Resturlaub", "doch" - and an ordinary word
 * that reaches a capability on its own merits should reach it.
 *
 * Between them the rule is the same: neither may take a sentence that means something. The first
 * looks at the **shape** of the input and the second at what the matcher made of it.
 */
object AssistantContextResolver {

    /** Ask for a subject only when the earlier sentence contained safe values and no other topic. */
    fun needsTopic(
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): Boolean {
        val meaning = AssistantSemantics.read(query, index, today)
        return !meaning.refuses && !meaning.contradicts &&
                meaning.categories.any { it in VALUES } &&
                meaning.categories.none {
                    it == AssistantSemanticCategory.SUBJECT || it.isAction ||
                            it == AssistantSemanticCategory.UNKNOWN ||
                            it == AssistantSemanticCategory.NEGATION
                }
    }

    /** Keep an earlier value only when the user's chosen subject survives a fresh full reading. */
    fun completeTopic(
        context: AssistantContext,
        reply: String,
        skill: AssistantSkill,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        isOffered: (AssistantSkill) -> Boolean = { true }
    ): String? {
        if (!context.isRepairing || !needsTopic(context.unresolved, index, today)) return null
        val combined = context.unresolved + " " + reply
        val result = AssistantEngine.understand(combined, index, today, isOffered)
        return combined.takeIf { (result as? AssistantUnderstanding.Act)?.skill?.id == skill.id }
    }

    /**
     * What an answer to the assistant's own question means - or `null` when it means something new.
     *
     * Asked only about inputs the matcher placed nowhere (see the class comment).
     *
     * @param context what the assistant is waiting on.
     * @param query the reply, raw.
     * @param index the lookup index.
     * @param today the day relative dates are counted from.
     */
    fun answer(
        context: AssistantContext,
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): AssistantUnderstanding? {
        if (query.isBlank() || !context.isWaiting) return null

        // A refusal ends the question: nothing was meant, and nothing happens.
        if (AssistantReferences.cancels(query)) return AssistantUnderstanding.Unclear(emptyList())

        AssistantReferences.position(query, context.pending.size)?.let {
            return chosen(context.pending[it])
        }

        // **The named one wins.** "Den Antrag", "beantragen", "der Urlaubsantrag" - the answer is
        // scored against the readings that were offered and against nothing else, so a word that
        // would be far too weak to choose a capability out of thirty is plenty to choose one out
        // of three.
        val ranked = AssistantEngine
            .rank(query, index) { skill -> context.pending.any { it.id == skill.id } }
        val named = ranked.firstOrNull()?.takeIf { winner ->
            ranked.drop(1).none { it.points == winner.points }
        }

        if (named != null) return chosen(named.skill)

        // The regular matcher deliberately keeps authored examples out of its rule score: an
        // example is a useful observation, not a keyword that should take unrelated sentences.
        // Inside an already displayed choice, though, the candidate set is closed. The local model
        // can safely use its two-or-more-word evidence to map a natural reply back to one of those
        // candidates. It still cannot introduce a capability that was not offered.
        val pendingIds = context.pending.map { it.id }.toSet()
        val learned = index.intentModel.predict(query)
            .map { it.skill }
            .singleOrNull { it.id in pendingIds }
        if (learned != null) return chosen(learned)

        // "Doch" after a refusal, "ja" after a question with a single reading behind it: the
        // agreement can only mean the one thing that was offered. With several it cannot, and the
        // question stands.
        if (AssistantReferences.confirms(query)) {
            return context.pending.singleOrNull()?.let(::chosen)
        }

        // A bare date is an answer too - "Morgen." to a question about a period. Only when the
        // input reaches **nothing** on its own, though: "Stempel mich morgen ein" names a day as
        // well and is a new sentence, not an answer to the old one.
        val namesNothing = AssistantEngine.rank(query, index).isEmpty()

        return if (namesNothing && AssistantDates.days(query, today).isNotEmpty()) {
            context.pending.singleOrNull()?.let {
                AssistantUnderstanding.Act(it, confidence = if (it.writes) INHERITED else CHOSEN)
            }
        } else {
            null
        }
    }

    /**
     * The value an action asked for - or `null` when the reply is something else.
     *
     * **The case.** "Urlaubsrechner" - "Sag mir den Zeitraum" - "vom 21.12. bis 31.12.". The reply
     * is exactly what was asked for, and [followUp] still turns it down: "bis" is a word of the
     * catalogue and "vom" one it has never heard, so the shape looks like a new sentence, and the
     * matcher, left alone with it, asked which capability was meant.
     *
     * **Looser than [followUp], and only here.** The assistant has just asked for one value, so a
     * reply that brings one (a date, a period, a number) and names no action is that value. A word
     * of the catalogue does not stop it, and neither do the words that join the two ends of a span.
     * What still does: a refusal, a negation, an action ("Stempel mich morgen ein"), a word nobody
     * knows ("Wie ist das Wetter morgen") and a reply the matcher on its own reads as a clear
     * request for something else ("Arbeitszeit vom 01.09. bis 05.09.").
     *
     * Writing is asked about, exactly as in [followUp].
     */
    fun supplied(
        context: AssistantContext,
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): AssistantUnderstanding.Act? {
        val topic = context.topic ?: return null
        if (!context.asking || context.isWaiting || query.isBlank()) return null

        val meaning = AssistantSemantics.read(query, index, today)
        if (meaning.refuses || meaning.contradicts || meaning.categories.any {
                it == AssistantSemanticCategory.NEGATION || it.isAction
            }
        ) return null

        val brings = meaning.categories.any { it in VALUES } ||
                AssistantPeriods.words(query, today).isNotEmpty()
        if (!brings) return null

        val unknown = meaning.tokens.any { token ->
            token.category == AssistantSemanticCategory.UNKNOWN &&
                    token.rawValue !in JOINS && token.rawValue !in AssistantDates.CONNECTORS
        }
        if (unknown) return null

        val own = AssistantEngine.understand(query, index, today) as? AssistantUnderstanding.Act
        if (own != null && own.skill.id != topic.id && own.confidence >= AssistantPolicy.SURE) {
            return null
        }

        return AssistantUnderstanding.Act(
            skill = topic,
            confidence = if (topic.writes) INHERITED else CHOSEN
        )
    }

    /**
     * The same subject once more, with what the follow-up changed about it.
     *
     * **The case.** "Wie viele Stunden habe ich diese Woche gearbeitet?" - "Und letzte Woche?" The
     * second sentence names no capability, carries no verb and is perfectly clear to anybody who
     * heard the first. Without this it reached a help text about the week view, which is the kind
     * of answer that makes people stop asking twice.
     *
     * **Two conditions, and both are needed.**
     *
     * 1. The follow-up brings a new date, period or number. A joining word on its own cannot
     *    authorize another operation; replaying a visible answer belongs to AssistantReplyResolver.
     *    A word that names **when** counts as such a parameter even where the entity readers build
     *    no value out of it: "Und im September" is a period to [AssistantPeriods.words] and to
     *    [followUpQuery], which replaces the date with it - and it would be a strange rule that let
     *    the follow-up change a parameter it refuses to recognize as one.
     * 2. It contains **nothing the assistant does not know**. "Wie ist das Wetter morgen" carries a
     *    date too, and inheriting the working times for it would be a confident wrong answer. Every
     *    word has to be a stop word, a value, a word of the catalogue or one of the joining words -
     *    then the sentence really is only the old question with a new parameter in it.
     *
     * **What is passed on.** [followUpQuery] replaces date and target-duration parameters while
     * preserving independent values. The host never receives two conflicting periods.
     *
     * **Writing is asked about.** A repeated read costs nothing; a repeated write would file a
     * second leave request off a sentence the user never finished. So it comes back with a
     * confidence below [AssistantPolicy.SURE], which is what makes the conversation ask first.
     */
    fun followUp(
        context: AssistantContext,
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): AssistantUnderstanding.Act? {
        val topic = context.topic ?: return null
        if (query.isBlank() || context.isWaiting) return null

        val effective = AssistantReferences.correction(query) ?: query
        val meaning = AssistantSemantics.read(effective, index, today)
        if (meaning.refuses || meaning.contradicts || meaning.categories.contains(
                AssistantSemanticCategory.NEGATION
            )
        ) return null
        val content = if (AssistantDurations.target(effective) != null) {
            AssistantSemantics.read(AssistantDurations.withoutTarget(effective), index, today)
        } else meaning

        // **It names nothing of its own.** No subject, no action - then there is nothing in the
        // sentence that could be about a capability, and whatever it scores against one is a word
        // the date happened to share with it. This is the condition that lets the rule run before
        // the matcher rather than after it.
        // A span word is no subject even where some keyword happens to contain it: "bis" stands in
        // a catalogue phrase, and "Und vom 1.9. bis 10.9.?" was read as naming something.
        val namesSomething = content.tokens.any { token ->
            (token.category == AssistantSemanticCategory.SUBJECT &&
                    token.rawValue !in AssistantDates.CONNECTORS) || token.category.isAction
        }
        if (namesSomething) return null

        val brings = meaning.categories.any { it in VALUES } ||
                AssistantPeriods.words(effective, today).isNotEmpty()

        if (!brings) return null

        // "Und vom 1.9. bis 10.9.?" - the words that join the two ends of a span are part of the
        // value, exactly as in [supplied]; without them the leave calculator asked which leave
        // calculator was meant.
        val unknown = content.tokens.any { token ->
            token.category == AssistantSemanticCategory.UNKNOWN &&
                    token.rawValue !in JOINS && token.rawValue !in AssistantDates.CONNECTORS
        }
        if (unknown) return null

        return AssistantUnderstanding.Act(
            skill = topic,
            confidence = if (topic.writes) INHERITED else CHOSEN
        )
    }

    /**
     * What a short follow-up means once the matcher has read it - or `null` to keep its reading.
     *
     * [followUp] covers the sentence that changes a **value**. These are the three other ways
     * people go on talking about the same thing, each found by asking the phone:
     *
     * 1. **Next one.** "Wann ist der nächste Feiertag?" - "Und danach?" A topic that lists things in
     *    order ([AssistantSkill.continues]) is asked again, one step further on.
     * 2. **Same question, other subject.** "Wann läuft meine Vorsorge ab?" - "Und die
     *    Unterweisungen?" The second sentence opens the instructions on its own; after a due date
     *    it asks for theirs. Only where the answer declared it reads that subject
     *    ([AssistantSkill.refinedBy]), and only without a verb - "Öffne die Unterweisungen" opens.
     * 3. **Same subject, other action.** "Zeig meine Spesen" - "Und eine neue anlegen". The verb
     *    has no noun, and on its own the sentence reached the news through the word "neue". Read
     *    with the subject of the topic's module it reaches the expense form; kept only when it then
     *    lands in that module and the sentence holds no word the assistant does not know.
     * 4. **Same subject, said no way the rules know.** "Zeig mir meine Fotos" - "nur das letzte": all
     *    that is known about the sentence, weighed as if it had named what the talk is about.
     *
     * Nothing here overrides a clear new request: rule 3 runs only below [AssistantPolicy.SURE],
     * and an inherited write still comes back below it, so the confirmation asks first.
     *
     * @return the reading and the request the host should run it with.
     */
    fun carried(
        context: AssistantContext,
        query: String,
        result: AssistantUnderstanding,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        isOffered: (AssistantSkill) -> Boolean = { true }
    ): Pair<AssistantUnderstanding.Act, String>? {
        val topic = context.topic ?: return null
        if (query.isBlank() || context.isWaiting || AssistantAims.isRemark(AssistantEngine.tokenize(query))) return null

        val meaning = AssistantSemantics.read(query, index, today)
        if (meaning.refuses || meaning.contradicts ||
            AssistantSemanticCategory.NEGATION in meaning.categories
        ) return null
        val acts = meaning.categories.any { it.isAction }
        val strange = meaning.tokens.any { token ->
            token.category == AssistantSemanticCategory.UNKNOWN &&
                    token.rawValue !in JOINS && !AssistantReferences.isLater(token.rawValue)
        }

        fun inherit(skill: AssistantSkill) = AssistantUnderstanding.Act(
            skill = skill,
            confidence = if (skill.writes) INHERITED else CHOSEN
        )

        // 0. "Und die Unfallmeldungen?" - the question mark made it a question for the help, but a
        // sentence that only joins a noun to the last answer asks for that thing, not about it.
        // Read without the mark; a real question ("Und wie geht das?") stays a question.
        if (result is AssistantUnderstanding.Explain &&
            query.trim().split(WHITESPACE).firstOrNull()
                ?.let { AssistantEngine.normalize(it) } in JOINS
        ) {
            val plain =
                AssistantEngine.understand(query.trim().trimEnd(*MARKS), index, today, isOffered)
            if (plain is AssistantUnderstanding.Act) return plain to query
        }

        // 1. "Und danach?"
        if (topic.continues && !acts && !strange && AssistantReferences.later(query) > 0 &&
            AssistantSemanticCategory.SUBJECT !in meaning.categories
        ) {
            return inherit(topic) to (context.query + " " + query).trim()
        }

        // 2. "Und die Unterweisungen?"
        val named = (result as? AssistantUnderstanding.Act)?.skill
        if (named != null && named.id in topic.refinedBy && !acts) {
            return inherit(topic) to query
        }

        // 3. "Und eine neue anlegen"
        val sure = result is AssistantUnderstanding.Act && result.confidence >= AssistantPolicy.SURE
        if (result is AssistantUnderstanding.Explain) return null
        fun goingOn() = if (isOver(query, index, today)) null else AssistantEngine.goingOn(query, topic, index, today, isOffered)?.let {
            it.copy(confidence = if (it.skill.writes) INHERITED else it.confidence) to
                AssistantMentions.completed(query, context.query, topic, it.skill, index, today)
        }
        // "Who is next" is the next appointment, and after the birthdays the next of these.
        if (sure) return if (named == null || named.writes || inModule(named, topic)) null else goingOn()?.takeUnless { it.first.skill.writes }
        if (strange) return goingOn()
        // **A word with a subject of its own starts a new question.** "Telefonnummer von Anna",
        // then "Zeit": on its own the word is a near miss among the time capabilities, and read
        // together with the topic it became "Mitarbeiterliste Zeit" - the list again (found on a
        // phone). Rule 3 is for a verb without a noun; a reply whose own reading
        // already offers capabilities, none of them in the topic's module, brought its noun along.
        val own = when (result) {
            is AssistantUnderstanding.Unclear -> if (result.nearMiss) result.suggestions else emptyList()
            is AssistantUnderstanding.NeedsClarification -> result.candidates
            else -> emptyList()
        }
        if (own.isNotEmpty() && own.none { inModule(it, topic) }) return goingOn()
        val entries = index.skills
        val subject = (entries.firstOrNull {
            topic.module != null && it.skill.module == topic.module &&
                    it.skill.ability == AssistantAbility.OPEN
        } ?: entries.firstOrNull { it.skill.id == topic.id })?.title ?: return goingOn()
        val rest = query.trim().split(WHITESPACE)
            .dropWhile { AssistantEngine.normalize(it) in JOINS }
            .joinToString(" ")
        if (rest.isBlank()) return goingOn()
        // What was just written down is named itself: "Neue Aufgabe: Fenster putzen" - "ist erledigt".
        val made = AssistantMentions.thing(context.query, topic, index, today)?.replace(":", "")?.takeIf { topic.writes }
        return listOfNotNull(made, subject).firstNotNullOfOrNull { named ->
            val combined = "$named $rest"
            (AssistantEngine.understand(combined, index, today, isOffered) as? AssistantUnderstanding.Act)
                ?.takeIf { inModule(it.skill, topic) && it.confidence >= AssistantPolicy.SURE }
                ?.let { inherit(it.skill) to combined }
        } ?: goingOn()
    }

    /**
     * What a sentence is for that means something only after the last one: "längst gemacht", "fürs Gemüse genauso
     * lang", "lass nur, darum kümmert sich Jonas".
     *
     * It names nothing, and no rule of grammar says what is wanted; whoever heard the sentence before understands it
     * all the same. So does [AssistantKnowledge], which learnt such pairs. Its word counts where [result] is no sure
     * reading of the sentence itself, and what writes on it, begins or ends something is asked about first.
     *
     * **It hears what a sentence is about better than whether it says no.** "Don't delete anything" sounds like
     * deleting and "leave it on" like stopping, so nothing goes that is said to stay. Any other "no" is no refusal:
     * "da kann ich doch nicht" is why an appointment goes, "sag ihr, ich komme nicht" what somebody is to be told, and
     * one in front is said to what was done before.
     *
     * @param said the turn as it was said: of "nein, nicht löschen" there is only the deleting left in [query].
     * @return the reading - or the two or three to choose from - and the request the host is to work with.
     */
    internal fun known(
        context: AssistantContext,
        query: String,
        said: String,
        result: AssistantUnderstanding,
        index: AssistantIndex,
        today: LocalDate,
        isOffered: (AssistantSkill) -> Boolean
    ): Pair<AssistantUnderstanding, String>? {
        val topic = context.topic ?: return null
        if (query.isBlank() || context.isWaiting || result is AssistantUnderstanding.Explain) return null
        if (isRefusal(query, index, today)) return null

        val acquaintance = index.intentModel.acquaintance
        val skills = index.skills.map { it.skill }.distinctBy { it.id }
        val akin = skills.filter { inModule(it, topic) }.map { it.id }.toSet()
        val known = acquaintance.after(query, topic) { it in akin }
        val aim = AssistantAims.of(query, index.language)
        val stays = AssistantAims.isToStay(said, index.language) || AssistantAims.isHeld(said)
        // "Brauch ich doch nicht mehr" puts nothing down, and neither do "schick ihr bloß nichts" and "das wird ein Fest".
        val isUnneeded = AssistantTakingBack.isMeant(said, index, today) || AssistantAims.isUnwanted(said, index.language) || AssistantAims.isRemark(AssistantEngine.tokenize(said))
        val likely = skills.filter { isOffered(it) && (known.shares[it.id] ?: 0f) > known.none }
            .filterNot { stays && (it.destroys || it.id in index.doing || index.aims[it.id] == AssistantAim.TAKE) || isUnneeded && index.aims[it.id] == AssistantAim.MAKE }
            .sortedByDescending { known.shares[it.id] ?: 0f }
        // "I'm out of town that day": a "no" behind what was just put down is why it goes, however little is sure about it.
        val gone = known.shares.entries.sortedByDescending { it.value }.takeIf { it.size > 1 && it[0].value >= maxOf(REASON, it[1].value * FAR_BEFORE) }
            ?.let { shares -> skills.firstOrNull { it.id == shares.first().key } }?.takeIf { (it.destroys || index.aims[it.id] == AssistantAim.TAKE) && it.id in akin && isOffered(it) }
        if (gone != null && likely.isEmpty() && !stays && result !is AssistantUnderstanding.Act && index.aims[topic.id] == AssistantAim.MAKE &&
            AssistantSemanticCategory.NEGATION in AssistantSemantics.read(said, index, today)
        ) return AssistantUnderstanding.Act(gone, confidence = INHERITED) to AssistantMentions.completed(query, context.query, topic, gone, index, today)
        val best = likely.firstOrNull() ?: return null
        val share = known.shares.getValue(best.id)
        val isCertain = share - known.none >= CERTAINLY

        val found = result as? AssistantUnderstanding.Act
        val heard = heard(query, index, today)
        // What is unlike anything the app was taught belongs to the talk only where there is no doubt about it.
        if (share - known.none < CLEARLY && isStrange(query, heard, index)) return null
        if (found != null) {
            // "Mach das Display heller" means the same behind anything: the app knows these words. "Hat sich erledigt" only
            // has one of them in it, and nobody would take it for that by itself either.
            val isOwn = found.confidence >= AssistantPolicy.SURE || (heard.shares[found.skill.id] ?: 0.0) >= KNOWN_ALREADY
            // "Has long been done" sounds like the timer by itself: only to who knows how people talk, and never to the app.
            val isGuessed = (heard.shares[found.skill.id] ?: 0.0) < HARDLY || (acquaintance.of(query).shares[found.skill.id] ?: 0f) < WORTH_NAMING
            if (isOwn && !(isCertain && found.confidence < DECIDEDLY && isGuessed)) return null
        }

        // "Take it back off" is said of the bread that was just put there, not of everything on the list - and puts nothing on it.
        val isOneOfMany = index.aims[topic.id] == AssistantAim.MAKE && (AssistantTakingBack.takesOff(said) || !AssistantTakingBack.isMeant(said, index, today))
        val isTooMuch = best.destroys && (share < MEANT_GONE || isOneOfMany) && !AssistantEngine.takesAway(query, index)
        if (isTooMuch && isCertain) return AssistantUnderstanding.Unclear(listOf(best), nearMiss = true) to query
        if (index.aims[best.id] == AssistantAim.MAKE && aim == AssistantAim.TAKE) return null
        // "The potatoes need just as long": the same once more, and how long that is was said before.
        if (found != null && !isTooMuch && best.id == found.skill.id && best.id == topic.id && share >= MEANT) {
            return found to AssistantMentions.completed(query, context.query, topic, best, index, today)
        }
        // "Get the one with the cellar done": the app stays with what was spoken of as well, and knows its own words for that.
        if (found != null && !isCertain && found.skill.id in akin && (known.shares[found.skill.id] ?: 0f) >= WORTH_NAMING) return null
        // "And the news?" is asked, and puts nothing down: only what was said before made it something to be put down.
        if (best.writes && said.trimEnd().endsWith('?') && acquaintance.of(query).none >= CERTAINLY) return null
        // What the sentence was taken for by itself gives way sooner where next to nothing speaks for it any more.
        val needed = if (found == null || share >= (known.shares[found.skill.id] ?: 0f) * BEFORE) MEANT else MEANT_INSTEAD
        if (isTooMuch || best.id == found?.skill?.id || share < needed) {
            // Better two to choose from than "I did not get that" - or than two that have nothing to do with it.
            val choices = likely.takeWhile { known.shares.getValue(it.id) >= WORTH_NAMING }.take(MOST_CHOICES)
            val isOpen = result is AssistantUnderstanding.Unclear ||
                result is AssistantUnderstanding.NeedsClarification && result.candidates.none { (known.shares[it.id] ?: 0f) >= HARDLY }
            return if (!isOpen || choices.isEmpty()) null
            else if (choices.size == 1) AssistantUnderstanding.Unclear(choices, nearMiss = true) to query
            else AssistantUnderstanding.NeedsClarification(choices, AssistantDoubt.AMBIGUOUS, share) to query
        }
        return AssistantUnderstanding.Act(
            skill = best,
            alternatives = listOfNotNull(found?.skill) + likely.drop(1).filter { known.shares.getValue(it.id) >= WORTH_NAMING && it.id != found?.skill?.id }.take(MOST_CHOICES - 1),
            // "Kill it" says itself that the timer is to stop, "leave it on" only sounds like it.
            confidence = if (best.writes || best.id in index.doing && (aim == null || index.aims[best.id] != aim)) INHERITED else CHOSEN
        ) to AssistantMentions.completed(query, context.query, topic, best, index, today)
    }

    /**
     * Whether [query] does not go on about anything: "ach nein, lass" wants nothing any more, "mach das rückgängig"
     * only what was done to be gone, and "und wer hat gewonnen?" never belonged here - the app was taught as much,
     * or has at least heard such questions. Whoever only knows how people talk makes of nearly everything said after a
     * shopping list something for the shopping list.
     */
    private fun isOver(query: String, index: AssistantIndex, today: LocalDate): Boolean =
        isRefusal(query, index, today) || isStrange(query, heard(query, index, today), index)

    private fun isRefusal(query: String, index: AssistantIndex, today: LocalDate): Boolean =
        AssistantReferences.refuses(query) && !isOrderToCancel(query, index) && !AssistantEngine.stops(query, index) && !AssistantTakingBack.isMeant(query, index, today) ||
            AssistantReferences.isEnough(query) || AssistantReferences.undoes(query)

    /** "Better **cancel that one**" is said of the appointment, "cancel" and "cancel that" of the talk. */
    private fun isOrderToCancel(query: String, index: AssistantIndex): Boolean =
        AssistantEngine.tokenize(query).size > WORDS_OF_A_REFUSAL && AssistantAims.of(query, index.language) == AssistantAim.TAKE

    private fun isStrange(query: String, heard: AssistantIntentModel.Opinion, index: AssistantIndex): Boolean =
        (if (index.isTaught) heard.outside else index.scopeModel.outside(query)) >= SURELY

    /** What the networks the app was taught with hear in [query] by itself. */
    private fun heard(query: String, index: AssistantIndex, today: LocalDate): AssistantIntentModel.Opinion =
        index.intentModel.opinion(query, AssistantPeriods.words(query, today) + index.negationWords)

    /** Whether [query], said after something about [topic], is surely for something else. */
    internal fun isForElse(query: String, topic: AssistantSkill, index: AssistantIndex): Boolean = index.intentModel.acquaintance.let { acquaintance ->
        val known = acquaintance.of(query, topic)
        // A list of guests is nothing the network ever heard of, and so is every guest.
        known.shares.filterKeys { it != topic.id }.values.any { it >= MEANT_INSTEAD } || acquaintance.knowsWell(topic) && known.none >= MEANT_INSTEAD
    }

    /** Whether [skill] belongs to the same module as [topic] - or is the topic, without one. */
    private fun inModule(skill: AssistantSkill, topic: AssistantSkill): Boolean =
        topic.module?.let { skill.module == it } ?: (skill.id == topic.id)

    private val WHITESPACE = Regex("""\s+""")

    private val MARKS = charArrayOf('?', '.', '!', ' ')

    /** Replace a date parameter while preserving independent values such as a target duration. */
    fun followUpQuery(
        context: AssistantContext,
        query: String,
        today: LocalDate = Assistant.today()
    ): String {
        val replacement = AssistantReferences.correction(query) ?: query
        val changesDate = AssistantPeriods.words(replacement, today).isNotEmpty() ||
                AssistantDates.days(replacement, today).isNotEmpty()
        val changesTarget = AssistantDurations.target(replacement) != null
        if (!changesDate && !changesTarget) return replacement
        var retained =
            if (changesTarget) AssistantDurations.withoutTarget(context.query) else context.query
        if (changesDate) {
            val dates = AssistantPeriods.words(retained, today)
            val targets = AssistantDurations.targetRanges(retained)
            val parts = Regex("\\S+").findAll(retained).toList()
            val hasDayPart = AssistantEngine.tokenize(replacement).any(AssistantContents::isDayPart)
            fun isDate(index: Int): Boolean {
                val part = parts[index]
                // "Heute Abend" gives way to "morgen Abend" as a whole.
                if (hasDayPart && AssistantContents.isDayPart(AssistantEngine.normalize(part.value))) return true
                val target = targets.any { part.range.first in it || part.range.last in it }
                return !target && (AssistantEngine.tokenize(part.value).any { it in dates } ||
                        AssistantDates.days(part.value, today).isNotEmpty())
            }
            // "vom" and "bis" belong to the dates they introduce; left behind without them they
            // would hand the next reading a span with no ends.
            retained = parts.indices.filterNot { index ->
                isDate(index) || (AssistantEngine.normalize(parts[index].value) in
                        AssistantDates.CONNECTORS && index + 1 < parts.size && isDate(index + 1))
            }.joinToString(" ") { parts[it].value }
        }
        return "$retained $replacement".trim()
    }

    /**
     * The reading the user settled on.
     *
     * Full confidence, deliberately: this is no longer the matcher's guess but the user's answer,
     * and asking a second time about something somebody has just confirmed is how an assistant
     * becomes tiresome. What still writes is still confirmed - that rule is about the action, not
     * about how sure the reading is (see [AssistantPolicy]).
     */
    private fun chosen(skill: AssistantSkill) =
        AssistantUnderstanding.Act(skill = skill, confidence = CHOSEN)

    /** A choice the user made themselves is not a probability. */
    private const val CHOSEN = 1f

    /**
     * How sure an inherited subject is.
     *
     * Below [AssistantPolicy.SURE] on purpose and by a clear margin: the user named the capability
     * one sentence ago and not in this one, which is good enough to read something out and not good
     * enough to write anything without asking.
     */
    internal const val INHERITED = 0.4f

    /** How sure it has to be that all of it is to go where a sentence only sounds like that: "weg damit". */
    private const val MEANT_GONE = 0.6f

    /** From here on a sentence that means nothing by itself is taken for what it is after the last one ... */
    private const val MEANT = 0.4f

    /** ... from here on although it seemed to mean something by itself ... */
    private const val MEANT_INSTEAD = 0.55f

    /** How sure the app has to be that a sentence is for nobody here - and from where on it was taught what one is for. */
    private const val SURELY = 0.9
    private const val KNOWN_ALREADY = 0.5

    /** By how much something has to be likelier than nothing to be meant whatever the app's own words say - unless they decide it. */
    private const val CERTAINLY = 0.7f
    private const val DECIDEDLY = 0.75f

    /** By how much it has to be where the app never heard anything like the sentence. */
    private const val CLEARLY = 0.5f

    /** A reason why something goes: how likely that has to be at least, and how many times as likely as anything else. */
    private const val REASON = 0.2f
    private const val FAR_BEFORE = 4f
    private const val BEFORE = 3f
    private const val WORDS_OF_A_REFUSAL = 2

    /** From here on it is worth asking about, and below that it has nothing to do with it. */
    private const val WORTH_NAMING = 0.15f
    private const val HARDLY = 0.05f
    private const val MOST_CHOICES = 3

    /** The categories that make an input carry something new. */
    private val VALUES = setOf(
        AssistantSemanticCategory.DATE,
        AssistantSemanticCategory.TIME,
        AssistantSemanticCategory.NUMBER
    )

    /**
     * The words a sentence is joined to the one before with.
     *
     * Function words, all of them, and that is why they are safe: this list is consulted only for
     * inputs the matcher already placed nowhere, so nothing in it can take a sentence away from a
     * capability. In four languages, because a follow-up is asked in whatever the app is set to.
     */
    private val JOINS = setOf(
        "und", "auch", "ebenso", "genauso", "dann", "danach", "davor", "ausserdem", "dasselbe",
        "das gleiche", "gleiche", "selbe", "weiter", "nochmal", "wieder",
        "and", "also", "too", "then", "after", "before", "same", "again",
        "i", "takze", "tez", "potem", "znowu",
        "a", "taky", "pak", "znovu"
    )
}