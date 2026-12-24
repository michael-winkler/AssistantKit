package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** The free text of a sentence: what is to be kept, without the words that only ask for it. */
class AssistantContentsTest {

    private val today = LocalDate.of(2026, 9, 18)

    private fun check(vararg cases: Pair<String, String?>, keepsDates: Boolean = false) {
        val wrong = cases.mapNotNull { (sentence, wanted) ->
            val got = AssistantContents.text(sentence, keepsDates, today)
            if (got == wanted) null else "\"$sentence\" -> $got, wanted $wanted"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun `a german reminder leaves its subject`() = check(
        "Erinnere mich morgen um 8 an den Zahnarzt" to "Zahnarzt",
        "Erinnere mich an den Zahnarzt morgen um 8 Uhr" to "Zahnarzt",
        "Erinner mich bitte am Montag um halb acht an die Tabletten" to "Tabletten",
        "Kannst du mich morgen an den Müll erinnern" to "Müll",
        "Vergiss nicht, mich an den Müll zu erinnern" to "Müll",
        "Erinnere mich in 10 Minuten an die Wäsche" to "Wäsche",
        "Erinnere mich an die Wäsche in zehn Minuten" to "Wäsche",
        "Erinnere mich daran, Mama anzurufen" to "Mama anrufen",
        "Erinnere mich morgen daran, Milch zu kaufen" to "Milch kaufen",
        "Erinnere mich daran, dass ich Milch kaufen muss" to "Milch kaufen",
        "Ich muss morgen um 8 zum Zahnarzt, erinnere mich bitte daran" to "Zahnarzt",
        "Erinnerung für morgen um 9 Uhr: Rechnung bezahlen" to "Rechnung bezahlen",
        "Neue Erinnerung Zahnarzt morgen 8 Uhr" to "Zahnarzt",
        "Trag morgen Zahnarzt ein" to "Zahnarzt",
        "erinnere mich morgen um 8 an den geburtstag von anna" to "Geburtstag von anna",
        "ich muss morgen um acht zum zahnarzt erinnere mich daran" to "Zahnarzt",
        "Gib mir Bescheid um fünf, dass ich die Bank anrufe" to "Die Bank anrufen",
        "Lass mich nicht vergessen, Milch zu kaufen heute Abend" to "Milch kaufen",
        "Ich darf morgen die Abgabe nicht vergessen" to "Abgabe"
    )

    @Test
    fun `a note keeps the day that is part of it`() = check(
        "Notiere, dass morgen die Handwerker kommen" to "Morgen die Handwerker kommen",
        "Notiz: Milch und Eier kaufen" to "Milch und Eier kaufen",
        "Schreib auf, dass der Schlüssel unter der Matte liegt" to "Der Schlüssel unter der Matte liegt",
        "Schreib mir bitte Milch kaufen auf" to "Milch kaufen",
        "Notiere die Telefonnummer von Anna" to "Telefonnummer von Anna",
        "Mach eine Notiz Reifen wechseln am Montag" to "Reifen wechseln am Montag",
        "Erstelle eine Notiz „Passwort ändern“" to "Passwort ändern",
        "Schreib eine Notiz mit dem Titel Rezept" to "Rezept",
        "Halt das fest: Zählerstand 4711" to "Zählerstand 4711",
        "Take a note that the key is under the mat" to "The key is under the mat",
        "Write the recipe in a note" to "Recipe",
        keepsDates = true
    )

    @Test
    fun `something is put on a list`() = check(
        "Setz Milch auf die Einkaufsliste" to "Milch",
        "Pack Müll rausbringen auf meine Aufgabenliste" to "Müll rausbringen",
        "Add buy milk to my tasks" to "Buy milk",
        "Füge Rasen mähen als Aufgabe hinzu" to "Rasen mähen",
        "Auf die To-do-Liste Brot backen" to "Brot backen",
        "Ich muss den Pass verlängern, nimm das in die Aufgaben auf" to "Pass verlängern",
        "Ich habe eine Aufgabe für dich, Paket abholen" to "Paket abholen",
        "I need to remember to renew my passport, add it to my tasks" to "Renew my passport",
        "Add eggs to my shopping list" to "Eggs",
        "Dodaj zadzwonić do hydraulika do listy zadań" to "Zadzwonić do hydraulika",
        "Připiš na seznam úkolů starý papír" to "Starý papír"
    )

    @Test
    fun `an english reminder leaves its subject`() = check(
        "Remind me to call mom tomorrow at 8" to "Call mom",
        "Remind me tomorrow at 8 to call mom" to "Call mom",
        "Please remind me about the dentist on Monday" to "Dentist",
        "Can you remind me at 3 pm to water the plants" to "Water the plants",
        "Don't let me forget to pay the rent" to "Pay the rent",
        "Set a reminder for the dentist tomorrow at 9" to "Dentist",
        "Write down buy milk" to "Buy milk",
        "I have to call the bank tomorrow, remind me" to "Call the bank"
    )

    @Test
    fun `polish and czech reminders leave their subject`() = check(
        "Przypomnij mi jutro o 8 o dentyście" to "Dentyście",
        "Przypomnij mi, żeby kupić mleko" to "Kupić mleko",
        "Przypomnij mi jutro kupić mleko" to "Kupić mleko",
        "Zapisz: kupić mleko" to "Kupić mleko",
        "Dodaj notatkę kupić chleb" to "Kupić chleb",
        "Připomeň mi zítra v 8 zubaře" to "Zubaře",
        "Připomeň mi koupit mléko" to "Koupit mléko",
        "Připomeň mi, abych koupil mléko" to "Koupil mléko",
        "Zapiš si koupit chleba" to "Koupit chleba"
    )

    /** Where nothing was said the flow has to ask: a made-up text would be saved by a quick "yes". */
    @Test
    fun `a sentence without content has none`() = check(
        "Erinnere mich" to null,
        "Erinnere mich morgen um 8" to null,
        "Erinnere mich daran" to null,
        "Erstelle eine Erinnerung für morgen um 9" to null,
        "Ich möchte eine Notiz anlegen" to null,
        "Neue Notiz" to null,
        "Create a note" to null,
        "Set a reminder for tomorrow at 9 am" to null,
        "Kannst du mir helfen eine Notiz zu schreiben" to null,
        "Mach das Licht an" to null,
        "Wie spät ist es" to null,
        "Wäre super, wenn du mich später erinnerst" to null,
        "Gib mir nachher eine Erinnerung" to null,
        "Notier dir bitte eine Idee" to null,
        "Merk dir folgendes" to null,
        "Wäre super, wenn du das auf die Liste setzt" to null,
        "It would be great if you could jot this down" to null,
        "Keep that in a note" to null,
        "Wpisz to na listę zadań" to null,
        "Chci si to zapsat, než zapomenu" to null,
        "Dodaj notatkę" to null,
        "Vytvoř poznámku" to null,
        "" to null
    )

    /** A number that is no time belongs to the text, and so does a day that comes round again. */
    @Test
    fun `only a day and a time are taken off`() = check(
        "Erinnere mich morgen an 10 Eier" to "10 Eier",
        "Erinnere mich an 10 Minuten Dehnen" to "10 Minuten Dehnen",
        "Erinnere mich an Müll rausbringen jeden Montag" to "Müll rausbringen jeden Montag",
        "Erinnere mich an die Klausur am Montag" to "Klausur",
        "Erinner mich jeden Abend ans Wasser trinken" to "Wasser trinken, jeden Abend",
        "Remind me every Monday to exercise" to "Exercise, every Monday"
    )

    /** A message is written to somebody: the sentence it would be, not the clause it was said in. */
    @Test
    fun `what is told is written the way they would read it`() = check(
        "Schreib Peter, dass ich im Bus sitze" to "Ich sitze im Bus",
        "Sag Mama, dass ich sie morgen anrufe" to "Ich rufe sie morgen an",
        "Schreib Jonas, dass das Auto fertig ist" to "Das Auto ist fertig",
        "Gib Sabine Bescheid, dass wir später kommen" to "Wir kommen später",
        "Tell Susan I'm on the bus" to "I'm on the bus",
        "Let Mark know that the car is ready" to "The car is ready",
        "Send Susan a message saying we're late" to "We're late",
        "Napisz Oli, że jestem w pociągu" to "Jestem w pociągu",
        "Napiš Petrovi, že jsem ve vlaku" to "Jsem ve vlaku",
        // Who is told, and nothing yet of what.
        "Schreib Peter" to null,
        "Tell Susan" to null,
        "Schreib Peter eine Nachricht" to null
    )

    @Test
    fun `planned for a day needs no list`() = check(
        "Schedule the dentist for Friday" to "Dentist",
        "Put lunch with Mark in for tomorrow at noon" to "Lunch with Mark",
        "Put the bins out" to null
    )

    @Test
    fun `what is missing is the content`() = check(
        "Wir brauchen noch Reis" to "Reis",
        "We're out of rice" to "Rice"
    )

    @Test
    fun `the calendar is where it goes and no part of it`() = check(
        "Trag Chorprobe in den Kalender ein" to "Chorprobe",
        "Trag Chorprobe für Freitag in meinen Kalender ein" to "Chorprobe",
        "Put choir in my calendar" to "Choir",
        "Add choir to the calendar for Friday at five pm" to "Choir",
        "Dodaj próbę chóru do kalendarza" to "Próbę chóru",
        "Přidej zkoušku sboru do kalendáře" to "Zkoušku sboru"
    )

    /** Whoever is told has a name or was named: no reminder and no note, whatever the verb. */
    @Test
    fun `somebody else is told and not the one who speaks`() {
        assertEquals("Sabine", AssistantContents.tellsAnother("Gib Sabine Bescheid", today))
        assertEquals("ihr", AssistantContents.tellsAnother("Schreib ihr, dass sie zurückrufen soll", today))
        assertEquals("Susan", AssistantContents.tellsAnother("Ask Susan when she is coming", today))
        listOf("Gib mir morgen Bescheid", "Let me know at five", "Schreib auf, dass Sabine kommt", "Schreib Milch auf die Liste")
            .forEach { assertEquals(it, null, AssistantContents.tellsAnother(it, today)) }
    }

    /** What was only asked for has no content yet: it is what the operation asks next. */
    @Test
    fun `a new entry is about nothing yet`() {
        listOf("Trag einen Termin ein", "Trag morgen einen Termin ein").forEach { assertEquals(it, null, AssistantContents.asked(it, today = today)) }
        assertEquals("dentist", AssistantContents.asked("Add dentist tomorrow at nine", today = today))
    }

    @Test
    fun `an answer is more than the way its day was said`() {
        fun besides(answer: String) = AssistantContents.besides(answer, today)
        assertEquals("Zahnarzt", besides("morgen um neun, Zahnarzt"))
        assertEquals("Friseur", besides("am Freitag um drei beim Friseur"))
        assertEquals("Ich komme später", besides("dass ich später komme"))
        listOf("ich denke am Freitag", "so gegen elf", "Friday would be good", "in anderthalb Stunden", "acht").forEach { assertEquals(it, null, besides(it)) }
    }

    /** What is dictated may hold an order itself, and stays whole. */
    @Test
    fun `a dictated text is kept whole`() = check(
        "New note: The gym is too expensive, cancel it" to "The gym is too expensive, cancel it",
        "Neue Notiz: Das Fitnessstudio ist zu teuer, kündige es" to "Das Fitnessstudio ist zu teuer, kündige es",
        "Notiz: Der Kurs ist voll, sag ihn ab" to "Der Kurs ist voll, sag ihn ab"
    )
}
