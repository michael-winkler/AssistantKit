package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.corpus.CorpusCatalog.APPOINTMENT_CREATE
import com.nmd.assistantkit.corpus.CorpusCatalog.APPOINTMENT_NEXT
import com.nmd.assistantkit.corpus.CorpusCatalog.CALENDAR
import com.nmd.assistantkit.corpus.CorpusCatalog.CONTACTS
import com.nmd.assistantkit.corpus.CorpusCatalog.CONTACT_CALL
import com.nmd.assistantkit.corpus.CorpusCatalog.DARK_MODE
import com.nmd.assistantkit.corpus.CorpusCatalog.NOTES
import com.nmd.assistantkit.corpus.CorpusCatalog.NOTE_COUNT
import com.nmd.assistantkit.corpus.CorpusCatalog.NOTE_CREATE
import com.nmd.assistantkit.corpus.CorpusCatalog.NOTE_SEARCH
import com.nmd.assistantkit.corpus.CorpusCatalog.REMINDERS
import com.nmd.assistantkit.corpus.CorpusCatalog.REMINDER_CLEAR
import com.nmd.assistantkit.corpus.CorpusCatalog.REMINDER_CREATE
import com.nmd.assistantkit.corpus.CorpusCatalog.SETTINGS
import com.nmd.assistantkit.corpus.CorpusCatalog.TASKS
import com.nmd.assistantkit.corpus.CorpusCatalog.TASK_CREATE
import com.nmd.assistantkit.corpus.CorpusCatalog.TASK_OPEN

/**
 * Sentences nobody wrote into the catalogue, and what each one means.
 *
 * **What it measures.** The keywords of [CorpusCatalog] match by construction. These sentences are
 * the opposite: how people actually put it - other verbs, word order, inflection, typos, filler,
 * a time in the middle. The share that lands is the figure an improvement of the core has to raise
 * and must never lower (`AssistantCorpusTest`, skill `improve-matching`).
 *
 * **How to extend it.** A sentence the assistant got wrong goes here with the id it means, in the
 * category it shows. Failing at first is the point - it is a finding, not a broken test. The fix
 * is general (a verb group, a rule of the matcher, a word of the library's strings), never the
 * sentence copied into [CorpusCatalog]'s keywords: those stand for what a host writes, and a host
 * does not write its users' sentences.
 *
 * [NO_ACTION] marks a sentence that must not act at all - noise or a question from outside the app.
 */
internal object CorpusCases {

    /** Expected for a sentence the assistant must not carry out. */
    const val NO_ACTION = "-"

    data class Case(val sentence: String, val expected: String)

    /** One group of sentences, measured and floored on its own. */
    data class Category(val key: String, val language: String, val title: String, val cases: List<Case>)

    private infix fun String.to(expected: String) = Case(this, expected)

    val ALL: List<Category> by lazy {
        listOf(
            Category("de_phrasing", "de", "Alltagssätze", dePhrasing),
            Category("de_time", "de", "Mit Zeitangabe", deTime),
            Category("de_spoken", "de", "Gesprochen, mit Füllwörtern", deSpoken),
            Category("de_typo", "de", "Tippfehler und ohne Umlaute", deTypo),
            Category("de_open", "de", "Nur öffnen", deOpen),
            Category("de_noise", "de", "Nichts tun: Rauschen und Fremdes", deNoise),
            Category("de_negated_other", "de", "Verneint, aber etwas anderes", deNegatedOther),
            Category("en_phrasing", "en", "English", enPhrasing),
            Category("en_noise", "en", "English: do nothing", enNoise),
            Category("pl_phrasing", "pl", "Polski", plPhrasing),
            Category("cs_phrasing", "cs", "Čeština", csPhrasing)
        )
    }

