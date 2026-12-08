package com.nmd.assistantkit.core

import android.content.Context
import android.speech.SpeechRecognizer

/**
 * What the assistant can do on **this** device.
 *
 * **Why in one place.** A precondition checked in three places becomes three answers as soon as one
 * of them is forgotten - and what the user then sees is a microphone button that does nothing.
 *
 * **What runs everywhere.** The assistant itself - conversation, suggestions, operations - needs
 * no special device and no network for its understanding. Only speech input below is optional,
 * and where it is missing it is the microphone that disappears, never the help itself.
 */
object AssistantDevice {

    /**
     * Can this device turn speech into text?
     *
     * One question now, not two. It used to ask a second time whether an app answered
     * `ACTION_RECOGNIZE_SPEECH`, because the microphone button fired that intent and opened
     * somebody else's screen. The module records itself now (`AssistantSpeech`), so the only thing
     * that matters is whether the platform has a recognition service to bind to.
     */
    fun hasSpeechInput(context: Context): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)
}