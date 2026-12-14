package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * How well an index reads sentences it has **not** learnt - the measure behind a host's own
 * training sentences (`trainingRes`).
 *
 * **Cross-validation.** The sentences of each skill are split into [DEFAULT_FOLDS] parts by their
 * position. Each part is held out in turn: the index forgets those sentences, the intent model is
 * trained on the rest and every held-out sentence is read twice - by the model alone and by the
 * whole assistant (rules, model, gates). A sentence the index never contained in the first place is
 * read the same way; it simply has nothing to forget.
 *
 * What counts: the model's hits and its wrong readings, and for the whole assistant the sentences
 * it carried out right, the ones it asked back about with the meant skill among the choices, and
 * the ones it carried out wrong. Wrong actions are the number that matters - an abstention only
 * costs a question.
 *
 * Meant for unit tests: it trains the model once per fold, which takes seconds for a catalogue of
 * a few thousand sentences.
 */
object AssistantTraining {

    /** One sentence, the skill it means and what was read instead (null: declined). */
    data class Reading(val sentence: String, val meant: String, val got: String?)

    /** The outcome of [crossValidate]. */
    data class Result(
        /** Sentences read, all folds together. */
        val sentences: Int,
        /** How many numbers the intent model of the full index learnt. */
        val parameters: Int,
        /** The model alone put the meant skill first. */
        val modelHits: Int,
        /** The model alone declined to guess. */
        val modelAbstained: Int,
        /** The model alone put another skill first. */
        val modelWrong: List<Reading>,
        /** The whole assistant carried out the meant skill. */
        val acted: Int,
        /** The whole assistant asked back, the meant skill among its choices. */
        val offered: Int,
        /** The whole assistant carried out another skill. */
        val actedWrong: List<Reading>
    )

    const val DEFAULT_FOLDS = 5

    /**
     * Reads every sentence of [sentences] (skill id to its sentences) with an index that has not
     * learnt it. [today] fixes the day relative dates are read against, so runs compare.
     */
    fun crossValidate(
        index: AssistantIndex,
        sentences: Map<String, List<String>>,
        today: LocalDate,
        folds: Int = DEFAULT_FOLDS
    ): Result {
        require(folds >= 2) { "cross-validation needs at least two folds" }
        // **Every fold at once.** The folds share nothing but the index they copy, each trains a
        // model of its own, and the results are joined in the order of the folds - the same
        // numbers and lists as one after another, in a fraction of the time.
        val parts = AssistantParallel.map(folds) { fold -> fold(index, sentences, today, folds, fold) }
        return Result(
            sentences = parts.sumOf { it.sentences },
            parameters = index.intentModel.parameters,
            modelHits = parts.sumOf { it.modelHits },
            modelAbstained = parts.sumOf { it.modelAbstained },
            modelWrong = parts.flatMap { it.modelWrong },
            acted = parts.sumOf { it.acted },
            offered = parts.sumOf { it.offered },
            actedWrong = parts.flatMap { it.actedWrong }
        )
    }

    /** One fold: its sentences forgotten, a model trained on the rest, every one of them read. */
    private fun fold(
        index: AssistantIndex,
        sentences: Map<String, List<String>>,
        today: LocalDate,
        folds: Int,
        fold: Int
    ): Result {
        var total = 0
        var hits = 0
        var abstained = 0
        val wrong = mutableListOf<Reading>()
        var acted = 0
        var offered = 0
        val actedWrong = mutableListOf<Reading>()
        val heldOut = sentences.mapValues { (_, list) -> list.filterIndexed { i, _ -> i % folds == fold } }
        val forgotten = heldOut.values.flatten().toSet()
        if (forgotten.isEmpty()) return Result(0, 0, 0, 0, emptyList(), 0, 0, emptyList())
        val folded = index.copy(
            skills = index.skills.map { entry ->
                entry.copy(trainingPhrases = entry.trainingPhrases.filterNot { it in forgotten })
            }
        )
        val model = folded.intentModel
        heldOut.forEach { (skill, list) ->
            list.forEach { sentence ->
                total++
                val parameters = AssistantPeriods.words(sentence, today) + index.negationWords
                when (val got = model.predict(sentence, parameters).firstOrNull()?.skill?.id) {
                    skill -> hits++
                    null -> abstained++
                    else -> wrong += Reading(sentence, skill, got)
                }
                when (val understood = AssistantEngine.understand(sentence, folded, today)) {
                    is AssistantUnderstanding.Act ->
                        if (understood.skill.id == skill) acted++
                        else actedWrong += Reading(sentence, skill, understood.skill.id)
                    is AssistantUnderstanding.NeedsClarification ->
                        if (understood.candidates.any { it.id == skill }) offered++
                    else -> Unit
                }
            }
        }
        return Result(total, 0, hits, abstained, wrong, acted, offered, actedWrong)
    }
}