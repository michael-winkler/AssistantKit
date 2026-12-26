package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * One turn after resolving the dialogue, with the effective request passed to the host.
 *
 * @property alone what the sentence is by itself, where it only became this one through what was said before it: "und
 * für die Nudeln auch". `null` where it says itself what it is for.
 */
data class AssistantDialogueTurn(val reading: AssistantReading, val request: String, internal val alone: AssistantUnderstanding? = null)

/** Keeps conversational precedence, clarification recovery and parameter inheritance in one tested path. */
object AssistantDialogue {

    /**
     * Reads [query] against what the conversation is waiting for.
     *
     * In this order: a correction ("nein, ich meinte ...") is read from its replacement; a value an
     * action asked for goes back to that action; an explicit answer to a pending choice (yes, no, a
     * position) never guesses; free text that reaches nothing keeps the pending question; a short
     * follow-up is carried on from the topic. Whatever [isOffered] refuses falls away.
     *
     * @param context what the last answer left open (see [AssistantContext]).
     * @param conversation which conversation the turn belongs to, for the usage log (its first
     * turn's timestamp); `0` for a caller that keeps none.
     * @param lessons what this person's own choices taught (see [AssistantLessons]).
     * @return the reading with its usage, and the request the host is to work with - the earlier
     * sentence joined with this one where the turn completes it.
     */
    fun interpret(
        context: AssistantContext,
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        conversation: Long = 0L,
        lessons: AssistantLessons = AssistantLessons.NONE,
        isOffered: (AssistantSkill) -> Boolean = { true }
    ): AssistantDialogueTurn {
        val started = System.nanoTime()
        // What was taken back in the same breath, or said to nobody but the assistant, is gone before anything reads the sentence.
        val asked = AssistantPoliteness.without(AssistantManners.without(query, index.language, today), index.language)
        val query = AssistantSelfCorrection.settled(asked, index, today)
        // A correction belongs to the previous turn. Read its replacement as the request, while
        // leaving any negation inside that replacement intact for the normal safety policy. The first
        // word of "nie wysyłaj mu nic" corrects nothing: without it the message would be sent.
        val isRefusal = AssistantAims.isUnwanted(query, index.language) || AssistantAims.isToStay(query, index.language)
        var requestText = if (!isRefusal && (context.topic != null || context.isWaiting || context.isRepairing)) {
            AssistantReferences.correction(query) ?: query
        } else query
        var reading = AssistantEngine.interpret(requestText, index, today, isOffered, conversation, lessons)
        // A value-only first turn has no safe subject to inherit. Once the answer names a skill,
        // check the combined sentence again and keep it only if it still names that same skill.
        val namedTopic = (reading.result as? AssistantUnderstanding.Act)?.skill
        if (context.isRepairing && namedTopic != null) {
            val combined = AssistantContextResolver.completeTopic(
                context, requestText, namedTopic, index, today, isOffered
            )
            if (combined != null) {
                requestText = combined
                reading = AssistantEngine.interpret(combined, index, today, isOffered, conversation, lessons)
            }
        }
        // "Lösch sie", "und schick ihr eine Nachricht", "und Butter": what was said a moment ago goes
        // in where the short word stands, and the sentence is read once more in full.
        fun read(text: String) = AssistantEngine.interpret(text, index, today, isOffered, conversation, lessons)
        val mention = changed(context, query, reading, index, today) ?: mentioned(context, requestText, query, reading, index, today, ::read)
            // "Die geht nicht ran, schreib ihr": the order is at the end, and "ihr" is in there.
            ?: AssistantRequests.orderBehindReason(requestText, index, today)
                ?.takeIf { (reading.result as? AssistantUnderstanding.Act)?.requests?.isEmpty() != false }
                ?.let { order -> mentioned(context, order, order, read(order), index, today, ::read) }
        if (mention != null) {
            requestText = mention.request
            reading = mention.reading
        }
        // The value an action just asked for goes back to it - before the stricter reading of an
        // ordinary follow-up, and passed on the same way (see AssistantContextResolver.supplied).
        // "Reis ist auch leer" says all there is to it, and nothing about the list named before.
        val isWhole = mention != null || reading.result is AssistantUnderstanding.Act && AssistantNeeds.isLacking(requestText, today)
        val inherited = if (isWhole) null else (AssistantContextResolver.supplied(context, requestText, index, today)
            ?: AssistantContextResolver.followUp(context, requestText, index, today))
            ?.takeIf { isOffered(it.skill) }
        val answer = AssistantContextResolver.answer(context, requestText, index, today)
        val explicit = context.isWaiting && (
                AssistantReferences.confirms(requestText) || AssistantReferences.cancels(requestText) ||
                        AssistantReferences.position(requestText, context.pending.size) != null)
        val matched = inherited ?: reading.result
        val resolved = when {
            // A direct selection never guesses. If it is outside the displayed range, the same
            // choices stay on screen and the wording tells the person how to answer them.
            explicit -> answer ?: AssistantUnderstanding.NeedsClarification(
                context.pending, AssistantDoubt.REPHRASE
            )

            // Free text can be a new request, and a clear one takes over the conversation. When
            // it reaches nothing, however, it is an answer to the question we just asked, not a
            // reason to throw that question away. Keep its original request and candidates so the
            // next answer can still be a number, a title or an ordinary phrase about a candidate.
            matched is AssistantUnderstanding.Unclear -> answer ?: if (context.isWaiting) {
                AssistantUnderstanding.NeedsClarification(
                    context.pending, AssistantDoubt.REPHRASE
                )
            } else {
                matched
            }

            matched is AssistantUnderstanding.NeedsClarification && context.isWaiting -> answer
                ?: matched

            else -> matched
        }
        val base = when (resolved) {
            is AssistantUnderstanding.Act -> resolved.takeIf { isOffered(it.skill) }
                ?: AssistantUnderstanding.Unclear(emptyList())

            is AssistantUnderstanding.NeedsClarification -> resolved.candidates.filter(isOffered)
                .let {
                    if (it.isEmpty()) AssistantUnderstanding.Unclear(emptyList()) else resolved.copy(
                        candidates = it
                    )
                }

            is AssistantUnderstanding.Unclear -> resolved.copy(
                suggestions = resolved.suggestions.filter(
                    isOffered
                )
            )

            is AssistantUnderstanding.Explain -> resolved
        }
        // A short follow-up the matcher read on its own: the next one, the same question about
        // another subject, the same subject with another verb (see AssistantContextResolver.carried).
        val carried = if (inherited == null && !explicit && !isWhole) {
            AssistantContextResolver.carried(context, requestText, base, index, today, isOffered)
                ?.takeIf { isOffered(it.first.skill) }
        } else null
        // "Fürs Gemüse genauso lang", "hat sich schon erledigt": said of the last thing, and by no rule of grammar.
        val known = if (carried == null && inherited == null && !explicit && !isWhole) {
            AssistantContextResolver.known(context, requestText, query, base, index, today, isOffered)
        } else null
        val result = known?.first ?: carried?.first ?: narrowed(base, context)
        val request = when {
            carried != null -> carried.second

            known != null -> known.second

            context.isWaiting && result is AssistantUnderstanding.NeedsClarification &&
                    result.doubt == AssistantDoubt.REPHRASE -> context.query

            inherited != null && result === inherited -> AssistantContextResolver.followUpQuery(
                context,
                requestText,
                today
            )

            result is AssistantUnderstanding.Act && context.pending.any { it.id == result.skill.id } -> {
                val merged = AssistantContextResolver.followUpQuery(context, requestText, today)
                if (merged == requestText) (context.query + " " + requestText).trim() else merged
            }

            // Of two requests in one sentence, each keeps the words it was made with.
            result is AssistantUnderstanding.Act && result.requests.isNotEmpty() -> result.requests.first()

            else -> requestText
        }
        val usage = reading.usage.copy(
            microseconds = (System.nanoTime() - started) / 1_000L,
            outcome = AssistantUsageOutcome.of(result),
            skill = when (result) {
                is AssistantUnderstanding.Act -> result.skill.id
                is AssistantUnderstanding.Explain -> result.skill?.id
                is AssistantUnderstanding.NeedsClarification -> result.candidates.firstOrNull()?.id
                is AssistantUnderstanding.Unclear -> null
            },
            confidence = when (result) {
                is AssistantUnderstanding.Act -> result.confidence
                is AssistantUnderstanding.NeedsClarification -> result.confidence
                else -> 0f
            }
        )
        return AssistantDialogueTurn(reading.copy(result = result, usage = usage), request, alone = base.takeIf { carried != null || known != null })
    }

