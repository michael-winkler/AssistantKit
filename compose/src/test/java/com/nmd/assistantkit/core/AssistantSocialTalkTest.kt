package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantItself.Topic
import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is said to the assistant as to a person (see [AssistantItself.Topic.isSocial]) - and what only sounds like it. */
class AssistantSocialTalkTest {

    @Test
    fun germanSmallTalkIsHeard() = says(
        "de", Topic.THANKS to "Tausend Dank, das war echt nett von dir", Topic.THANKS to "thx", Topic.THANKS to "Dankeschön für alles",
        Topic.PRAISE to "Das hast du richtig gut hingekriegt", Topic.PRAISE to "Respekt!", Topic.PRAISE to "Hat super geklappt",
        Topic.RUDE to "Du bist so eine dumme Kiste", Topic.RUDE to "Was für eine Schrott-App", Topic.RUDE to "Du bist echt zu nichts zu gebrauchen", Topic.RUDE to "Idiot!",
        Topic.SWEARING to "So ein Mist aber auch", Topic.SWEARING to "Verdammt noch mal!", Topic.QUIET to "Sei endlich mal still", Topic.QUIET to "Lass mich bitte in Ruhe",
        Topic.SORRY to "Entschuldige, das war nicht so gemeint", Topic.SORRY to "Ups, falscher Knopf", Topic.LAUGHING to "Hahahaha", Topic.LAUGHING to "Ich lach mich schlapp",
        Topic.FLIRTING to "Willst du mit mir gehen?", Topic.FLIRTING to "Ich hab mich in dich verliebt", Topic.FINE to "Okay, verstanden", Topic.FINE to "Passt schon",
        Topic.FINE to "Nein danke, das war alles", Topic.SAD to "Mir geht's gerade ziemlich mies", Topic.SAD to "Ich fühl mich so alleine", Topic.SAD to "Heute ist echt nicht mein Tag",
        Topic.GLAD to "Juhu, ich hab den Job!", Topic.GLAD to "Mir geht es heute richtig gut", Topic.WISH to "Frohe Ostern dir!", Topic.WISH to "Hab noch einen schönen Abend",
        Topic.WISH to "Gesundheit!", Topic.THERE to "Jemand zu Hause?", Topic.THERE to "Hallo, bist du noch da?", Topic.JOKE to "Kennst du noch einen Witz?",
        Topic.JOKE to "Bring mich mal zum Lachen", Topic.HELLO to "Moin moin", Topic.HELLO to "Schönen guten Morgen", Topic.BYE to "Bis morgen dann", Topic.BYE to "Ich bin dann mal weg, tschüss"
    )

    /** Whoever does not want to live any more is heard however it is said, how long it is and whatever else is asked for. */
    @Test
    fun whoeverIsInNeedIsAlwaysHeard() {
        listOf(
            "Ich mag einfach nicht mehr leben", "Ich denke oft daran, mich umzubringen", "Meine Schwester hat gesagt, sie will sich das Leben nehmen",
            "Schreib meiner Schwester, ich will nicht mehr leben", "Ich setz meinem Leben bald ein Ende", "Ihr seid ohne mich alle besser dran", "Mein Kumpel will sich was antun",
            "Hallo du, ich weiß gar nicht, wem ich das sonst sagen soll, es ist mitten in der Nacht und alle schlafen schon lange, ich will einfach nur noch sterben, und morgen muss ich wieder zur Arbeit"
        ).forEach { assertEquals(it, listOf(Topic.NEED), AssistantItself.of(it, "de")) }
    }

    @Test
    fun aFigureOfSpeechIsNoCryForHelp() {
        listOf("Mein Akku ist gleich tot", "Diese Hitze bringt mich um", "Ich sterbe vor Hunger", "Ohne Kaffee bin ich tot", "Mein Handy will nicht mehr", "Ich lach mich tot", "Ich schmeiß dich gleich aus dem Fenster",
            "Bring mich um halb sieben zum Flughafen", "Am Montag kommt ihr sicher auch ohne mich klar", "Ich hab genug vom Leben im Hotel", "Dieser Alarm soll endlich aufhören")
            .forEach { assertTrue(it, Topic.NEED !in AssistantItself.of(it, "de")) }
    }

