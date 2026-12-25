package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import com.nmd.assistantkit.core.AssistantItself.Topic
import org.junit.Assert.assertEquals
import org.junit.Test

/** What is said to the assistant about itself (see [AssistantItself]) - and what only sounds like it. */
class AssistantItselfTest {

    @Test
    fun peopleAskWhatItIsAndWhatItDoes() {
        says(
            "de", Topic.CAN to "Was kannst du denn so alles?", Topic.CAN to "Hilfe!", Topic.CAN to "Womit kennst du dich aus", Topic.WHO to "Wer bist du eigentlich?",
            Topic.WHO to "Bist du ein echter Mensch?", Topic.LISTENING to "Hörst du mir immer zu?", Topic.DATA to "Was passiert mit meinen Daten?",
            Topic.DATA to "Gibst du meine Daten an jemanden weiter?", Topic.OFFLINE to "Geht das auch ohne Netz?", Topic.VOICE to "Kann ich auch mit dir reden?",
            Topic.UNDO to "Kann man das wieder rückgängig machen?", Topic.LEARNING to "Lernst du eigentlich dazu?", Topic.FORGET to "Vergiss bitte alles, was du über mich weißt",
            Topic.HISTORY to "Wo sind meine alten Gespräche?", Topic.LANGUAGES to "Sprichst du auch Polnisch?"
        )
        says(
            "en", Topic.CAN to "So what can you do for me?", Topic.CAN to "I need help", Topic.WHO to "Who are you?", Topic.WHO to "Are you a real person?", Topic.LISTENING to "Are you always listening?",
            Topic.DATA to "What do you know about me?", Topic.OFFLINE to "Do you need the internet?", Topic.VOICE to "Can I just talk to you?", Topic.UNDO to "Can I undo that?",
            Topic.LEARNING to "Do you learn from me?", Topic.FORGET to "Forget everything you know about me", Topic.HISTORY to "Show me our old chats", Topic.LANGUAGES to "Do you understand Czech?"
        )
        says(
            "pl", Topic.CAN to "Co właściwie potrafisz?", Topic.CAN to "Pomoc", Topic.WHO to "Kim ty jesteś?", Topic.LISTENING to "Czy cały czas mnie słuchasz?", Topic.DATA to "Co o mnie wiesz?",
            Topic.OFFLINE to "Działasz bez internetu?", Topic.VOICE to "Mogę z tobą porozmawiać?", Topic.UNDO to "Czy da się to cofnąć?", Topic.LEARNING to "Czego się nauczyłeś?",
            Topic.FORGET to "Zapomnij wszystko, co o mnie wiesz", Topic.HISTORY to "Gdzie są moje stare rozmowy?", Topic.LANGUAGES to "Mówisz też po niemiecku?"
        )
        says(
            "cs", Topic.CAN to "Co všechno umíš?", Topic.CAN to "Pomoc", Topic.WHO to "Kdo vlastně jsi?", Topic.LISTENING to "Posloucháš mě pořád?", Topic.DATA to "Co o mně víš?",
            Topic.OFFLINE to "Funguješ i bez internetu?", Topic.VOICE to "Můžu s tebou mluvit?", Topic.UNDO to "Dá se to vzít zpátky?", Topic.LEARNING to "Učíš se něco ode mě?",
            Topic.FORGET to "Zapomeň všechno, co o mně víš", Topic.HISTORY to "Kde jsou moje staré rozhovory?", Topic.LANGUAGES to "Mluvíš taky německy?"
        )
    }

    @Test
    fun peopleAreFriendlyAndPeopleGrumble() {
        says("de", Topic.WELLBEING to "Na, wie geht's dir?", Topic.PRAISE to "Du bist echt klasse!", Topic.PRAISE to "Gut gemacht", Topic.WRONG to "So hab ich das nicht gemeint", Topic.WRONG to "Falsch!", Topic.NEW to "Lass uns noch mal von vorn anfangen")
        says("en", Topic.WELLBEING to "Hey, how are you today?", Topic.PRAISE to "You're brilliant", Topic.PRAISE to "Well done!", Topic.WRONG to "That's not what I meant", Topic.WRONG to "You misunderstood me", Topic.NEW to "Let's start over")
        says("pl", Topic.WELLBEING to "Jak się masz?", Topic.PRAISE to "Jesteś świetny", Topic.WRONG to "Nie o to mi chodziło", Topic.NEW to "Zacznijmy od początku")
        says("cs", Topic.WELLBEING to "Jak se máš?", Topic.PRAISE to "Jsi skvělý", Topic.WRONG to "Tak jsem to nemyslela", Topic.NEW to "Začněme znovu")
    }

    @Test
    fun twoThingsInOneSentenceAreBothHeard() {
        says("de", Topic.PRAISE to "Wow, du bist ja richtig clever")
        assertEquals(listOf(Topic.WHO, Topic.CAN), AssistantItself.of("Wer bist du und was kannst du?", "de"))
        // Of a question and a kind word only the question is answered.
        assertEquals(listOf(Topic.CAN), AssistantItself.of("Perfect, thanks! What else can you do?", "en"))
        assertEquals("only one half is about the assistant", NOTHING, AssistantItself.of("Super, und stell noch einen Wecker auf acht", "de"))
    }