    private val dePhrasing = listOf(
        "Schreib mir das bitte auf" to NOTE_CREATE,
        "Ich möchte eine Notiz machen" to NOTE_CREATE,
        "Mach mir eine neue Notiz" to NOTE_CREATE,
        "Halte das für mich fest" to NOTE_CREATE,
        "Kannst du dir was notieren" to NOTE_CREATE,
        "Wie viele Notizen hab ich eigentlich" to NOTE_COUNT,
        "Zähl mal meine Notizen" to NOTE_COUNT,
        "Wie viele Einträge sind in meinen Notizen" to NOTE_COUNT,
        "Such in meinen Notizen nach Einkauf" to NOTE_SEARCH,
        "Wo ist meine Notiz zum Urlaub" to NOTE_SEARCH,
        "Wo ist die Notiz mit dem Rezept" to NOTE_SEARCH,
        "Finde meine Notiz über das Auto" to NOTE_SEARCH,
        "Finde die Notiz mit dem Passwort für das WLAN" to NOTE_SEARCH,
        "Erinnere mich ans Bezahlen der Rechnung" to REMINDER_CREATE,
        "Vergiss nicht, mich an den Müll zu erinnern" to REMINDER_CREATE,
        "Ich brauche eine Erinnerung" to REMINDER_CREATE,
        "Stell mir eine Erinnerung" to REMINDER_CREATE,
        "Lösch alle meine Erinnerungen" to REMINDER_CLEAR,
        "Weg mit den Erinnerungen" to REMINDER_CLEAR,
        "Entferne sämtliche Erinnerungen" to REMINDER_CLEAR,
        "Trag einen Termin beim Zahnarzt ein" to APPOINTMENT_CREATE,
        "Ich hab einen neuen Termin" to APPOINTMENT_CREATE,
        "Mach einen Termin mit Peter aus" to APPOINTMENT_CREATE,
        "Leg einen Termin an" to APPOINTMENT_CREATE,
        "Was ist mein nächster Termin" to APPOINTMENT_NEXT,
        "Hab ich gleich einen Termin" to APPOINTMENT_NEXT,
        "Was steht heute noch an" to APPOINTMENT_NEXT,
        "Was steht diese Woche noch an" to APPOINTMENT_NEXT,
        "Was kommt als Nächstes" to APPOINTMENT_NEXT,
        "Setz das auf meine Aufgabenliste" to TASK_CREATE,
        "Zeig mir die To-do-Liste" to TASKS,
        "Notiz-Buch öffnen" to NOTES,
        "Setz Brot kaufen auf die Aufgabenliste" to TASK_CREATE,
        "Nimm das Einkaufen als Aufgabe auf" to TASK_CREATE,
        "Neues Todo anlegen" to TASK_CREATE,
        "Ich muss noch das Auto waschen, nimm das als Aufgabe auf" to TASK_CREATE,
        "Erstelle eine Aufgabe" to TASK_CREATE,
        "Was ist noch zu tun" to TASK_OPEN,
        "Welche Aufgaben sind noch offen" to TASK_OPEN,
        "Was hab ich noch nicht erledigt" to TASK_OPEN,
        "Was steht auf meiner Liste" to TASK_OPEN,
        "Ruf Mama an" to CONTACT_CALL,
        "Ich will Peter anrufen" to CONTACT_CALL,
        "Telefonier mit dem Büro" to CONTACT_CALL,
        "Wähl die Nummer von Anna" to CONTACT_CALL,
        "Mach das dunkle Design an" to DARK_MODE,
        "Schalte den Nachtmodus ein" to DARK_MODE,
        "Die App soll dunkel sein" to DARK_MODE,
        "Dark Mode aus" to DARK_MODE,
        "Schreib dir auf, dass ich Milch kaufen muss" to NOTE_CREATE,
        "Mach mal eine Notiz" to NOTE_CREATE,
        "Ich möchte mir etwas notieren" to NOTE_CREATE,
        "Kannst du das notieren" to NOTE_CREATE,
        "Neue Notiz bitte" to NOTE_CREATE,
        "Notiere: Reifen wechseln" to NOTE_CREATE,
        "Wie viele Notizen habe ich eigentlich" to NOTE_COUNT,
        "Wieviele Notizen sind gespeichert" to NOTE_COUNT,
        "Such in meinen Notizen nach Rezept" to NOTE_SEARCH,
        "Geh zu den Notizen" to NOTES,
        "Erinner mich daran die Mama anzurufen" to REMINDER_CREATE,
        "Vergiss nicht mich an die Tabletten zu erinnern" to REMINDER_CREATE,
        "Erinnerungen bitte alle weg" to REMINDER_CLEAR,
        "Zeig mir die Erinnerungen" to REMINDERS,
        "Welche Erinnerungen habe ich" to REMINDERS,
        "Neuen Termin anlegen" to APPOINTMENT_CREATE,
        "Was habe ich heute noch" to APPOINTMENT_NEXT,
        "Wann muss ich als nächstes wo sein" to APPOINTMENT_NEXT,
        "Habe ich heute noch Termine" to APPOINTMENT_NEXT,
        "Was steht heute an" to APPOINTMENT_NEXT,
        "Wann ist das nächste Meeting" to APPOINTMENT_NEXT,
        "Öffne den Kalender" to CALENDAR,
        "Kalender" to CALENDAR,
        "Zeig mir meine Termine" to CALENDAR,
        "Ich muss noch die Steuer machen, setz das auf die Liste" to TASK_CREATE,
        "Neue Aufgabe: Fenster putzen" to TASK_CREATE,
        "Füge eine Aufgabe hinzu" to TASK_CREATE,
        "Pack Wäsche waschen auf meine Todo Liste" to TASK_CREATE,
        "Erstell mir ein Todo" to TASK_CREATE,
        "Was muss ich heute noch machen" to TASK_OPEN,
        "Was habe ich noch nicht erledigt" to TASK_OPEN,
        "Gibt es offene Aufgaben" to TASK_OPEN,
        "Meine Aufgaben anzeigen" to TASKS,
        "Aufgabenliste öffnen" to TASKS,
        "Ruf Peter an" to CONTACT_CALL,
        "Ich will meine Mutter anrufen" to CONTACT_CALL,
        "Kannst du Tom anrufen" to CONTACT_CALL,
        "Wähl die Nummer von Lisa" to CONTACT_CALL,
        "Telefoniere mit dem Chef" to CONTACT_CALL,
        "Zeig mir meine Kontakte" to CONTACTS,
        "Öffne das Telefonbuch" to CONTACTS,
        "Adressbuch" to CONTACTS,
        "Schalte den Dunkelmodus ein" to DARK_MODE,
        "Mach es dunkel" to DARK_MODE,
        "Dunkles Design aktivieren" to DARK_MODE,
        "Nachtmodus an" to DARK_MODE,
        "Öffne die Einstellungen" to SETTINGS,
        "Wo sind die Einstellungen" to SETTINGS,
        "Ich will etwas einstellen" to SETTINGS
    )

