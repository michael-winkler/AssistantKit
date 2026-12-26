package com.nmd.assistantkit.core

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** What the recogniser reports back while it is running. */
interface AssistantSpeechListener {

    /** How loud it is right now, between `0f` and `1f`. */
    fun onLevel(level: Float)

    /** Everything understood since the start, pauses included. Changes with almost every word. */
    fun onPartial(text: String)

    /** What it finally settled on, all of it. Nothing follows this. */
    fun onResult(text: String)

    /** It gave up: nothing understood, nothing heard, or no permission. */
    fun onFailure()
}

/**
 * Speech to text, **inside the app**.
 *
 * **Why not the intent.** `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` is one line of code and it
 * brings Google's own dialog with it: a second, foreign screen over the assistant, with a second
 * microphone, its own "I didn't understand that", and its own retry button. The user then stands in
 * front of two listening interfaces at once and only one of them is ours. It also hands its result
 * over in one piece, so nothing can be shown while it is being said, and there is no input level -
 * which left our own waveform to invent one.
 *
 * [SpeechRecognizer] runs in this process. No foreign screen, the words appear while they are being
 * spoken, and [RecognitionListener.onRmsChanged] gives a real level, so the bars finally show what
 * they claim to show.
 *
 * **What it costs.** The `RECORD_AUDIO` permission, which the intent did not need because the
 * recording happened in somebody else's app. That is the honest trade: the microphone belongs to
 * the app that shows a microphone.
 *
 * **A dictation, not one utterance.** The recogniser closes at the first longer pause; the person
 * decides here when they are done ([stop]). Between the two the microphone is opened again and the
 * words join on - see [AssistantDictation].
 *
 * **Not thread-safe, and bound to one thread.** [SpeechRecognizer] must be created and called on
 * the main thread, and [release] must happen - it holds a service connection.
 */