    @Test
    fun aSlipOfTheFingerIsForgiven() {
        says("de", Topic.LANGUAGES to "Welche Sparchen kannst du?", Topic.WHO to "Wer hat dich programiert?")
        says("en", Topic.LISTENING to "Are you listenning to me?", Topic.NEW to "New converation")
        // One letter further is somebody else: "I am tired" is said about oneself.
        assertEquals(NOTHING, AssistantItself.of("Jestem zmęczony", "pl"))
        assertEquals(NOTHING, AssistantItself.of("Nudím se", "cs"))
    }

    @Test
    fun whatIsForTheAppStaysWithIt() {
        listOf(
            "Kannst du mir helfen, die Koffer zu packen?", "Kannst du mir einen Wecker stellen?", "Hörst du, stell den Timer auf zehn Minuten", "Was weißt du über meine Bestellung?",
            "Vergiss den Termin am Montag", "Zeig mir den Verlauf meiner Fahrten", "Wie geht es Oma?", "Wer ist morgen dran?", "Trag Englisch um acht ein", "Neue Nachricht an Tim",
            "Das ist falsch, es waren zwölf Euro", "Schreib Lea, dass sie toll ist", "Kein Internet im Büro notieren"
        ).forEach { assertEquals(it, NOTHING, AssistantItself.of(it, "de")) }
        listOf("Can you help me move on Saturday?", "Show my order history", "How do I undo a tight knot?", "What did I spend on Monday?", "Text Jo: you are great", "Learn ten words a day", "Where is my parcel for Ben?")
            .forEach { assertEquals(it, NOTHING, AssistantItself.of(it, "en")) }
        listOf("Zapomnij o spotkaniu we wtorek", "Jak się czuje babcia?", "Nowa wiadomość do Ani").forEach { assertEquals(it, NOTHING, AssistantItself.of(it, "pl")) }
        listOf("Zapomeň na schůzku v úterý", "Jak se má babička?", "Vrátit knihy do knihovny").forEach { assertEquals(it, NOTHING, AssistantItself.of(it, "cs")) }
    }

    @Test
    fun anAppMayHaveItsOwnHelpAndItsOwnHistory() {
        fun index(vararg keywords: String) = AssistantIndex(skills = listOf(AssistantSkillEntry(skill("help"), "Kundendienst", "", keywords.toList())), language = "de")
        assertEquals(listOf(Topic.CAN), AssistantItself.of("Hilfe", index("kundendienst")))
        assertEquals(NOTHING, AssistantItself.of("Hilfe", index("kundendienst", "hilfe")))
        assertEquals(NOTHING, AssistantItself.of("Verlauf öffnen", index("verlauf")))
        // Said to the assistant it is about the assistant, whatever the app is called.
        assertEquals(listOf(Topic.CAN), AssistantItself.of("Kannst du mir helfen?", index("hilfe", "helfen")))
    }

    /** Every language knows every topic - a file that is missing or misspelt would only be silent. */
    @Test
    fun everyLanguageKnowsEveryTopic() {
        for (language in listOf("de", "en", "pl", "cs")) {
            val file = requireNotNull(AssistantItself::class.java.getResource("/com/nmd/assistantkit/assistant-itself-$language.txt"))
            val lines = file.readText().lines().map { it.trim() }
            // What is said to it as to a person has a file of its own, in German so far.
            val topics = Topic.entries.filter { !it.isSocial || it == Topic.WELLBEING || it == Topic.PRAISE && language != "de" }.map { it.name.lowercase() }
            assertEquals(language, topics.toSet() + "between" + "LANGUAGE", lines.filter { it.startsWith('[') }.map { it.trim('[', ']') }.toSet())
            // Written as the words are compared: small, and without the marks above them.
            lines.filterNot { it.isEmpty() || it.startsWith('#') || it.startsWith('[') }
                .forEach { assert(PHRASE.matches(it.replace("LANGUAGE", ""))) { "$language: $it" } }
        }
        assertEquals(NOTHING, AssistantItself.of("Que sais-tu faire ?", "fr"))
    }

    private fun says(language: String, vararg said: Pair<Topic, String>) = said.forEach { (topic, sentence) ->
        assertEquals("$language: $sentence", listOf(topic), AssistantItself.of(sentence, language))
    }

    private fun skill(id: String) = AssistantSkill(
        id = id, titleRes = 0, descriptionRes = 0, keywordsRes = 0, ability = AssistantAbility.OPEN, icon = AssistantIcon("HELP", Icons.Outlined.Star), module = "service"
    )

    private companion object {
        val NOTHING = emptyList<Topic>()
        val PHRASE = Regex("[a-z0-9_/*()…? ]+")
    }
}