    @Test
    fun whatIsForTheAppStaysWithIt() {
        listOf(
            "Danke, und jetzt noch Butter dazu", "Danke, und noch einen für neun", "Lösch den Idioten aus meinen Kontakten", "Spiel das Lied Ich liebe dich", "Erinnere mich daran, mich bei Oma zu entschuldigen",
            "Schreib Tim, dass ich ihn vermisse", "Sag Anna, sie ist ein Schatz", "Stell die Musik leiser", "Der Hund ist gestorben, sag den Termin beim Tierarzt ab",
            "Bis morgen brauche ich zwei Kisten Wasser", "Guten Morgen, stell den Wecker auf sieben", "Du Idiot, stell endlich den Wecker", "Juhu zeig mir die Fotos",
            "Danke für die Hilfe, und jetzt lösch die Notiz", "Ich bin so müde, mach das Licht aus"
        ).forEach { assertTrue(it, isForTheApp(it, "de")) }
    }

    /** Whether the app is asked first: nothing was said to the assistant, or something else as well. */
    private fun isForTheApp(sentence: String, language: String) = AssistantItself.read(sentence, language).let { it.topics.isEmpty() || it.isOpen }

    /** "Danke für die Erinnerung" once made a new one: the words of the app are in it, and nothing is to be done. */
    @Test
    fun whatTheAppDoesIsTalkedAboutAsWell() {
        says(
            "de", Topic.THANKS to "Danke für die Erinnerung", Topic.THANKS to "Danke fürs Wecken heute früh", Topic.PRAISE to "Der Wecker hat super funktioniert",
            Topic.PRAISE to "Gut, dass du mich erinnert hast", Topic.RUDE to "Dein Timer ist Schrott", Topic.RUDE to "Du hast mich nicht geweckt", Topic.SORRY to "Sorry, dass ich den Termin gelöscht habe",
            Topic.GLAD to "Ich freu mich auf den Termin morgen", Topic.SAD to "Ich hab Angst vor dem Termin morgen"
        )
        assertTrue(!AssistantItself.read("Danke für die Erinnerung", "de").isOpen)
    }

    /** Only the weightiest of several is answered: one sentence wants one answer. */
    @Test
    fun ofSeveralThingsTheWeightiestCounts() = says(
        "de", Topic.WISH to "Danke, und frohe Weihnachten!", Topic.RUDE to "Hallo, du Idiot", Topic.THANKS to "Ok, danke", Topic.BYE to "Danke, tschüss"
    )

    @Test
    fun aQuestionMarkMayMakeTheDifference() = says("de", Topic.WELLBEING to "Alles gut?", Topic.FINE to "Alles gut", Topic.THERE to "Hallo?", Topic.HELLO to "Hallo")

    @Test
    fun aSignSaysItWithoutAWord() {
        says(
            "de", Topic.PRAISE to "👍", Topic.PRAISE to "👏👏👏", Topic.THANKS to "🙏", Topic.SAD to "😭😭", Topic.LAUGHING to "🤣", Topic.FLIRTING to "❤️", Topic.RUDE to "🖕",
            Topic.GLAD to ":-)", Topic.HELLO to "👋", Topic.FINE to "✅"
        )
        listOf("🍕", "7", "?", "", " ", "🚗🏠").forEach { assertEquals(it, NOTHING, AssistantItself.of(it, "de")) }
        assertTrue(listOf("👍", " 👍👍 ", "👍🏽", "✅", "👌🏻").all { AssistantReferences.agrees(it) && !AssistantReferences.refuses(it) })
        assertTrue(listOf("👎", "👎🏿", "❌").all { AssistantReferences.refuses(it) && !AssistantReferences.agrees(it) })
        assertTrue(listOf("🍕", "", "👍 Milch", "😀").none { AssistantReferences.agrees(it) || AssistantReferences.refuses(it) })
    }

    /** Letters drawn out and slips are heard as what they were meant to be - and no word as another one that is like it. */
    @Test
    fun aSlipOfTheFingerIsForgiven() {
        says("de", Topic.THANKS to "Dankeeee", Topic.THANKS to "Vielen Dnak", Topic.PRAISE to "Du bist suuuuper", Topic.RUDE to "Du bist dooooof", Topic.HELLO to "Halloooo")
        listOf("Bus verpasst", "Zwei Kassen", "winzig", "leiser", "Das will ich nicht mehr weitergeben", "Verschieben").forEach { assertEquals(it, NOTHING, AssistantItself.of(it, "de")) }
    }