class AssistantSpeech private constructor(
    private val recognizer: SpeechRecognizer,
    private val language: String
) {

    /**
     * What this app can do, in its own words - the titles of the catalogue. A recogniser that can
     * (Android 13 and up) leans towards them where it is in doubt between two words.
     */
    var vocabulary: List<String> = emptyList()

    /** Where the callbacks go. Swappable, because the composition around it is rebuilt. */
    var listener: AssistantSpeechListener? = null

    private val dictation = AssistantDictation()

    private val handler = Handler(Looper.getMainLooper())

    /**
     * An utterance is being listened to. What a recogniser reports outside of one is an echo of
     * something that is over: some answer a [cancel] with an error or bring their results after all,
     * and that put a sentence into the field twice - or opened the microphone again behind
     * somebody who had just closed it.
     */
    private var isOpen = false

    private val silenceGuard = Runnable {
        isOpen = false
        val _ = runCatching { recognizer.cancel() }
        listener?.onLevel(0f)
        follow(dictation.ends())
    }

    /** The recogniser owes its last words after [stop]; some never pay. */
    private val closingGuard = Runnable {
        isOpen = false
        val _ = runCatching { recognizer.cancel() }
        listener?.onLevel(0f)
        follow(dictation.ends())
    }

    private val reopen = Runnable { listen() }

    init {
        recognizer.setRecognitionListener(object : RecognitionListener {

            override fun onReadyForSpeech(params: Bundle?) = Unit

            override fun onBeginningOfSpeech() {
                // Somebody is talking - from here the recogniser decides when the sentence is
                // over, and it knows a breath from an ending better than a fixed number does.
                disarmSilenceGuard()
            }

            /**
             * The level, in decibels above an unspecified reference - roughly -2 in silence and
             * around 10 when someone is speaking clearly. Mapped onto 0..1 here, because the
             * waveform has no use for decibels.
             */
            override fun onRmsChanged(rmsdB: Float) {
                if (!isOpen) return
                val level = ((rmsdB - RMS_FLOOR) / (RMS_CEILING - RMS_FLOOR)).coerceIn(0f, 1f)
                listener?.onLevel(level)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                listener?.onLevel(0f)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isOpen) return
                val text = partialResults.firstResult()
                if (text.isNotBlank()) {
                    // Not every recogniser reports that somebody began to speak. Words say it too.
                    disarmSilenceGuard()
                    dictation.hears(text)
                    listener?.onPartial(dictation.text)
                }
            }

            override fun onResults(results: Bundle?) {
                if (!isOpen) return
                isOpen = false
                disarmGuards()
                listener?.onLevel(0f)
                follow(dictation.ends(results.firstResult()))
            }

            /**
             * Whatever was already understood counts, and silence is a pause and no failure.
             *
             * `ERROR_NO_MATCH` arrives even when the partial results were perfectly good - the
             * recogniser simply did not want to commit to them. Throwing those words away and
             * saying "I didn't understand" would be a worse answer than the one we already have.
             */
            override fun onError(error: Int) {
                if (!isOpen) return
                isOpen = false
                disarmGuards()
                listener?.onLevel(0f)
                follow(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> dictation.ends()
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            dictation.close()
                            dictation.ends()
                        }
                        else -> dictation.breaks()
                    }
                )
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
    }

    /** Opens the microphone for a new dictation. It stays open until [stop], [cancel] or silence. */
    fun start() {
        handler.removeCallbacks(reopen)
        dictation.begin()
        listen()
    }

    /** What an ending means: on to the next utterance, or over. */
    private fun follow(next: AssistantDictation.Next) {
        when (next) {
            // Not at once: a recogniser that has just finished reports itself as busy when it is
            // asked again from inside its own callback.
            AssistantDictation.Next.LISTEN -> handler.postDelayed(reopen, REOPEN_MILLIS)
            AssistantDictation.Next.DONE -> listener?.onResult(dictation.text)
            AssistantDictation.Next.FAILED -> listener?.onFailure()
        }
    }

    /** One utterance. */
    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            // The point of running in-process: the words appear while they are being said.
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

            // How much silence ends a sentence. Asked for, not relied on - see the guard below.
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                END_SILENCE_MILLIS
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                POSSIBLE_END_SILENCE_MILLIS
            )
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, MINIMUM_MILLIS)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Capitals and punctuation: what lands in the field reads as if it had been typed.
                putExtra(
                    RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                    RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY
                )
                if (vocabulary.isNotEmpty()) {
                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_BIASING_STRINGS,
                        ArrayList(vocabulary.take(MOST_VOCABULARY))
                    )
                }
            }
        }

        armSilenceGuard()
        isOpen = true

        runCatching { recognizer.startListening(intent) }.onFailure {
            isOpen = false
            disarmGuards()
            dictation.close()
            follow(dictation.ends())
        }
    }

    /**
     * The person is done. The last words are still on their way - they arrive with
     * [AssistantSpeechListener.onResult], and it comes in any case.
     */
    fun stop() {
        if (dictation.isClosing) return
        disarmSilenceGuard()
        dictation.close()
        // Between two utterances nobody is listening, so nobody will report an ending either.
        if (handler.hasCallbacks(reopen)) {
            handler.removeCallbacks(reopen)
            follow(dictation.ends())
            return
        }
        handler.postDelayed(closingGuard, CLOSING_MILLIS)
        try { recognizer.stopListening() } catch (ignored: Exception) { }
    }

    /** Stops listening and throws it away. */
    fun cancel() {
        isOpen = false
        dictation.begin()
        disarmGuards()
        handler.removeCallbacks(reopen)
        try { recognizer.cancel() } catch (ignored: Exception) { }
    }

    /** Gives the recogniser back. Nothing may be called afterwards. */
    fun release() {
        isOpen = false
        listener = null
        disarmGuards()
        handler.removeCallbacks(reopen)
        try { recognizer.destroy() } catch (ignored: Exception) { }
    }

    /**
     * Closes the microphone when nobody says anything.
     *
     * The two silence extras above ask the recogniser to do this itself, and on many devices it
     * does. They are documented as **hints**, though, and a recogniser that ignores them leaves the
     * microphone open until the screen is left - which is the one thing an app with a microphone
     * must never do. So the app keeps its own clock: nothing spoken by the time it runs out and the
     * recording ends by itself.
     *
     * It is called off the moment speech begins. From then on the recogniser's own silence
     * detection is what ends the sentence, and it knows better than a fixed number when somebody is
     * only pausing for breath.
     */
    private fun armSilenceGuard() {
        disarmSilenceGuard()
        handler.postDelayed(silenceGuard, NO_SPEECH_MILLIS)
    }

    private fun disarmSilenceGuard() {
        handler.removeCallbacks(silenceGuard)
    }

    private fun disarmGuards() {
        disarmSilenceGuard()
        handler.removeCallbacks(closingGuard)
    }

    private fun Bundle?.firstResult(): String =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
            .trim()

    companion object {

        /**
         * A recogniser, or `null` where the device has none.
         *
         * @param language The tag the recogniser should listen in - the app's own language, so
         * that a user who has set the app to Polish is not transcribed as German.
         */
        fun create(
            context: Context,
            language: String = Locale.getDefault().toLanguageTag()
        ): AssistantSpeech? {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) return null

            val recognizer = runCatching {
                SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            }.getOrNull() ?: return null

            return AssistantSpeech(recognizer, language)
        }

        /** The breath between two utterances before the microphone opens again. */
        private const val REOPEN_MILLIS = 120L

        /** How long the last words may take after the person is done. */
        private const val CLOSING_MILLIS = 1_500L

        /** How many words of the catalogue the recogniser is given - it is a hint, not a grammar. */
        private const val MOST_VOCABULARY = 100

        /** How long the microphone stays open when nothing at all is said. */
        private const val NO_SPEECH_MILLIS = 6_000L

        /**
         * How much silence the recogniser should treat as the end of an utterance. Long: every
         * ending closes the microphone for a moment, and on some devices sounds a tone.
         */
        private const val END_SILENCE_MILLIS = 3_000L

        /** The same, for a pause that might only be a pause. */
        private const val POSSIBLE_END_SILENCE_MILLIS = 2_500L

        /** No sentence is over before this - so a first hesitant word does not end it. */
        private const val MINIMUM_MILLIS = 1_000L

        /** Silence, in the units `onRmsChanged` reports. */
        private const val RMS_FLOOR = -2f

        /** Somebody speaking clearly, in the same units. */
        private const val RMS_CEILING = 10f
    }
}