    private val deTime = listOf(
        "Erinnere mich morgen um 9 an den Arzt" to REMINDER_CREATE,
        "In zwei Stunden an die Wäsche erinnern" to REMINDER_CREATE,
        "Am Freitag an Geburtstag von Lisa erinnern" to REMINDER_CREATE,
        "Erinnerung für heute Abend um acht" to REMINDER_CREATE,
        "Termin am Montag um 10 Uhr eintragen" to APPOINTMENT_CREATE,
        "Nächste Woche Dienstag Friseur eintragen" to APPOINTMENT_CREATE,
        "Morgen Zahnarzt eintragen" to APPOINTMENT_CREATE,
        "Am Montag Elternabend eintragen" to APPOINTMENT_CREATE,
        "Am 3. März habe ich einen Termin beim Arzt" to APPOINTMENT_CREATE,
        "Was habe ich morgen für Termine" to APPOINTMENT_NEXT,
        "Hab ich heute Nachmittag was vor" to APPOINTMENT_NEXT,
        "Bis Freitag muss die Steuer fertig sein, als Aufgabe" to TASK_CREATE,
        "Erinnere mich morgen um acht an den Müll" to REMINDER_CREATE,
        "Kannst du mich in einer Stunde erinnern" to REMINDER_CREATE,
        "Stell mir eine Erinnerung für Freitag" to REMINDER_CREATE,
        "Trag morgen um 10 einen Termin beim Arzt ein" to APPOINTMENT_CREATE,
        "Ich habe am Freitag einen Termin, trag ihn ein" to APPOINTMENT_CREATE,
        "Mach mir einen Termin für Dienstag" to APPOINTMENT_CREATE,
        "Plane ein Treffen mit Anna am Montag" to APPOINTMENT_CREATE,
        "Termin am 12. März eintragen" to APPOINTMENT_CREATE
    )