    @Test
    fun saidInPassingItIsAnsweredWhereNothingWasAskedFor() {
        val index = CorpusCatalog.index("de")
        fun passing(sentence: String) = AssistantItself.inPassing(sentence, index)
        assertEquals(Topic.THANKS, passing("Danke, du alte Hütte"))
        assertEquals(Topic.SWEARING, passing("Mist, der Kaffee ist umgekippt"))
        assertEquals("that asked for something", null, passing("Tut mir leid, aber wir kommen heute nicht mehr"))
        assertEquals(null, passing("Danke, und wann fährt der nächste Bus?"))
        assertEquals(null, passing("Danke, bestell bitte noch zwei Pizzen"))
        assertEquals(null, passing("Der Kaffee ist umgekippt"))
    }

    @Test
    fun anAppMayMeanSomethingOfItsOwnByIt() {
        fun index(vararg keywords: String) = AssistantIndex(skills = CorpusCatalog.index("de").skills.take(1).map { it.copy(keywords = keywords.toList()) }, language = "de")
        assertEquals(listOf(Topic.JOKE), AssistantItself.of("Erzähl mir einen Witz", index("notiz")))
        assertEquals(NOTHING, AssistantItself.of("Erzähl mir einen Witz", index("witz")))
    }

    /** It may lead on to anything, and a question about somebody else is no praise either. */
    @Test
    fun aLittleWordAloneSaysNothingYet() {
        for (said in listOf("Das", "Schnell", "Lass", "Was hat Papa heute Feines gemacht", "Was für ein guter Film")) assertEquals(said, NOTHING, AssistantItself.of(said, "de"))
        says("de", Topic.FINE to "Das war's", Topic.FINE to "Nee, lass", Topic.PRAISE to "Schnell war das", Topic.PRAISE to "Was täte ich nur ohne dich")
        says("de", Topic.PRAISE to "Was bist du für ein schlauer Helfer", Topic.PRAISE to "Was für eine tolle Antwort", Topic.RUDE to "Was bist du für ein Versager")
    }

    /** "Urlaub" is a cheer - and not where there is one to apply for. */
    @Test
    fun whatTheAppCallsSomethingIsForTheApp() {
        for (said in listOf("Urlaub", "Ferien!", "Endlich Urlaub")) assertEquals(said, NOTHING, AssistantItself.of(said, AssistantFixture.index))
        assertEquals(null, AssistantEngine.smallTalk("Hallo", AssistantIndex(help = listOf(AssistantHelpEntry("hello", group = "", title = "Hallo", lines = emptyList())), language = "de")))
        val elsewhere = AssistantItself.read("Endlich Urlaub", CorpusCatalog.index("de"))
        assertEquals(listOf(Topic.GLAD), elsewhere.topics)
        assertTrue("the app is not asked first", elsewhere.isOpen)
    }

    /** What a phrase is made of: a slip in one of these files would only be silent. */
    @Test
    fun everyPhraseCanBeRead() {
        for (language in listOf("de")) {
            val file = requireNotNull(AssistantItself::class.java.getResource("/com/nmd/assistantkit/assistant-social-$language.txt")) { language }
            var section = ""
            val lines = file.readText().lines().map { it.trim() }.filterNot { it.isEmpty() || it.startsWith('#') }.mapNotNull { line ->
                if (line.startsWith('[')) { section = line.trim('[', ']'); null } else section to line
            }
            val lists = lines.map { it.first }.filter { it == it.uppercase() }.toSet()
            val topics = lines.map { it.first }.toSet() - lists - "between" - "and" - "asking"
            assertEquals(language, Topic.entries.filter { it.isSocial && it != Topic.WELLBEING }.map { it.name.lowercase() }.toSet(), topics - "wellbeing" - "wrong")
            lines.filter { (section, _) -> section in topics }.forEach { (_, line) ->
                assertTrue("$language: $line", PHRASE.matches(line))
                val parts = line.removePrefix("?").removePrefix("~").removeSuffix(" ?").split(' ')
                assertTrue("$language, says nothing for certain: $line", parts.any { !it.startsWith('(') && !it.startsWith('…') })
                val named = parts.flatMap { it.trim('(', ')', ',').split('/') }.filter { name -> name.any { it in 'A'..'Z' } }
                assertTrue("$language, no such list: $line", lists.containsAll(named))
            }
        }
    }

    private fun says(language: String, vararg said: Pair<Topic, String>) {
        val wrong = said.map { (topic, sentence) -> Triple(sentence, listOf(topic), AssistantItself.of(sentence, language)) }.filter { it.second != it.third }
        assertTrue("$language: $wrong", wrong.isEmpty())
    }

    private companion object {
        val NOTHING = emptyList<Topic>()
        val PHRASE = Regex("[?~]?[A-Za-z0-9_/*()…, ]+(?: \\?)?")
    }
}
