package com.nmd.assistantkit.core

import android.content.Context
import android.content.Intent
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

    /** What it has understood so far. Changes with almost every word. */
    fun onPartial(text: String)

    /** What it finally settled on. Nothing follows this. */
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
 * **Not thread-safe, and bound to one thread.** [SpeechRecognizer] must be created and called on
 * the main thread, and [release] must happen - it holds a service connection.
 */
class AssistantSpeech private constructor(
    private val recognizer: SpeechRecognizer,
    private val language: String
) {

    /** Where the callbacks go. Swappable, because the composition around it is rebuilt. */
    var listener: AssistantSpeechListener? = null

    private var heard: String = ""

    private val handler = Handler(Looper.getMainLooper())

    private val silenceGuard = Runnable {
        try { recognizer.cancel() } catch (ignored: Exception) { }
        listener?.onLevel(0f)
        listener?.onFailure()
    }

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
                val level = ((rmsdB - RMS_FLOOR) / (RMS_CEILING - RMS_FLOOR)).coerceIn(0f, 1f)
                listener?.onLevel(level)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                listener?.onLevel(0f)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults.firstResult()
                if (text.isNotBlank()) {
                    heard = text
                    listener?.onPartial(text)
                }
            }

            override fun onResults(results: Bundle?) {
                disarmSilenceGuard()
                val text = results.firstResult().ifBlank { heard }
                listener?.onLevel(0f)
                if (text.isBlank()) listener?.onFailure() else listener?.onResult(text)
            }

            /**
             * Whatever was already understood counts.
             *
             * `ERROR_NO_MATCH` arrives even when the partial results were perfectly good - the
             * recogniser simply did not want to commit to them. Throwing those words away and
             * saying "I didn't understand" would be a worse answer than the one we already have.
             */
            override fun onError(error: Int) {
                disarmSilenceGuard()
                listener?.onLevel(0f)
                if (heard.isNotBlank()) listener?.onResult(heard) else listener?.onFailure()
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
    }

    /** Opens the microphone. */
    fun start() {
        heard = ""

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
        }

        armSilenceGuard()

        runCatching { recognizer.startListening(intent) }.onFailure {
            disarmSilenceGuard()
            listener?.onFailure()
        }
    }

    /** Stops listening and takes what has been heard. */
    fun stop() {
        disarmSilenceGuard()
        try { recognizer.stopListening() } catch (ignored: Exception) { }
    }

    /** Stops listening and throws it away. */
    fun cancel() {
        heard = ""
        disarmSilenceGuard()
        try { recognizer.cancel() } catch (ignored: Exception) { }
    }

    /** Gives the recogniser back. Nothing may be called afterwards. */
    fun release() {
        listener = null
        disarmSilenceGuard()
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

        /** How long the microphone stays open when nothing at all is said. */
        private const val NO_SPEECH_MILLIS = 6_000L

        /** How much silence the recogniser should treat as the end of a sentence. */
        private const val END_SILENCE_MILLIS = 1_600L

        /** The same, for a pause that might only be a pause. */
        private const val POSSIBLE_END_SILENCE_MILLIS = 1_200L

        /** No sentence is over before this - so a first hesitant word does not end it. */
        private const val MINIMUM_MILLIS = 1_000L

        /** Silence, in the units `onRmsChanged` reports. */
        private const val RMS_FLOOR = -2f

        /** Somebody speaking clearly, in the same units. */
        private const val RMS_CEILING = 10f
    }
}