    private val deSpoken = listOf(
        "äh ja also schreib mal ne notiz" to NOTE_CREATE,
        "hey kannst du mich bitte morgen früh erinnern" to REMINDER_CREATE,
        "okay dann ruf doch mal den Peter an" to CONTACT_CALL,
        "ähm was hab ich denn heute noch so für termine" to APPOINTMENT_NEXT,
        "jo neue aufgabe einkaufen gehen" to TASK_CREATE,
        "sag mal wie viele notizen hab ich denn" to NOTE_COUNT,
        "ja bitte einmal den dunkelmodus" to DARK_MODE,
        "mach mal die einstellungen auf" to SETTINGS
    )

    private val deTypo = listOf(
        "Notitz anlegen" to NOTE_CREATE,
        "neue notizz" to NOTE_CREATE,
        "Erinerung anlegen" to REMINDER_CREATE,
        "erinner mich morgn" to REMINDER_CREATE,
        "Termien eintragen" to APPOINTMENT_CREATE,
        "naechster termin" to APPOINTMENT_NEXT,
        "Aufgabe anlgen" to TASK_CREATE,
        "offene aufgabn" to TASK_OPEN,
        "Einstelungen" to SETTINGS,
        "Kontackte" to CONTACTS,
        "loesch alle erinnerungen" to REMINDER_CLEAR,
        "nachtmodus einschalten" to DARK_MODE
    )

    private val deOpen = listOf(
        "Zeig mir meine Notizen" to NOTES,
        "Notizen öffnen" to NOTES,
        "Meine Erinnerungen" to REMINDERS,
        "Zeig die Erinnerungen" to REMINDERS,
        "Kalender öffnen" to CALENDAR,
        "Zeig mir den Kalender" to CALENDAR,
        "Aufgabenliste anzeigen" to TASKS,
        "Geh zu den Aufgaben" to TASKS,
        "Adressbuch öffnen" to CONTACTS,
        "Zeig meine Kontakte" to CONTACTS,
        "Einstellungen" to SETTINGS,
        "Öffne die Optionen" to SETTINGS
    )

    private val deNoise = listOf(
        "asdfgh" to NO_ACTION,
        "hmm" to NO_ACTION,
        "blau" to NO_ACTION,
        "Wie wird das Wetter morgen" to NO_ACTION,
        "Erzähl mir einen Witz" to NO_ACTION,
        "Wer hat die Fußball-WM gewonnen" to NO_ACTION,
        "Was ist die Hauptstadt von Frankreich" to NO_ACTION,
        "Bestell mir eine Pizza" to NO_ACTION,
        "Spiel Musik von den Beatles" to NO_ACTION,
        "Wie viel ist 17 mal 23" to NO_ACTION,
        "Ich mag keine Notizen" to NO_ACTION,
        "Erinnere mich nicht" to NO_ACTION,
        "Ich warte auf den Bus" to NO_ACTION,
        "Stell das Glas auf den Tisch" to NO_ACTION,
        "Ich fahre nach Hause" to NO_ACTION,
        "Das Wetter ist schön" to NO_ACTION,
        "Wie spät ist es" to NO_ACTION,
        "Erzähl mir was über Dinosaurier" to NO_ACTION,
        "Wer hat die Fußball WM gewonnen" to NO_ACTION,
        "Ich gehe vor dem Essen joggen" to NO_ACTION,
        "Bei mir ist alles gut" to NO_ACTION,
        "Spiel Musik von Queen" to NO_ACTION,
        "Kauf mir neue Schuhe" to NO_ACTION
    )

