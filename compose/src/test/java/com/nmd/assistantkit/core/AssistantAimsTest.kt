package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a sentence wants done is told by its shape, whatever it is about. */
class AssistantAimsTest {

    private fun assertAims(aim: AssistantAim?, vararg said: Pair<String, String>) =
        said.forEach { (language, sentence) -> assertEquals(sentence, aim, AssistantAims.of(sentence, language)) }

    @Test
    fun aQuestionLooks() = assertAims(
        AssistantAim.LOOK,
        "de" to "Was steht auf der Einkaufsliste?", "de" to "Zeig mir die Fotos vom Zoo", "de" to "Hat Onkel Rudi geschrieben?",
        "en" to "Which bills are still open?", "en" to "Show me the photos from the zoo", "pl" to "Co mam jutro w planach?", "cs" to "Ukaž mi poznámky"
    )

    @Test
    fun anOrderMakes() = assertAims(
        AssistantAim.MAKE,
        "de" to "Schreib auf, dass der Schlüssel unter dem Topf liegt", "de" to "Kannst du mich um sieben wecken", "de" to "Ich brauche einen Wecker für sechs",
        "en" to "Put paint on the shopping list", "en" to "Could you set an alarm for seven", "pl" to "Dodaj farbę do listy", "cs" to "Přidej barvu na seznam"
    )

    @Test
    fun anOrderTakesAway() = assertAims(
        AssistantAim.TAKE,
        "de" to "Lösch die Notiz über den Keller", "de" to "Nimm die Farbe von der Liste", "en" to "Get rid of that reminder", "en" to "Cancel the plumber on Friday",
        "pl" to "Usuń notatkę o piwnicy", "cs" to "Smaž poznámku o sklepě"
    )

    /** What a question remembers was kept once, and is looked for now. */
    @Test
    fun whatWasKeptOnceIsLookedFor() = assertAims(AssistantAim.LOOK, "de" to "Ich hatte mir doch mal die Nummer vom Schlüsseldienst gespeichert")

    @Test
    fun oneMoreIsAskedForWithoutAVerb() {
        assertTrue(AssistantAims.isOne("Einen Wecker bitte", "de"))
        assertTrue(AssistantAims.isOne("One more alarm please", "en"))
        assertFalse(AssistantAims.isOne("Alle Wecker bitte", "de"))
    }

    @Test
    fun whatIsNewStandsInFront() {
        fun isNew(said: String) = AssistantAims.isHeadedNew(AssistantEngine.tokenize(said), "de")
        assertTrue(isNew("Neue Notiz Heizung entlüften"))
        assertTrue(isNew("New task clean the gutters"))
        assertFalse(isNew("Neue Nachrichten von Tom"))
        // The first says what is written down, the others speak of what is there already.
        assertTrue(isNew("Notiz Drucker druckt nicht"))
        assertFalse(isNew("Termin Friseur nicht absagen"))
        assertFalse(isNew("Notiz Drucker nicht löschen"))
    }

    @Test
    fun theWayToSomethingIsNoOrder() {
        assertTrue(AssistantAims.isWay("Wie lösche ich eine Notiz?", "de"))
        assertTrue(AssistantAims.isWay("How do I get candle wax out of a tablecloth?", "en"))
        assertFalse(AssistantAims.isWay("Wie viele Notizen habe ich?", "de"))
    }

    @Test
    fun aRemarkWantsNothing() {
        fun isRemark(said: String) = AssistantAims.isRemark(AssistantEngine.tokenize(said))
        assertTrue(isRemark("Das ist aber wenig"))
        assertFalse(isRemark("Lösch das"))
    }

    @Test
    fun whatIsDoneIsTold() {
        fun isDone(said: String) = AssistantAims.isDone(AssistantEngine.tokenize(said))
        assertTrue(isDone("Hab ich schon gemacht"))
        assertTrue(isDone("Already done"))
        assertFalse(isDone("Hab ich das schon gemacht?"))
    }

    @Test
    fun whatIsToBeKeptNamesNothing() {
        assertFalse("termin" in AssistantAims.heads("Erinnere mich an den Termin", "de"))
        assertTrue("termin" in AssistantAims.heads("Trag einen Termin ein", "de"))
    }

    @Test
    fun oneSpeaksOfOneselfOrTellsWhatOneDoes() {
        assertTrue(AssistantAims.isOwn("Hat mein Bruder mir geschrieben", "de"))
        assertFalse(AssistantAims.isOwn("Sag mir, wer das Rad erfunden hat", "de"))
        assertTrue(AssistantAims.isTold("Ich gehe nach der Schule schwimmen", "de"))
        assertFalse(AssistantAims.isTold("Geh mit mir die Liste durch", "de"))
    }