    /** "Lieber halb acht", "make it eight": the last request with the new value in it. */
    private fun changed(
        context: AssistantContext,
        query: String,
        own: AssistantReading,
        index: AssistantIndex,
        today: LocalDate
    ): AssistantDialogueTurn? {
        val topic = context.topic?.takeUnless { context.isWaiting || context.asking } ?: return null
        val request = AssistantMentions.replaced(query, context.query)
            ?: AssistantMentions.changed(query, context.query, today)
            ?: AssistantMentions.amount(query, context.query, topic, index, today)
            // "Oh, da ist ja Elternabend, lieber um acht": which value is the new one is clear once it is known that
            // one is.
            ?: AssistantMentions.newest(query, today)?.takeIf { topic.writes && index.intentModel.acquaintance.isChange(query, topic) }
                ?.let { AssistantMentions.changed(it, context.query, today) }
            ?: return null
        val confidence = if (topic.writes) AssistantContextResolver.INHERITED else 1f
        return AssistantDialogueTurn(own.copy(result = AssistantUnderstanding.Act(topic, confidence = confidence)), request)
    }

    /**
     * The turn with the words it points back at written out (see [AssistantMentions]) - or `null`
     * to keep it as it was said.
     *
     * Kept only where that leads to the same skill, now with its name or thing in it, or to one of
     * the module the talk is about. A sentence that is clear by itself about something else stays
     * what it is: "Mach es dunkel" after the notes is about the light.
     *
     * What writes and was not named by the sentence itself is asked about, as in
     * [AssistantContextResolver.followUp].
     *
     * @param query the turn without what takes the last one back, [whole] with it: "nein, Lisa".
     */
    private fun mentioned(
        context: AssistantContext,
        query: String,
        whole: String,
        own: AssistantReading,
        index: AssistantIndex,
        today: LocalDate,
        read: (String) -> AssistantReading
    ): AssistantDialogueTurn? {
        val topic = context.topic?.takeUnless { context.isWaiting || context.asking } ?: return null
        // "Das ist aber viel": nothing is to be done with what is spoken of. Nor is "ach nee, lass gut sein" the next
        // thing for the list - only "stopp" is said of what runs.
        if (AssistantAims.isRemark(AssistantEngine.tokenize(query)) || AssistantReferences.refuses(whole) && !AssistantEngine.stops(whole, index)) return null
        val said = own.result as? AssistantUnderstanding.Act
        val isSure = said != null && said.confidence >= AssistantPolicy.SURE
        // Looking for something again and again changes nothing, although it asks for a word first.
        val looksUp = !topic.writes || AssistantEngine.isNamedAfter(topic, AssistantWordGroup.SEARCH, index)
        val isRepeatable = looksUp && (topic.ability != AssistantAbility.RUN || index.isTaught && topic.id !in index.doing ||
            AssistantSemantics.read(context.query, index, today).let { it.isQuestion || it.asksYesNo })
        val takesBack = AssistantTakingBack.isMeant(query, index, today)
        val looks = AssistantSemantics.read(query, index, today).categories.let { categories ->
            categories.any { it in LOOKING } && categories.none { it.isCreating }
        }

        // Whether there was more in the last request than the name of a place in the app.
        val namesAnything = AssistantSemanticCategory.UNKNOWN in AssistantSemantics.read(context.query, index, today)

        // [isMore]: one more of the same, so that a new entry is just what was asked for.
        fun turn(request: String, isMore: Boolean = false, isFitting: (AssistantSkill) -> Boolean): AssistantDialogueTurn? {
            val reading = read(request)
            // The same sentence with another thing in it is for the same list, whatever that thing
            // would have been taken for by itself.
            if (isMore && topic.writes && reading.result !is AssistantUnderstanding.Explain) {
                val same = AssistantUnderstanding.Act(topic, confidence = AssistantContextResolver.INHERITED)
                return AssistantDialogueTurn(reading.copy(result = same), request)
            }
            val act = when (val result = reading.result) {
                is AssistantUnderstanding.Act -> result.takeIf { it.requests.isEmpty() }
                // "Read it to me": of what the whole sentence might be, the search the talk is about.
                is AssistantUnderstanding.NeedsClarification -> topic.takeIf { looksUp && it in result.candidates }
                    // "Lies nochmal vor" after a note was written: the notes, and not how many there are.
                    ?: result.candidates.takeIf { looks && it.all { candidate -> isAbout(candidate, topic) } }
                        ?.firstOrNull { it.ability == AssistantAbility.OPEN }
                else -> null
            }.let { found ->
                if (found is AssistantSkill) AssistantUnderstanding.Act(
                    found, confidence = if (found.writes) AssistantContextResolver.INHERITED else AssistantPolicy.SURE
                ) else found as? AssistantUnderstanding.Act
            } ?: return null
            if (!isFitting(act.skill) || looks && act.skill.writes && act.skill.id != topic.id) return null
            // "Mach es heller" after the shopping list does not empty it, and "lösch ihn" after a
            // contact does not look it up again.
            val takesAway = AssistantEngine.isNamedAfter(act.skill, AssistantWordGroup.CANCEL, index)
            val stops = AssistantEngine.isNamedAfter(act.skill, AssistantWordGroup.STOP, index)
            // Nor is it said of a new entry in the list seen last.
            val makes = !takesAway && !stops && AssistantEngine.isNamedAfter(act.skill, AssistantWordGroup.CREATE, index)
            if (makes && said != null && !isAbout(said.skill, topic) && act.skill.id != said.skill.id) return null
            val isGuessed = act.confidence < AssistantPolicy.SURE && !AssistantTakingBack.isMeant(request, index, today)
            if (act.skill.id != said?.skill?.id && (takesBack && !takesAway && !stops || takesAway && isGuessed)) return null
            // "Nimm es wieder runter" is said of the flour, not of everything on the list.
            if (act.skill.destroys && act.skill.id != said?.skill?.id && !AssistantEngine.takesAway(query, index)) return null
            // "Mach es dunkel" after the notes makes no notes dark: what is only made less clear by them meant nothing there.
            if (isSure && act.skill.id == said.skill.id && act.confidence < said.confidence && !isAbout(act.skill, topic) && !namesAnything) return null
            val confidence = if (act.skill.writes && act.skill.id != said?.skill?.id) {
                minOf(act.confidence, AssistantContextResolver.INHERITED)
            } else act.confidence
            return AssistantDialogueTurn(reading.copy(result = act.copy(confidence = confidence)), request)
        }

        val resolved = AssistantMentions.resolved(query, context.query, topic, index, today)
        resolved?.requests?.firstNotNullOfOrNull { request ->
            turn(request) { skill ->
                // Writing the same thing once more is not what "leer sie" after "Setz Eier drauf" is for,
                // and "lösch ihn" after a contact deletes no note.
                skill.id == said?.skill?.id && !(takesBack && resolved.isBare && !isAbout(skill, topic)) || !isSure && resolved.isToPerson ||
                    isAbout(skill, topic) && (isRepeatable || skill.id != topic.id) &&
                    (!isSure || resolved.isBare && (resolved.isVerbAlone || !isAbout(said.skill, topic)))
            }
        }?.let { return it }

        // "Lösch ihn", and nothing of what the talk is about can be: then it is not something else
        // that goes, only because the verb is known from there.
        if (resolved?.isBare == true && said != null && !isAbout(said.skill, topic) && takesBack) {
            return AssistantDialogueTurn(own.copy(result = AssistantUnderstanding.Unclear(emptyList())), query)
        }

        // "Doch lieber wieder hell" after "Mach dunkel".
        AssistantMentions.opposite(query, context.query)?.let { request -> turn(request) { isAbout(it, topic) } }?.let { return it }

        if (isSure && said.skill.id != topic.id) return null
        // "Dann ruf da an" after somebody's number is no number of somebody called "ruf da an".
        // "Oh no, Lisa" is hardly a sentence to anybody who does not know that somebody was being called.
        if (!AssistantMentions.isAnotherName(query) && AssistantContextResolver.isForElse(query, topic, index)) return null
        return AssistantMentions.more(whole, context.query, topic, index, today)
            ?.let { request -> turn(request, isMore = true) { it.id == topic.id } }
    }

    /**
     * "Öffne den Kalender" - "trag morgen Zahnarzt ein": of several readings the one that belongs to
     * what the talk is about. The others stay offered, and what writes is still asked about.
     */
    private fun narrowed(result: AssistantUnderstanding, context: AssistantContext): AssistantUnderstanding {
        if (result !is AssistantUnderstanding.NeedsClarification || result.doubt != AssistantDoubt.AMBIGUOUS) return result
        val topic = context.topic?.takeUnless { context.isWaiting } ?: return result
        val meant = result.candidates.singleOrNull { isAbout(it, topic) } ?: return result
        return AssistantUnderstanding.Act(
            skill = meant,
            alternatives = result.candidates - meant,
            confidence = if (meant.writes) AssistantContextResolver.INHERITED else AssistantPolicy.SURE
        )
    }

    private fun isAbout(skill: AssistantSkill, topic: AssistantSkill): Boolean =
        skill.id == topic.id || topic.module != null && skill.module == topic.module

    private val LOOKING = setOf(
        AssistantSemanticCategory.SHOW, AssistantSemanticCategory.OPEN, AssistantSemanticCategory.SEARCH
    )
}