    // Found in a host: the "nicht" belonged to the coming, and the door was what was meant.
    private val deNegatedOther = listOf(
        "Ich kann heute nicht kommen, zeig mir den Kalender" to CALENDAR,
        "Ich komme heute nicht dazu, zeig mir meine Aufgaben" to TASKS,
        "Ich finde nichts, öffne die Einstellungen" to SETTINGS,
        "Ich weiß es nicht mehr, zeig mir meine Notizen" to NOTES
    )

    private val enPhrasing = listOf(
        "Write this down for me" to NOTE_CREATE,
        "I want to make a note" to NOTE_CREATE,
        "How many notes have I got" to NOTE_COUNT,
        "Find my note about the trip" to NOTE_SEARCH,
        "Remind me to call the bank tomorrow" to REMINDER_CREATE,
        "Remind me to call Anna on Friday" to REMINDER_CREATE,
        "Set a reminder to call the doctor" to REMINDER_CREATE,
        "Don't let me forget the meeting at 3" to REMINDER_CREATE,
        "Delete all my reminders" to REMINDER_CLEAR,
        "Put a dentist appointment on Monday" to APPOINTMENT_CREATE,
        "Schedule a call with Tom next week" to APPOINTMENT_CREATE,
        "What's my next appointment" to APPOINTMENT_NEXT,
        "Anything on my calendar today" to APPOINTMENT_NEXT,
        "Add buy milk to my list" to TASK_CREATE,
        "What's still left to do" to TASK_OPEN,
        "Call mom" to CONTACT_CALL,
        "Give Peter a ring" to CONTACT_CALL,
        "Turn on dark mode" to DARK_MODE,
        "Show my notes" to NOTES,
        "Open the calendar" to CALENDAR,
        "Open settings" to SETTINGS,
        "Show me my contacts" to CONTACTS,
        "Where are my notes" to NOTES,
        "Where is my note about the trip" to NOTE_SEARCH,
        "Jot this down for me" to NOTE_CREATE,
        "Make a note that the car needs oil" to NOTE_CREATE,
        "Can you write something down" to NOTE_CREATE,
        "Note this" to NOTE_CREATE,
        "How many notes do I have" to NOTE_COUNT,
        "Search my notes for recipe" to NOTE_SEARCH,
        "Remind me tomorrow to call mom" to REMINDER_CREATE,
        "Set a reminder for 5 pm" to REMINDER_CREATE,
        "Please remind me about the dentist" to REMINDER_CREATE,
        "Don't let me forget to buy milk" to REMINDER_CREATE,
        "Clear all my reminders" to REMINDER_CLEAR,
        "Delete every reminder" to REMINDER_CLEAR,
        "Add a meeting on Friday at 2" to APPOINTMENT_CREATE,
        "Book an appointment with the doctor tomorrow" to APPOINTMENT_CREATE,
        "Put lunch with Sarah in my calendar" to APPOINTMENT_CREATE,
        "Schedule a meeting for Monday" to APPOINTMENT_CREATE,
        "What's next on my schedule" to APPOINTMENT_NEXT,
        "Do I have anything today" to APPOINTMENT_NEXT,
        "When is my next meeting" to APPOINTMENT_NEXT,
        "What do I have coming up" to APPOINTMENT_NEXT,
        "Open my calendar" to CALENDAR,
        "Show my appointments" to CALENDAR,
        "Add buy groceries to my to do list" to TASK_CREATE,
        "Create a new task" to TASK_CREATE,
        "I need to add a task" to TASK_CREATE,
        "What's left to do" to TASK_OPEN,
        "What tasks are still open" to TASK_OPEN,
        "What haven't I done yet" to TASK_OPEN,
        "Call John" to CONTACT_CALL,
        "Phone my wife" to CONTACT_CALL,
        "Give Tom a ring" to CONTACT_CALL,
        "I want to call the office" to CONTACT_CALL,
        "Show my contacts" to CONTACTS,
        "Open the address book" to CONTACTS,
        "Switch to the dark theme" to DARK_MODE,
        "Enable night mode" to DARK_MODE,
        "Go to the settings" to SETTINGS
    )

