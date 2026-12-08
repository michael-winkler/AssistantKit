package com.nmd.assistantkit.core

/**
 * A sentence that asks for nothing and is still owed an answer - see [AssistantEngine.smallTalk].
 *
 * Three kinds, because they want three different answers. "Gute Nacht" was answered "Hallo!"
 * on a device: the greeting rule took every polite sentence for a hello.
 */
enum class AssistantSmallTalk {

    /** "Hallo", "Guten Morgen" - answered with the greeting of the time of day. */
    GREETING,

    /** "Tschüss", "Gute Nacht", "Schönes Wochenende" - answered with a goodbye. */
    FAREWELL,

    /** "Danke", "Super, danke dir" - answered with "Gern geschehen". */
    THANKS
}