    /** The verb is that of an order, and it means the opposite of one. */
    @Test
    fun whatIsToStay() {
        fun stays(language: String, vararg said: String) = said.forEach { assertTrue(it, AssistantAims.isToStay(it, language)) }
        stays("de", "Den Wecker brauch ich, bitte nicht ausschalten", "Lösch die Notiz nicht", "Sag den Friseur bitte nicht ab", "Lösch keine Notizen", "Die Notiz kann nicht weg")
        stays("en", "I need that alarm, don't turn it off", "I'm not going to cancel the haircut", "Please never delete my notes")
        stays("pl", "Nie wyłączaj budzika", "Nie usuwaj notatki")
        stays("cs", "Nevypínej budík", "Nemaž poznámku")
        fun goes(language: String, vararg said: String) = said.forEach { assertFalse(it, AssistantAims.isToStay(it, language)) }
        goes("de", "Ich will die Notiz nicht mehr, lösch sie", "Ich schaffe es nicht bitte absagen", "Weck mich morgen nicht", "Vergiss nicht, den Friseur abzusagen")
        goes("en", "I don't need the alarm, turn it off", "Can't you just cancel it", "Don't forget to cancel the haircut")
    }

    /** "Vergiss" takes something away, and with a "nicht" behind it the opposite. */
    @Test
    fun whatIsNotToBeForgottenIsKept() {
        assertAims(AssistantAim.MAKE, "de" to "Vergiss den Friseur am Montag nicht", "de" to "Vergiss mir ja nicht die Wäsche")
        assertAims(AssistantAim.TAKE, "de" to "Vergiss den Friseur, ich gehe nicht hin")
    }

    /** What goes on a list may be anything, a cancellation as well. */
    @Test
    fun whatIsPutOnAListStaysThere() {
        assertAims(AssistantAim.MAKE, "en" to "Put cancel the magazine on my list", "de" to "Nimm Friseur am Montag in den Kalender", "de" to "Nimm Reis auf die Liste")
        assertAims(AssistantAim.TAKE, "de" to "Nimm den Friseur aus dem Kalender", "de" to "Nimm Reis von der Liste")
    }

    /** Not to be put down or sent is said of the doing. What is to be said may have any "no" in it. */
    @Test
    fun whatIsNotToBeDoneIsUnwanted() {
        fun unwanted(language: String, vararg said: String) = said.forEach { assertTrue(it, AssistantAims.isUnwanted(it, language)) }
        fun wanted(language: String, vararg said: String) = said.forEach { assertFalse(it, AssistantAims.isUnwanted(it, language)) }
        unwanted("de", "Schick ihr nichts", "bloß nichts eintragen", "Bitte nicht aufschreiben", "schreib das nicht")
        unwanted("en", "don't add anything", "please don't send it")
        unwanted("pl", "nie zapisuj tego", "nie wysyłaj mu nic")
        unwanted("cs", "nic neposílej", "nezapisuj to")
        wanted("de", "Erinner mich nicht mehr daran", "Schreib Anna ich komme heute nicht", "Sag ihr, sie soll nichts schicken", "Trag ein, dass ich nicht da bin", "Setz Mehl auf die Liste")
        wanted("en", "don't send it, show me the list", "Tell Fred, he should not send it", "Add flour", "don't add flour, add sugar", "can't you add it?")
        wanted("cs", "Napiš Petrovi, že nejedu", "Zapiš neděli")
    }

    /** A plain "no" to being shown something is one, and whoever cannot see a thing wants to. */
    @Test
    fun whatIsNotToBeShownIsUnwanted() {
        fun unwanted(language: String, vararg said: String) = said.forEach { assertTrue(it, AssistantAims.isUnwanted(it, language)) }
        fun wanted(language: String, vararg said: String) = said.forEach { assertFalse(it, AssistantAims.isUnwanted(it, language)) }
        unwanted("de", "Öffne jetzt nicht den Kalender", "Zeig mir bloß keine Nachrichten", "Nicht die Notizen aufmachen", "Ruf Oma nicht an", "Mach das Licht nicht an")
        unwanted("en", "Don't open the notes", "please don't show me the messages now", "I don't want to see my photos")
        unwanted("pl", "Nie otwieraj kalendarza", "Nie pokazuj mi wiadomości", "Nie włączaj trybu ciemnego")
        unwanted("cs", "Neotvírej poznámky", "Neukazuj mi kalendář", "Nezapínej tichý režim")
        wanted("de", "Ich kann meine Termine nicht sehen", "Zeig mir keine erledigten Aufgaben", "Zeig mir was ich noch nicht erledigt habe", "Ruf nicht Oma an, sondern Opa", "Ich sehe meine Fotos nicht", "Stell den Wecker nicht vor sieben")
        wanted("en", "I can't see my messages", "I don't see my photos", "Don't open the notes, open the calendar", "Show me what I haven't done yet", "Don't let me forget to open the window")
        wanted("pl", "Nie daj mi zapomnieć o praniu", "Nie widzę swoich zdjęć")
        wanted("cs", "Ukaž mi neděli", "Nevidím svoje fotky", "Nenech mě zapomenout otevřít okno")
    }

    @Test
    fun whatIsToGoOnBeingThereIsHeld() {
        listOf("die will ich alle behalten", "lass ihn ruhig an", "keep all of it", "just let it run", "leave it on", "niech sobie działa", "nech ji běžet", "zostaw wszystkie")
            .forEach { assertTrue(it, AssistantAims.isHeld(it)) }
        listOf("das muss ich nicht behalten", "lass das weg", "lass uns gehen", "let me see it", "mach ihn an").forEach { assertFalse(it, AssistantAims.isHeld(it)) }
    }
}