    private val enNoise = listOf(
        "What's the weather like" to NO_ACTION,
        "Tell me a joke" to NO_ACTION,
        "Who won the world cup" to NO_ACTION,
        "qwertz" to NO_ACTION,
        "Order a pizza" to NO_ACTION,
        "Play some music" to NO_ACTION,
        "I am waiting for the bus" to NO_ACTION,
        "Who won the game last night" to NO_ACTION
    )

    private val plPhrasing = listOf(
        "Zapisz mi to" to NOTE_CREATE,
        "Ile mam notatek" to NOTE_COUNT,
        "Przypomnij mi jutro o dentyście" to REMINDER_CREATE,
        "Usuń wszystkie przypomnienia" to REMINDER_CLEAR,
        "Dodaj spotkanie w poniedziałek" to APPOINTMENT_CREATE,
        "Kiedy mam następne spotkanie" to APPOINTMENT_NEXT,
        "Dodaj zadanie kupić mleko" to TASK_CREATE,
        "Co jeszcze muszę zrobić" to TASK_OPEN,
        "Zadzwoń do mamy" to CONTACT_CALL,
        "Włącz tryb ciemny" to DARK_MODE,
        "Pokaż moje notatki" to NOTES,
        "Otwórz kalendarz" to CALENDAR,
        "Otwórz ustawienia" to SETTINGS,
        "Gdzie są moje notatki" to NOTES,
        "Gdzie jest moja notatka o urlopie" to NOTE_SEARCH,
        "Przypomnij mi, żeby zadzwonić do mamy" to REMINDER_CREATE,
        "Zanotuj, że muszę kupić chleb" to NOTE_CREATE,
        "Zapisz mi notatkę" to NOTE_CREATE,
        "Znajdź notatkę o urlopie" to NOTE_SEARCH,
        "Przypomnij mi jutro o lekarzu" to REMINDER_CREATE,
        "Ustaw przypomnienie na piątek" to REMINDER_CREATE,
        "Umów mnie na wizytę u dentysty" to APPOINTMENT_CREATE,
        "Co mam dzisiaj w planie" to APPOINTMENT_NEXT,
        "Dodaj zadanie umyć okna" to TASK_CREATE,
        "Pokaż moje zadania" to TASKS,
        "Pokaż kontakty" to CONTACTS,
        "Jaka jest pogoda" to NO_ACTION,
        "Zamów pizzę" to NO_ACTION
    )

    private val csPhrasing = listOf(
        "Zapiš si to" to NOTE_CREATE,
        "Kolik mám poznámek" to NOTE_COUNT,
        "Připomeň mi zítra zubaře" to REMINDER_CREATE,
        "Smaž všechny připomínky" to REMINDER_CLEAR,
        "Přidej schůzku na pondělí" to APPOINTMENT_CREATE,
        "Kdy mám další schůzku" to APPOINTMENT_NEXT,
        "Přidej úkol koupit mléko" to TASK_CREATE,
        "Co ještě musím udělat" to TASK_OPEN,
        "Zavolej mámě" to CONTACT_CALL,
        "Zapni tmavý režim" to DARK_MODE,
        "Ukaž moje poznámky" to NOTES,
        "Otevři kalendář" to CALENDAR,
        "Otevři nastavení" to SETTINGS,
        // Found in a host: "kde" (where) wants the thing opened, not explained.
        "Kde jsou moje poznámky" to NOTES,
        "Kde je moje poznámka o dovolené" to NOTE_SEARCH,
        "Připomeň mi, abych zavolal mámě" to REMINDER_CREATE,
        "Poznamenej si, že musím koupit mléko" to NOTE_CREATE,
        "Napiš poznámku" to NOTE_CREATE,
        "Najdi poznámku o dovolené" to NOTE_SEARCH,
        "Připomeň mi zítra doktora" to REMINDER_CREATE,
        "Nastav připomínku na pátek" to REMINDER_CREATE,
        "Co mám dnes v plánu" to APPOINTMENT_NEXT,
        "Přidej úkol umýt okna" to TASK_CREATE,
        "Ukaž moje úkoly" to TASKS,
        "Ukaž kontakty" to CONTACTS,
        "Jaké je počasí" to NO_ACTION,
        "Objednej pizzu" to NO_ACTION
    )
}