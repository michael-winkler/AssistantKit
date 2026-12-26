package com.nmd.assistantkit.core

import android.content.res.Resources
import com.nmd.assistantkit.R

/**
 * Turns a catalogue into the index the matcher works on.
 *
 * **Why this is in the module.** Resolving resource ids, expanding the vocabulary and subtracting
 * the stop words is the same work in every host app - and it has to be the *same* work in the app
 * and in its tests, or a keyword test passes against an index the app never builds. The host
 * brings its commands and, if it has one, its help catalogue; everything else happens here.
 *
 * The result holds text only: no resources, no `Context`. That is what lets the ViewModel use it
 * and a unit test rebuild it (see [AssistantIndex]).
 */
object AssistantIndexBuilder {

    /**
     * The index for the language the device is set to.
     *
     * A language the module has no words for falls back to German, exactly as Android falls back
     * to the default resources.
     */
    fun build(
        resources: Resources,
        commands: List<AssistantCommand>,
        help: List<AssistantHelpEntry> = emptyList()
    ): AssistantIndex = build(
        string = resources::getString,
        language = languageOf(resources.configuration.locales[0].language),
        commands = commands,
        help = help
    )

    /**
     * The same index from a plain string lookup - the way a JVM test builds it, without Android.
     *
     * @param string resolves a string resource; the module's own ids reach it too.
     * @param language one of the languages the module ships words for.
     */
    fun build(
        string: (Int) -> String,
        language: String,
        commands: List<AssistantCommand>,
        help: List<AssistantHelpEntry> = emptyList()
    ): AssistantIndex {
        val stopWords =
            AssistantVocabulary.stopWords(string(R.string.assistant_stop_words), language)

        val skills = commands.map { command ->
            val skill = command.skill
            AssistantSkillEntry(
                skill = skill,
                title = string(skill.titleRes),
                description = string(skill.descriptionRes),
                trainingPhrases = AssistantVocabulary.words(string(skill.keywordsRes)) +
                        listOfNotNull(skill.exampleRes?.let(string)) +
                        skill.trainingRes?.let(string).orEmpty().split(TRAINING_SEPARATOR)
                            .map { it.trim() }.filter { it.isNotEmpty() },
                keywords = AssistantVocabulary.keywords(
                    text = string(skill.keywordsRes),
                    language = language,
                    subjects = command.subjectRes?.let { AssistantVocabulary.words(string(it)) }
                        .orEmpty(),
                    verbs = command.verbs,
                    stopWords = stopWords
                ),
                example = skill.exampleRes?.let(string),
                ownWords = string(skill.keywordsRes).split(',').map { it.trim() }.filter { it.isNotEmpty() }
            )
        }

        return AssistantIndex(
            language = language,
            commandWords = AssistantVocabulary.commandWords(language),
            negationWords = AssistantVocabulary
                .words(string(R.string.assistant_negation_words)).toSet(),
            greetingWords = AssistantVocabulary
                .words(string(R.string.assistant_greeting_words)).toSet(),
            farewellWords = AssistantVocabulary
                .words(string(R.string.assistant_farewell_words)).toSet(),
            thanksWords = AssistantVocabulary
                .words(string(R.string.assistant_thanks_words)).toSet(),
            outOfScopeExamples = string(R.string.assistant_out_of_scope_examples)
                .split('|').map { it.trim() }.filter { it.isNotEmpty() },
            skills = skills,
            help = help,
            stopWords = stopWords,
            // How much each word separates one capability from the others. Counted here because
            // this is where the whole catalogue is in one place (see [AssistantWeights]).
            weights = AssistantWeights.of(skills)
        )
    }

    /** The language the module has words for, or German. */
    fun languageOf(tag: String): String = tag.takeIf { it in LANGUAGES } ?: DEFAULT_LANGUAGE

    private const val DEFAULT_LANGUAGE = "de"

    /** What separates the sentences of [AssistantSkill.trainingRes]. */
    private const val TRAINING_SEPARATOR = '|'

    /** What `resourceConfigurations` of this module ships, minus the default. */
    private val LANGUAGES = setOf("en", "pl", "cs")
}