package com.nmd.assistantkit.corpus

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantCommand
import com.nmd.assistantkit.core.AssistantExecution.Flow
import com.nmd.assistantkit.core.AssistantExecution.Run
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantIndexBuilder
import com.nmd.assistantkit.core.AssistantSemanticCategory
import com.nmd.assistantkit.core.AssistantWordGroup.CANCEL
import com.nmd.assistantkit.core.AssistantWordGroup.CHANGE
import com.nmd.assistantkit.core.AssistantWordGroup.CREATE
import com.nmd.assistantkit.core.AssistantWordGroup.SEARCH
import com.nmd.assistantkit.core.AssistantWordGroup.START
import com.nmd.assistantkit.core.AssistantWordGroup.STOP
import com.nmd.assistantkit.core.assistantCatalog
import java.io.File

/**
 * The catalogue the corpus is measured against: an ordinary app, written the way a host writes one.
 *
 * **Why not a hand-built index.** The rule tests (`AssistantFixture`) hand the matcher a finished
 * index, which is right for a rule and wrong for a measurement. Here the index comes out of
 * [AssistantIndexBuilder] exactly as in a host - the catalogue DSL, the library's own stop words,
 * negations and verb groups in each language. A word added to `AssistantVocabulary` or to the
 * library's strings therefore moves the figures; that is the point.
 *
 * **Why these subjects.** Notes, reminders, a calendar, tasks, contacts and settings are what many
 * apps have, they belong to no company, and they compete with each other the way real catalogues do:
 * a reminder and an appointment both carry a time, a note and a task are both written down, every
 * feature has a door (OPEN) next to its actions.
 *
 * The texts live here, in four languages, under ids of their own (negative, so that they never meet
 * a generated `R` id). The library's strings are read from `src/main/res` as Android would resolve
 * them.
 */
internal object CorpusCatalog {

    const val NOTES = "notes"
    const val NOTE_CREATE = "note_create"
    const val NOTE_COUNT = "note_count"
    const val NOTE_SEARCH = "note_search"
    const val REMINDERS = "reminders"
    const val REMINDER_CREATE = "reminder_create"
    const val REMINDER_CLEAR = "reminder_clear"
    const val CALENDAR = "calendar"
    const val APPOINTMENT_CREATE = "appointment_create"
    const val APPOINTMENT_NEXT = "appointment_next"
    const val TASKS = "tasks"
    const val TASK_CREATE = "task_create"
    const val TASK_OPEN = "task_open"
    const val CONTACTS = "contacts"
    const val CONTACT_CALL = "contact_call"
    const val SETTINGS = "settings"
    const val DARK_MODE = "dark_mode"
    const val SHOPPING = "shopping"
    const val SHOPPING_ADD = "shopping_add"
    const val SHOPPING_CLEAR = "shopping_clear"
    const val ALARMS = "alarms"
    const val ALARM_CREATE = "alarm_create"
    const val ALARM_OFF = "alarm_off"
    const val TIMER = "timer"
    const val TIMER_START = "timer_start"
    const val MESSAGES = "messages"
    const val MESSAGE_SEND = "message_send"
    const val MESSAGE_UNREAD = "message_unread"
    const val PHOTOS = "photos"
    const val PHOTO_LAST = "photo_last"
    const val PHOTO_SHARE = "photo_share"
    const val DOCUMENTS = "documents"
    const val DOCUMENT_SEARCH = "document_search"
    const val DOCUMENT_RECENT = "document_recent"
    const val PROFILE = "profile"
    const val SIGN_OUT = "sign_out"
    const val SILENT_MODE = "silent_mode"
    const val LANGUAGE = "language"
    const val CONTACT_ADD = "contact_add"
    const val CONTACT_SEARCH = "contact_search"
    const val APPOINTMENT_CANCEL = "appointment_cancel"
    const val TASK_DONE = "task_done"
    const val NOTE_DELETE = "note_delete"
    const val TIMER_STOP = "timer_stop"
    const val EXPENSES = "expenses"
    const val EXPENSE_ADD = "expense_add"
    const val EXPENSE_MONTH = "expense_month"
    const val BIRTHDAYS = "birthdays"
    const val BIRTHDAY_NEXT = "birthday_next"
    const val BIRTHDAY_ADD = "birthday_add"
    const val PARCELS = "parcels"
    const val PARCEL_TRACK = "parcel_track"
    const val PARCEL_ADD = "parcel_add"
    const val HABITS = "habits"
    const val HABIT_LOG = "habit_log"
    const val HABIT_STREAK = "habit_streak"
    const val MEDICATIONS = "medications"
    const val MEDICATION_ADD = "medication_add"
    const val MEDICATION_TAKEN = "medication_taken"
    const val TRIPS = "trips"
    const val TRIP_CREATE = "trip_create"
    const val TRIP_NEXT = "trip_next"
    const val PLANTS = "plants"
    const val PLANT_WATERED = "plant_watered"
    const val PLANT_DUE = "plant_due"
    const val BOOKMARKS = "bookmarks"
    const val BOOKMARK_ADD = "bookmark_add"
    const val BOOKMARK_SEARCH = "bookmark_search"
    const val FITNESS = "fitness"
    const val WORKOUT_START = "workout_start"
    const val STEPS_TODAY = "steps_today"
    const val JOURNAL = "journal"
    const val JOURNAL_WRITE = "journal_write"
    const val JOURNAL_PAST = "journal_past"
    const val FLASHCARDS = "flashcards"
    const val STUDY_START = "study_start"
    const val CARDS_DUE = "cards_due"
    const val LOYALTY = "loyalty"
    const val CARD_SHOW = "card_show"
    const val CARD_ADD = "card_add"
    const val SUBSCRIPTIONS = "subscriptions"
    const val SUBSCRIPTION_CANCEL = "subscription_cancel"
    const val SUBSCRIPTION_NEXT = "subscription_next"

    private val texts = mutableMapOf<Int, Map<String, String>>()

    /** Registers one text in the four languages and returns its id. */
    private fun t(de: String, en: String, pl: String, cs: String): Int {
        val id = -(texts.size + 1)
        texts[id] = mapOf("de" to de, "en" to en, "pl" to pl, "cs" to cs)
        return id
    }

    /** Skill ids by the id of their training text - read from [CorpusTraining] per language. */
    private val trainingTexts = mutableMapOf<Int, String>()

    /** The training sentences of [skill], as a host's `trainingRes` string. */
    private fun training(skill: String): Int {
        val id = TRAINING_IDS - trainingTexts.size
        trainingTexts[id] = skill
        return id
    }

    private val icon = AssistantIcon("CORPUS", Icons.Outlined.Star)

    /** Never started here: the corpus measures which skill a sentence reaches, not the flow. */
    private val noFlow = { error("the corpus does not run flows") }

    val commands: List<AssistantCommand> = assistantCatalog<String, String> {
        feature(
            id = NOTES,
            trainingRes = training(NOTES),
            titleRes = t("Notizen", "Notes", "Notatki", "Poznámky"),
            descriptionRes = t("Zeigt alle deine Notizen.", "Shows all your notes.", "Pokazuje wszystkie notatki.", "Ukáže všechny poznámky."),
            keywordsRes = t(
                "notizen,notiz,notizbuch,meine notizen,merkzettel",
                "notes,note,notebook,my notes",
                "notatki,notatka,notes,moje notatki",
                "poznámky,poznámka,zápisník,moje poznámky"
            ),
            icon = icon,
            route = NOTES,
            module = NOTES,
            requiresBackend = false
        ) {
            action(
                id = NOTE_CREATE,
                trainingRes = training(NOTE_CREATE),
                titleRes = t("Notiz anlegen", "Create a note", "Utwórz notatkę", "Vytvořit poznámku"),
                descriptionRes = t("Legt eine neue Notiz an.", "Creates a new note.", "Tworzy nową notatkę.", "Vytvoří novou poznámku."),
                keywordsRes = t(
                    "notiz anlegen,neue notiz,notiz schreiben,notiz erstellen,notier,aufschreiben,schreib auf",
                    "create note,new note,write note,take a note,write down,jot down",
                    "nowa notatka,utwórz notatkę,zapisz notatkę,zanotuj,zapisz",
                    "nová poznámka,vytvořit poznámku,napsat poznámku,poznamenej,zapiš"
                ),
                exampleRes = t("Neue Notiz anlegen", "Create a new note", "Utwórz nową notatkę", "Vytvoř novou poznámku"),
                execution = Flow(NOTE_CREATE, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = NOTE_COUNT,
                trainingRes = training(NOTE_COUNT),
                titleRes = t("Notizen zählen", "Count notes", "Policz notatki", "Spočítat poznámky"),
                descriptionRes = t("Sagt dir, wie viele Notizen du hast.", "Tells you how many notes you have.", "Mówi, ile masz notatek.", "Řekne, kolik máš poznámek."),
                keywordsRes = t(
                    "wie viele notizen,anzahl notizen,notizen zaehlen",
                    "how many notes,number of notes,count notes",
                    "ile notatek,liczba notatek,policz notatki",
                    "kolik poznámek,počet poznámek,spočítej poznámky"
                ),
                exampleRes = t("Wie viele Notizen habe ich?", "How many notes do I have?", "Ile mam notatek?", "Kolik mám poznámek?"),
                execution = Run(NOTE_COUNT)
            )
            action(
                id = NOTE_SEARCH,
                trainingRes = training(NOTE_SEARCH),
                titleRes = t("Notiz suchen", "Search notes", "Szukaj notatki", "Hledat poznámku"),
                descriptionRes = t("Findet eine Notiz nach ihrem Text.", "Finds a note by its text.", "Znajduje notatkę po treści.", "Najde poznámku podle textu."),
                keywordsRes = t(
                    "notiz suchen,notizen durchsuchen,finde notiz,notiz finden,in notizen suchen",
                    "search notes,find note,look for a note,search my notes",
                    "szukaj notatki,znajdź notatkę,przeszukaj notatki",
                    "hledat poznámku,najdi poznámku,prohledat poznámky"
                ),
                execution = Flow(NOTE_SEARCH, noFlow),
                verbs = setOf(SEARCH)
            )
            action(
                id = NOTE_DELETE,
                trainingRes = training(NOTE_DELETE),
                titleRes = t("Notiz löschen", "Delete a note", "Usuń notatkę", "Smazat poznámku"),
                descriptionRes = t("Löscht eine Notiz.", "Deletes a note.", "Usuwa notatkę.", "Smaže poznámku."),
                keywordsRes = t(
                    "notiz loeschen,notiz entfernen,notiz wegwerfen",
                    "delete note,remove note,delete a note",
                    "usuń notatkę,skasuj notatkę",
                    "smaž poznámku,odstraň poznámku"
                ),
                execution = Flow(NOTE_DELETE, noFlow),
                verbs = setOf(CANCEL)
            )
        }
        feature(
            id = REMINDERS,
            trainingRes = training(REMINDERS),
            titleRes = t("Erinnerungen", "Reminders", "Przypomnienia", "Připomínky"),
            descriptionRes = t("Zeigt deine Erinnerungen.", "Shows your reminders.", "Pokazuje przypomnienia.", "Ukáže připomínky."),
            keywordsRes = t(
                "erinnerungen,erinnerung,meine erinnerungen",
                "reminders,reminder,my reminders",
                "przypomnienia,przypomnienie,moje przypomnienia",
                "připomínky,připomínka,moje připomínky"
            ),
            icon = icon,
            route = REMINDERS,
            module = REMINDERS,
            requiresBackend = false
        ) {
            action(
                id = REMINDER_CREATE,
                trainingRes = training(REMINDER_CREATE),
                titleRes = t("Erinnerung anlegen", "Create a reminder", "Utwórz przypomnienie", "Vytvořit připomínku"),
                descriptionRes = t("Legt eine Erinnerung an.", "Creates a reminder.", "Tworzy przypomnienie.", "Vytvoří připomínku."),
                keywordsRes = t(
                    "erinnere mich,erinnerung anlegen,neue erinnerung,erinnerung erstellen,erinner mich,denk dran,erinnern,sag mir bescheid,gib mir bescheid",
                    "remind me,create reminder,new reminder,set a reminder",
                    "przypomnij mi,nowe przypomnienie,utwórz przypomnienie,ustaw przypomnienie",
                    "připomeň mi,nová připomínka,vytvořit připomínku,nastav připomínku"
                ),
                exampleRes = t("Erinnere mich morgen um 9", "Remind me tomorrow at 9", "Przypomnij mi jutro o 9", "Připomeň mi zítra v 9"),
                execution = Flow(REMINDER_CREATE, noFlow),
                verbs = setOf(CREATE),
                // A day beside the bare subject means this action, as a host declares it.
                impliedBy = setOf(AssistantSemanticCategory.DATE)
            )
            action(
                id = REMINDER_CLEAR,
                trainingRes = training(REMINDER_CLEAR),
                titleRes = t("Erinnerungen löschen", "Delete reminders", "Usuń przypomnienia", "Smazat připomínky"),
                descriptionRes = t("Löscht alle Erinnerungen.", "Deletes all reminders.", "Usuwa wszystkie przypomnienia.", "Smaže všechny připomínky."),
                keywordsRes = t(
                    "erinnerungen loeschen,alle erinnerungen loeschen,erinnerungen entfernen",
                    "delete reminders,clear reminders,remove all reminders",
                    "usuń przypomnienia,wyczyść przypomnienia",
                    "smazat připomínky,vymazat připomínky,odstranit připomínky"
                ),
                execution = Run(REMINDER_CLEAR, destroys = true),
                verbs = setOf(CANCEL)
            )
        }
        feature(
            id = CALENDAR,
            trainingRes = training(CALENDAR),
            titleRes = t("Kalender", "Calendar", "Kalendarz", "Kalendář"),
            descriptionRes = t("Zeigt deine Termine.", "Shows your appointments.", "Pokazuje twoje spotkania.", "Ukáže tvoje schůzky."),
            keywordsRes = t(
                "kalender,termine,terminkalender,meine termine",
                "calendar,appointments,my appointments,schedule",
                "kalendarz,spotkania,terminarz,moje spotkania",
                "kalendář,schůzky,termíny,moje schůzky"
            ),
            icon = icon,
            route = CALENDAR,
            module = CALENDAR,
            requiresBackend = false
        ) {
            action(
                id = APPOINTMENT_CREATE,
                trainingRes = training(APPOINTMENT_CREATE),
                titleRes = t("Termin anlegen", "Create an appointment", "Dodaj spotkanie", "Přidat schůzku"),
                descriptionRes = t("Trägt einen Termin in den Kalender ein.", "Puts an appointment into the calendar.", "Wpisuje spotkanie do kalendarza.", "Zapíše schůzku do kalendáře."),
                keywordsRes = t(
                    "termin anlegen,neuer termin,termin eintragen,termin erstellen,termin machen,termin vereinbaren",
                    "create appointment,new appointment,add appointment,schedule a meeting,book a meeting",
                    "nowe spotkanie,dodaj spotkanie,umów spotkanie,wpisz spotkanie",
                    "nová schůzka,přidat schůzku,naplánovat schůzku,zapsat schůzku"
                ),
                exampleRes = t("Trag mir einen Termin ein", "Add an appointment", "Dodaj spotkanie", "Přidej schůzku"),
                execution = Flow(APPOINTMENT_CREATE, noFlow),
                verbs = setOf(CREATE),
                // A day beside the bare subject means this action, as a host declares it.
                impliedBy = setOf(AssistantSemanticCategory.DATE)
            )
            action(
                id = APPOINTMENT_NEXT,
                trainingRes = training(APPOINTMENT_NEXT),
                titleRes = t("Nächster Termin", "Next appointment", "Następne spotkanie", "Příští schůzka"),
                descriptionRes = t("Sagt dir, was als Nächstes ansteht.", "Tells you what is coming up next.", "Mówi, co jest następne.", "Řekne, co tě čeká."),
                keywordsRes = t(
                    "naechster termin,wann ist mein naechster termin,was steht an,was habe ich heute vor",
                    "next appointment,what is next,what is on today,when is my next meeting",
                    "następne spotkanie,co dalej,co mam dzisiaj",
                    "příští schůzka,co mě čeká,co mám dnes"
                ),
                exampleRes = t("Wann ist mein nächster Termin?", "When is my next appointment?", "Kiedy jest moje następne spotkanie?", "Kdy je moje příští schůzka?"),
                execution = Run(APPOINTMENT_NEXT),
                // One after the other: "und danach?" asks for the one behind it.
                continues = true
            )
            action(
                id = APPOINTMENT_CANCEL,
                trainingRes = training(APPOINTMENT_CANCEL),
                titleRes = t("Termin absagen", "Cancel an appointment", "Odwołaj spotkanie", "Zrušit schůzku"),
                descriptionRes = t("Sagt einen Termin ab und löscht ihn.", "Cancels an appointment and removes it.", "Odwołuje spotkanie i je usuwa.", "Zruší schůzku a smaže ji."),
                keywordsRes = t(
                    "termin absagen,termin loeschen,termin streichen,termin stornieren",
                    "cancel appointment,delete appointment,call off the meeting",
                    "odwołaj spotkanie,usuń spotkanie,anuluj wizytę",
                    "zruš schůzku,smaž schůzku,odvolej schůzku"
                ),
                execution = Flow(APPOINTMENT_CANCEL, noFlow),
                verbs = setOf(CANCEL)
            )
        }
        feature(
            id = TASKS,
            trainingRes = training(TASKS),
            titleRes = t("Aufgaben", "Tasks", "Zadania", "Úkoly"),
            descriptionRes = t("Zeigt deine Aufgaben.", "Shows your tasks.", "Pokazuje zadania.", "Ukáže úkoly."),
            keywordsRes = t(
                "aufgaben,aufgabe,todo,todos,aufgabenliste,meine aufgaben",
                "tasks,task,todo,todos,to do list,my tasks",
                "zadania,zadanie,lista zadań,moje zadania",
                "úkoly,úkol,seznam úkolů,moje úkoly"
            ),
            icon = icon,
            route = TASKS,
            module = TASKS,
            requiresBackend = false
        ) {
            action(
                id = TASK_CREATE,
                trainingRes = training(TASK_CREATE),
                titleRes = t("Aufgabe anlegen", "Create a task", "Dodaj zadanie", "Přidat úkol"),
                descriptionRes = t("Setzt eine neue Aufgabe auf die Liste.", "Puts a new task on the list.", "Dodaje nowe zadanie do listy.", "Přidá nový úkol na seznam."),
                keywordsRes = t(
                    "aufgabe anlegen,neue aufgabe,aufgabe erstellen,todo anlegen,auf die liste setzen",
                    "create task,new task,add task,add to my list,add a todo",
                    "nowe zadanie,dodaj zadanie,utwórz zadanie,dodaj do listy",
                    "nový úkol,přidat úkol,vytvořit úkol,přidat na seznam"
                ),
                exampleRes = t("Neue Aufgabe anlegen", "Add a new task", "Dodaj nowe zadanie", "Přidej nový úkol"),
                execution = Flow(TASK_CREATE, noFlow),
                verbs = setOf(CREATE),
                // A day beside the bare subject means this action, as a host declares it.
                impliedBy = setOf(AssistantSemanticCategory.DATE)
            )
            action(
                id = TASK_OPEN,
                trainingRes = training(TASK_OPEN),
                titleRes = t("Offene Aufgaben", "Open tasks", "Otwarte zadania", "Otevřené úkoly"),
                descriptionRes = t("Sagt dir, was noch zu erledigen ist.", "Tells you what is still to do.", "Mówi, co jeszcze zostało do zrobienia.", "Řekne, co ještě zbývá udělat."),
                keywordsRes = t(
                    "offene aufgaben,was muss ich noch erledigen,was ist noch offen,unerledigte aufgaben",
                    "open tasks,what do i still have to do,what is left to do,pending tasks",
                    "otwarte zadania,co jeszcze muszę zrobić,niezrobione zadania",
                    "otevřené úkoly,co ještě musím udělat,nedokončené úkoly"
                ),
                exampleRes = t("Was muss ich noch erledigen?", "What do I still have to do?", "Co jeszcze muszę zrobić?", "Co ještě musím udělat?"),
                execution = Run(TASK_OPEN)
            )
            action(
                id = TASK_DONE,
                trainingRes = training(TASK_DONE),
                titleRes = t("Aufgabe erledigt", "Mark a task done", "Oznacz zadanie jako zrobione", "Označit úkol jako hotový"),
                descriptionRes = t("Hakt eine Aufgabe als erledigt ab.", "Ticks a task off as done.", "Odhacza zadanie jako zrobione.", "Odškrtne úkol jako hotový."),
                keywordsRes = t(
                    "aufgabe erledigt,abhaken,aufgabe abhaken,als erledigt markieren",
                    "task done,tick off,mark as done,complete task",
                    "zadanie zrobione,odhacz zadanie,oznacz jako zrobione",
                    "úkol hotový,odškrtni úkol,označ jako hotové"
                ),
                execution = Flow(TASK_DONE, noFlow)
            )
        }
        feature(
            id = CONTACTS,
            trainingRes = training(CONTACTS),
            titleRes = t("Kontakte", "Contacts", "Kontakty", "Kontakty"),
            descriptionRes = t("Zeigt deine Kontakte.", "Shows your contacts.", "Pokazuje kontakty.", "Ukáže kontakty."),
            keywordsRes = t(
                "kontakte,kontakt,adressbuch,telefonbuch,meine kontakte",
                "contacts,contact,address book,phone book,my contacts",
                "kontakty,kontakt,książka adresowa,moje kontakty",
                "kontakty,kontakt,adresář,telefonní seznam,moje kontakty"
            ),
            icon = icon,
            route = CONTACTS,
            module = CONTACTS,
            requiresBackend = false
        ) {
            action(
                id = CONTACT_CALL,
                trainingRes = training(CONTACT_CALL),
                titleRes = t("Jemanden anrufen", "Call someone", "Zadzwoń do kogoś", "Zavolat někomu"),
                descriptionRes = t("Ruft einen Kontakt an.", "Calls a contact.", "Dzwoni do kontaktu.", "Zavolá kontaktu."),
                keywordsRes = t(
                    "anrufen,ruf an,telefonieren,nummer waehlen,jemanden anrufen",
                    "call,phone,ring,dial,call someone",
                    "zadzwoń,dzwonić,zadzwoń do,wybierz numer",
                    "zavolej,zavolat,volat,vytočit číslo"
                ),
                exampleRes = t("Ruf Anna an", "Call Anna", "Zadzwoń do Anny", "Zavolej Anně"),
                execution = Run(CONTACT_CALL, confirms = true)
            )
            action(
                id = CONTACT_ADD,
                trainingRes = training(CONTACT_ADD),
                titleRes = t("Kontakt anlegen", "Add a contact", "Dodaj kontakt", "Přidat kontakt"),
                descriptionRes = t("Speichert einen neuen Kontakt.", "Saves a new contact.", "Zapisuje nowy kontakt.", "Uloží nový kontakt."),
                keywordsRes = t(
                    "kontakt anlegen,neuer kontakt,kontakt speichern,nummer speichern",
                    "add contact,new contact,save contact,save number",
                    "dodaj kontakt,nowy kontakt,zapisz numer",
                    "přidej kontakt,nový kontakt,ulož číslo"
                ),
                execution = Flow(CONTACT_ADD, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = CONTACT_SEARCH,
                trainingRes = training(CONTACT_SEARCH),
                titleRes = t("Kontakt suchen", "Find a contact", "Znajdź kontakt", "Najít kontakt"),
                descriptionRes = t("Findet einen Kontakt und seine Nummer.", "Finds a contact and their number.", "Znajduje kontakt i jego numer.", "Najde kontakt a jeho číslo."),
                keywordsRes = t(
                    "kontakt suchen,nummer von,telefonnummer von,adresse von",
                    "find contact,number of,phone number of,address of",
                    "znajdź kontakt,numer do,adres",
                    "najdi kontakt,číslo na,adresa"
                ),
                execution = Flow(CONTACT_SEARCH, noFlow),
                verbs = setOf(SEARCH)
            )
        }
        feature(
            id = SHOPPING,
            trainingRes = training(SHOPPING),
            titleRes = t("Einkaufsliste", "Shopping list", "Lista zakupów", "Nákupní seznam"),
            descriptionRes = t("Zeigt deine Einkaufsliste.", "Shows your shopping list.", "Pokazuje listę zakupów.", "Ukáže nákupní seznam."),
            keywordsRes = t(
                "einkaufsliste,einkaufszettel,meine einkaufsliste",
                "shopping list,grocery list,my shopping list",
                "lista zakupów,zakupy,moja lista zakupów",
                "nákupní seznam,nákup,můj nákupní seznam"
            ),
            icon = icon,
            route = SHOPPING,
            module = SHOPPING,
            requiresBackend = false
        ) {
            action(
                id = SHOPPING_ADD,
                trainingRes = training(SHOPPING_ADD),
                titleRes = t("Auf die Einkaufsliste", "Add to the shopping list", "Dodaj do listy zakupów", "Přidat na nákupní seznam"),
                descriptionRes = t("Setzt etwas auf die Einkaufsliste.", "Puts something on the shopping list.", "Dodaje coś do listy zakupów.", "Přidá něco na nákupní seznam."),
                keywordsRes = t(
                    "auf die einkaufsliste,zur einkaufsliste,einkaufsliste ergaenzen,auf den einkaufszettel",
                    "add to shopping list,put on the shopping list,put on my list of groceries",
                    "dodaj do listy zakupów,dopisz do zakupów",
                    "přidej na nákupní seznam,připiš na nákup"
                ),
                exampleRes = t("Milch auf die Einkaufsliste", "Put milk on the shopping list", "Dodaj mleko do listy zakupów", "Přidej mléko na nákupní seznam"),
                execution = Flow(SHOPPING_ADD, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = SHOPPING_CLEAR,
                trainingRes = training(SHOPPING_CLEAR),
                titleRes = t("Einkaufsliste leeren", "Clear the shopping list", "Wyczyść listę zakupów", "Vymazat nákupní seznam"),
                descriptionRes = t("Leert die Einkaufsliste.", "Empties the shopping list.", "Czyści listę zakupów.", "Vyprázdní nákupní seznam."),
                keywordsRes = t(
                    "einkaufsliste leeren,einkaufsliste loeschen,alles gekauft",
                    "clear shopping list,empty shopping list,delete shopping list",
                    "wyczyść listę zakupów,usuń listę zakupów",
                    "vymaž nákupní seznam,smaž nákupní seznam"
                ),
                execution = Run(SHOPPING_CLEAR, confirms = true, destroys = true),
                verbs = setOf(CANCEL)
            )
        }
        feature(
            id = ALARMS,
            trainingRes = training(ALARMS),
            titleRes = t("Wecker", "Alarms", "Budziki", "Budíky"),
            descriptionRes = t("Zeigt deine Wecker.", "Shows your alarms.", "Pokazuje budziki.", "Ukáže budíky."),
            keywordsRes = t(
                "wecker,weckzeiten,meine wecker,alarme",
                "alarms,alarm clock,my alarms",
                "budziki,budzik,alarmy,moje budziki",
                "budíky,budík,alarmy,moje budíky"
            ),
            icon = icon,
            route = ALARMS,
            module = ALARMS,
            requiresBackend = false
        ) {
            action(
                id = ALARM_CREATE,
                trainingRes = training(ALARM_CREATE),
                titleRes = t("Wecker stellen", "Set an alarm", "Nastaw budzik", "Nastavit budík"),
                descriptionRes = t("Stellt einen Wecker.", "Sets an alarm.", "Ustawia budzik.", "Nastaví budík."),
                keywordsRes = t(
                    "wecker stellen,weck mich,neuer wecker,wecke mich",
                    "set an alarm,wake me,new alarm,wake me up",
                    "nastaw budzik,obudź mnie,nowy budzik",
                    "nastav budík,vzbuď mě,nový budík"
                ),
                exampleRes = t("Weck mich morgen um 6", "Wake me tomorrow at 6", "Obudź mnie jutro o 6", "Vzbuď mě zítra v 6"),
                execution = Flow(ALARM_CREATE, noFlow),
                verbs = setOf(CREATE),
                impliedBy = setOf(AssistantSemanticCategory.DATE)
            )
            action(
                id = ALARM_OFF,
                trainingRes = training(ALARM_OFF),
                titleRes = t("Wecker ausschalten", "Turn off alarms", "Wyłącz budziki", "Vypnout budíky"),
                descriptionRes = t("Schaltet alle Wecker aus.", "Turns all alarms off.", "Wyłącza wszystkie budziki.", "Vypne všechny budíky."),
                keywordsRes = t(
                    "wecker ausschalten,alle wecker aus,wecker deaktivieren",
                    "turn off alarms,disable alarms,alarms off",
                    "wyłącz budziki,wyłącz budzik",
                    "vypni budíky,vypni budík"
                ),
                execution = Run(ALARM_OFF, confirms = true),
                verbs = setOf(STOP)
            )
        }
        feature(
            id = TIMER,
            trainingRes = training(TIMER),
            titleRes = t("Timer", "Timer", "Minutnik", "Minutka"),
            descriptionRes = t("Zeigt den Timer.", "Shows the timer.", "Pokazuje minutnik.", "Ukáže minutku."),
            keywordsRes = t(
                "timer,countdown,kurzzeitwecker,stoppuhr",
                "timer,countdown,stopwatch",
                "minutnik,timer,odliczanie,stoper",
                "minutka,časovač,odpočet,stopky"
            ),
            icon = icon,
            route = TIMER,
            module = TIMER,
            requiresBackend = false
        ) {
            action(
                id = TIMER_START,
                trainingRes = training(TIMER_START),
                titleRes = t("Timer starten", "Start a timer", "Włącz minutnik", "Spustit minutku"),
                descriptionRes = t("Startet einen Timer.", "Starts a timer.", "Włącza minutnik.", "Spustí minutku."),
                keywordsRes = t(
                    "timer stellen,timer starten,countdown starten",
                    "set a timer,start a timer,start countdown",
                    "ustaw minutnik,włącz minutnik,włącz odliczanie",
                    "nastav minutku,spusť časovač,spusť odpočet"
                ),
                exampleRes = t("Timer auf 10 Minuten", "Set a timer for 10 minutes", "Minutnik na 10 minut", "Minutka na 10 minut"),
                execution = Run(TIMER_START),
                verbs = setOf(START)
            )
            action(
                id = TIMER_STOP,
                trainingRes = training(TIMER_STOP),
                titleRes = t("Timer stoppen", "Stop the timer", "Zatrzymaj minutnik", "Zastavit minutku"),
                descriptionRes = t("Hält den laufenden Timer an.", "Stops the running timer.", "Zatrzymuje minutnik.", "Zastaví běžící minutku."),
                keywordsRes = t(
                    "timer stoppen,timer aus,timer abbrechen,countdown stoppen",
                    "stop timer,cancel timer,timer off",
                    "zatrzymaj minutnik,wyłącz minutnik",
                    "zastav minutku,vypni minutku"
                ),
                execution = Run(TIMER_STOP),
                verbs = setOf(STOP)
            )
        }
        feature(
            id = MESSAGES,
            trainingRes = training(MESSAGES),
            titleRes = t("Nachrichten", "Messages", "Wiadomości", "Zprávy"),
            descriptionRes = t("Zeigt deine Nachrichten.", "Shows your messages.", "Pokazuje wiadomości.", "Ukáže zprávy."),
            keywordsRes = t(
                "nachrichten,postfach,meine nachrichten,posteingang",
                "messages,inbox,my messages",
                "wiadomości,skrzynka,moje wiadomości",
                "zprávy,schránka,moje zprávy"
            ),
            icon = icon,
            route = MESSAGES,
            module = MESSAGES,
            requiresBackend = false
        ) {
            action(
                id = MESSAGE_SEND,
                trainingRes = training(MESSAGE_SEND),
                titleRes = t("Nachricht schreiben", "Send a message", "Wyślij wiadomość", "Poslat zprávu"),
                descriptionRes = t("Schreibt jemandem eine Nachricht.", "Writes someone a message.", "Pisze do kogoś wiadomość.", "Napíše někomu zprávu."),
                keywordsRes = t(
                    "nachricht schreiben,nachricht senden,schick eine nachricht,nachricht an",
                    "send a message,write a message,message to,text",
                    "wyślij wiadomość,napisz wiadomość,wiadomość do",
                    "pošli zprávu,napiš zprávu,zpráva pro"
                ),
                exampleRes = t("Schreib Anna, dass ich später komme", "Text Anna that I'll be late", "Napisz do Anny, że się spóźnię", "Napiš Anně, že přijdu později"),
                execution = Flow(MESSAGE_SEND, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = MESSAGE_UNREAD,
                trainingRes = training(MESSAGE_UNREAD),
                titleRes = t("Ungelesene Nachrichten", "Unread messages", "Nieprzeczytane wiadomości", "Nepřečtené zprávy"),
                descriptionRes = t("Sagt dir, was ungelesen ist.", "Tells you what is unread.", "Mówi, co jest nieprzeczytane.", "Řekne, co je nepřečtené."),
                keywordsRes = t(
                    "ungelesene nachrichten,neue nachrichten,ungelesen",
                    "unread messages,new messages,unread",
                    "nieprzeczytane wiadomości,nowe wiadomości,nieprzeczytane",
                    "nepřečtené zprávy,nové zprávy,nepřečtené"
                ),
                exampleRes = t("Habe ich neue Nachrichten?", "Do I have new messages?", "Czy mam nowe wiadomości?", "Mám nové zprávy?"),
                execution = Run(MESSAGE_UNREAD)
            )
        }
        feature(
            id = PHOTOS,
            trainingRes = training(PHOTOS),
            titleRes = t("Fotos", "Photos", "Zdjęcia", "Fotky"),
            descriptionRes = t("Zeigt deine Fotos.", "Shows your photos.", "Pokazuje zdjęcia.", "Ukáže fotky."),
            keywordsRes = t(
                "fotos,foto,bilder,galerie,meine fotos",
                "photos,photo,pictures,gallery,my photos",
                "zdjęcia,zdjęcie,galeria,moje zdjęcia",
                "fotky,fotka,obrázky,galerie,moje fotky"
            ),
            icon = icon,
            route = PHOTOS,
            module = PHOTOS,
            requiresBackend = false
        ) {
            action(
                id = PHOTO_LAST,
                trainingRes = training(PHOTO_LAST),
                titleRes = t("Letztes Foto", "Latest photo", "Ostatnie zdjęcie", "Poslední fotka"),
                descriptionRes = t("Zeigt das zuletzt aufgenommene Foto.", "Shows the photo you took last.", "Pokazuje ostatnio zrobione zdjęcie.", "Ukáže naposledy pořízenou fotku."),
                keywordsRes = t(
                    "letztes foto,neuestes foto,zuletzt aufgenommen,letztes bild",
                    "latest photo,last photo,most recent picture,last picture",
                    "ostatnie zdjęcie,najnowsze zdjęcie",
                    "poslední fotka,nejnovější fotka"
                ),
                execution = Run(PHOTO_LAST)
            )
            action(
                id = PHOTO_SHARE,
                trainingRes = training(PHOTO_SHARE),
                titleRes = t("Foto teilen", "Share a photo", "Udostępnij zdjęcie", "Sdílet fotku"),
                descriptionRes = t("Teilt ein Foto mit jemandem.", "Shares a photo with someone.", "Udostępnia komuś zdjęcie.", "Sdílí s někým fotku."),
                keywordsRes = t(
                    "foto teilen,bild teilen,foto schicken,foto senden",
                    "share photo,share picture,send photo",
                    "udostępnij zdjęcie,wyślij zdjęcie",
                    "sdílej fotku,pošli fotku"
                ),
                execution = Flow(PHOTO_SHARE, noFlow)
            )
        }
        feature(
            id = DOCUMENTS,
            trainingRes = training(DOCUMENTS),
            titleRes = t("Dokumente", "Documents", "Dokumenty", "Dokumenty"),
            descriptionRes = t("Zeigt deine Dokumente.", "Shows your documents.", "Pokazuje dokumenty.", "Ukáže dokumenty."),
            keywordsRes = t(
                "dokumente,dokument,dateien,datei,unterlagen,meine dokumente",
                "documents,document,files,file,my documents",
                "dokumenty,dokument,pliki,plik,moje dokumenty",
                "dokumenty,dokument,soubory,soubor,moje dokumenty"
            ),
            icon = icon,
            route = DOCUMENTS,
            module = DOCUMENTS,
            requiresBackend = false
        ) {
            action(
                id = DOCUMENT_SEARCH,
                trainingRes = training(DOCUMENT_SEARCH),
                titleRes = t("Dokument suchen", "Search documents", "Szukaj dokumentu", "Hledat dokument"),
                descriptionRes = t("Findet ein Dokument nach Name oder Inhalt.", "Finds a document by name or content.", "Znajduje dokument po nazwie lub treści.", "Najde dokument podle názvu nebo obsahu."),
                keywordsRes = t(
                    "dokument suchen,datei suchen,dokument finden,in dokumenten suchen",
                    "search documents,find a document,find file,search files",
                    "szukaj dokumentu,znajdź dokument,znajdź plik",
                    "hledat dokument,najdi dokument,najdi soubor"
                ),
                execution = Flow(DOCUMENT_SEARCH, noFlow),
                verbs = setOf(SEARCH)
            )
            action(
                id = DOCUMENT_RECENT,
                trainingRes = training(DOCUMENT_RECENT),
                titleRes = t("Zuletzt geöffnet", "Recent documents", "Ostatnie dokumenty", "Nedávné dokumenty"),
                descriptionRes = t("Zeigt die zuletzt geöffneten Dokumente.", "Shows the documents opened last.", "Pokazuje ostatnio otwierane dokumenty.", "Ukáže naposledy otevřené dokumenty."),
                keywordsRes = t(
                    "zuletzt geoeffnet,letzte dokumente,letzte dateien,zuletzt bearbeitet",
                    "recent documents,recent files,last opened,recently edited",
                    "ostatnie dokumenty,ostatnie pliki,ostatnio otwierane",
                    "nedávné dokumenty,poslední soubory,naposledy otevřené"
                ),
                execution = Run(DOCUMENT_RECENT)
            )
        }
        feature(
            id = PROFILE,
            trainingRes = training(PROFILE),
            titleRes = t("Profil", "Profile", "Profil", "Profil"),
            descriptionRes = t("Zeigt dein Profil und Konto.", "Shows your profile and account.", "Pokazuje profil i konto.", "Ukáže profil a účet."),
            keywordsRes = t(
                "profil,konto,mein profil,mein konto,benutzerkonto",
                "profile,account,my profile,my account",
                "profil,konto,mój profil,moje konto",
                "profil,účet,můj profil,můj účet"
            ),
            icon = icon,
            route = PROFILE,
            module = PROFILE,
            requiresBackend = false
        ) {
            action(
                id = SIGN_OUT,
                trainingRes = training(SIGN_OUT),
                titleRes = t("Abmelden", "Sign out", "Wyloguj", "Odhlásit"),
                descriptionRes = t("Meldet dich ab.", "Signs you out.", "Wylogowuje cię.", "Odhlásí tě."),
                keywordsRes = t(
                    "abmelden,ausloggen,logout,abmeldung",
                    "sign out,log out,logout",
                    "wyloguj,wylogowanie,wyloguj się",
                    "odhlásit,odhlas,odhlášení"
                ),
                execution = Run(SIGN_OUT, confirms = true)
            )
        }
        feature(
            id = EXPENSES,
            trainingRes = training(EXPENSES),
            titleRes = t("Ausgaben", "Expenses", "Wydatki", "Výdaje"),
            descriptionRes = t("Zeigt deine Ausgaben.", "Shows your expenses.", "Pokazuje wydatki.", "Ukáže výdaje."),
            keywordsRes = t(
                "ausgaben,budget,meine ausgaben,ausgabenbuch",
                "expenses,spending,budget,my expenses",
                "wydatki,budżet,moje wydatki",
                "výdaje,rozpočet,moje výdaje"
            ),
            icon = icon,
            route = EXPENSES,
            module = EXPENSES,
            requiresBackend = false
        ) {
            action(
                id = EXPENSE_ADD,
                trainingRes = training(EXPENSE_ADD),
                titleRes = t("Ausgabe eintragen", "Log an expense", "Dodaj wydatek", "Zapsat výdaj"),
                descriptionRes = t("Trägt eine Ausgabe ins Haushaltsbuch ein.", "Logs an expense in the budget book.", "Zapisuje wydatek.", "Zapíše výdaj."),
                keywordsRes = t(
                    "ausgabe eintragen,ausgabe notieren,neue ausgabe",
                    "log expense,add expense,new expense",
                    "dodaj wydatek,zapisz wydatek,nowy wydatek",
                    "zapiš výdaj,přidej výdaj,nový výdaj"
                ),
                execution = Flow(EXPENSE_ADD, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = EXPENSE_MONTH,
                trainingRes = training(EXPENSE_MONTH),
                titleRes = t("Ausgaben im Monat", "Monthly spending", "Wydatki w miesiącu", "Výdaje za měsíc"),
                descriptionRes = t("Zeigt, wie viel diesen Monat ausgegeben wurde.", "Shows how much was spent this month.", "Pokazuje wydatki w tym miesiącu.", "Ukáže výdaje za tento měsíc."),
                keywordsRes = t(
                    "ausgaben diesen monat,monatsausgaben,wie viel ausgegeben",
                    "spent this month,monthly spending,how much spent",
                    "wydatki w tym miesiącu,ile wydałem",
                    "výdaje tento měsíc,kolik jsem utratil"
                ),
                execution = Run(EXPENSE_MONTH)
            )
        }
        feature(
            id = BIRTHDAYS,
            trainingRes = training(BIRTHDAYS),
            titleRes = t("Geburtstage", "Birthdays", "Urodziny", "Narozeniny"),
            descriptionRes = t("Zeigt die Geburtstage.", "Shows the birthdays.", "Pokazuje urodziny.", "Ukáže narozeniny."),
            keywordsRes = t(
                "geburtstage,geburtstag,geburtstagsliste",
                "birthdays,birthday,birthday list",
                "urodziny,lista urodzin",
                "narozeniny,seznam narozenin"
            ),
            icon = icon,
            route = BIRTHDAYS,
            module = BIRTHDAYS,
            requiresBackend = false
        ) {
            action(
                id = BIRTHDAY_NEXT,
                trainingRes = training(BIRTHDAY_NEXT),
                titleRes = t("Nächster Geburtstag", "Next birthday", "Najbliższe urodziny", "Nejbližší narozeniny"),
                descriptionRes = t("Zeigt, wer als Nächstes Geburtstag hat.", "Shows whose birthday comes next.", "Pokazuje, kto ma najbliższe urodziny.", "Ukáže, kdo má nejbližší narozeniny."),
                keywordsRes = t(
                    "naechster geburtstag,wer hat geburtstag,geburtstag bald",
                    "next birthday,whose birthday,birthday coming up",
                    "najbliższe urodziny,kto ma urodziny",
                    "nejbližší narozeniny,kdo má narozeniny"
                ),
                execution = Run(BIRTHDAY_NEXT)
            )
            action(
                id = BIRTHDAY_ADD,
                trainingRes = training(BIRTHDAY_ADD),
                titleRes = t("Geburtstag eintragen", "Add a birthday", "Dodaj urodziny", "Přidat narozeniny"),
                descriptionRes = t("Trägt einen Geburtstag ein.", "Adds a birthday.", "Dodaje urodziny.", "Přidá narozeniny."),
                keywordsRes = t(
                    "geburtstag eintragen,geburtstag speichern,geburtstag merken",
                    "add birthday,save birthday,remember birthday",
                    "dodaj urodziny,zapisz urodziny",
                    "přidej narozeniny,ulož narozeniny"
                ),
                execution = Flow(BIRTHDAY_ADD, noFlow),
                verbs = setOf(CREATE)
            )
        }
        feature(
            id = PARCELS,
            trainingRes = training(PARCELS),
            titleRes = t("Pakete", "Parcels", "Paczki", "Balíky"),
            descriptionRes = t("Zeigt deine Sendungen.", "Shows your deliveries.", "Pokazuje przesyłki.", "Ukáže zásilky."),
            keywordsRes = t(
                "pakete,paket,sendungen,sendung,lieferungen",
                "parcels,parcel,packages,deliveries,shipments",
                "paczki,paczka,przesyłki,przesyłka",
                "balíky,balík,zásilky,zásilka"
            ),
            icon = icon,
            route = PARCELS,
            module = PARCELS,
            requiresBackend = false
        ) {
            action(
                id = PARCEL_TRACK,
                trainingRes = training(PARCEL_TRACK),
                titleRes = t("Paket verfolgen", "Track a parcel", "Śledź paczkę", "Sledovat balík"),
                descriptionRes = t("Zeigt, wo ein Paket gerade ist.", "Shows where a parcel is now.", "Pokazuje, gdzie jest paczka.", "Ukáže, kde je balík."),
                keywordsRes = t(
                    "paket verfolgen,wo ist mein paket,sendungsverfolgung,wann kommt mein paket",
                    "track parcel,where is my package,tracking,when does my parcel arrive",
                    "śledź paczkę,gdzie jest moja paczka,kiedy przyjdzie paczka",
                    "sleduj balík,kde je můj balík,kdy přijde balík"
                ),
                execution = Run(PARCEL_TRACK)
            )
            action(
                id = PARCEL_ADD,
                trainingRes = training(PARCEL_ADD),
                titleRes = t("Sendung hinzufügen", "Add a tracking number", "Dodaj przesyłkę", "Přidat zásilku"),
                descriptionRes = t("Nimmt eine Sendungsnummer auf.", "Adds a tracking number.", "Dodaje numer przesyłki.", "Přidá číslo zásilky."),
                keywordsRes = t(
                    "sendungsnummer,trackingnummer hinzufuegen,sendung hinzufuegen",
                    "tracking number,add tracking number,add parcel",
                    "numer przesyłki,dodaj przesyłkę",
                    "číslo zásilky,přidej zásilku"
                ),
                execution = Flow(PARCEL_ADD, noFlow),
                verbs = setOf(CREATE)
            )
        }
        feature(
            id = HABITS,
            trainingRes = training(HABITS),
            titleRes = t("Gewohnheiten", "Habits", "Nawyki", "Návyky"),
            descriptionRes = t("Zeigt deine Gewohnheiten.", "Shows your habits.", "Pokazuje nawyki.", "Ukáže návyky."),
            keywordsRes = t(
                "gewohnheiten,gewohnheit,habit tracker,routinen",
                "habits,habit,habit tracker,routines",
                "nawyki,nawyk,rutyny",
                "návyky,návyk,rutiny"
            ),
            icon = icon,
            route = HABITS,
            module = HABITS,
            requiresBackend = false
        ) {
            action(
                id = HABIT_LOG,
                trainingRes = training(HABIT_LOG),
                titleRes = t("Gewohnheit abhaken", "Log a habit", "Zaznacz nawyk", "Zaznamenat návyk"),
                descriptionRes = t("Hakt eine Gewohnheit für heute ab.", "Logs a habit for today.", "Zaznacza nawyk na dziś.", "Zaznamená návyk na dnes."),
                keywordsRes = t(
                    "gewohnheit abhaken,heute geschafft,gewohnheit erledigt",
                    "log habit,did my habit,habit done",
                    "zaznacz nawyk,nawyk zrobiony",
                    "zaznamenej návyk,návyk splněn"
                ),
                execution = Flow(HABIT_LOG, noFlow)
            )
            action(
                id = HABIT_STREAK,
                trainingRes = training(HABIT_STREAK),
                titleRes = t("Serie", "Streak", "Seria", "Série"),
                descriptionRes = t("Zeigt, wie viele Tage am Stück eine Gewohnheit gehalten wurde.", "Shows how many days in a row a habit was kept.", "Pokazuje serię dni.", "Ukáže sérii dní."),
                keywordsRes = t(
                    "serie,tage am stueck,wie lange schon,durchgehalten",
                    "streak,days in a row,how long kept",
                    "seria,dni z rzędu",
                    "série,dní v řadě"
                ),
                execution = Run(HABIT_STREAK)
            )
        }
        feature(
            id = MEDICATIONS,
            trainingRes = training(MEDICATIONS),
            titleRes = t("Medikamente", "Medication", "Leki", "Léky"),
            descriptionRes = t("Zeigt deine Medikamente.", "Shows your medication.", "Pokazuje leki.", "Ukáže léky."),
            keywordsRes = t(
                "medikamente,medikament,tabletten,arznei,medikamentenplan",
                "medication,medicine,pills,tablets,medication plan",
                "leki,lek,tabletki,lekarstwa",
                "léky,lék,prášky,tablety"
            ),
            icon = icon,
            route = MEDICATIONS,
            module = MEDICATIONS,
            requiresBackend = false
        ) {
            action(
                id = MEDICATION_ADD,
                trainingRes = training(MEDICATION_ADD),
                titleRes = t("Medikament hinzufügen", "Add a medication", "Dodaj lek", "Přidat lék"),
                descriptionRes = t("Nimmt ein Medikament in den Plan auf.", "Adds a medication to the plan.", "Dodaje lek do planu.", "Přidá lék do plánu."),
                keywordsRes = t(
                    "medikament hinzufuegen,neues medikament,tablette eintragen",
                    "add medication,new medicine,add pills",
                    "dodaj lek,nowy lek",
                    "přidej lék,nový lék"
                ),
                execution = Flow(MEDICATION_ADD, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = MEDICATION_TAKEN,
                trainingRes = training(MEDICATION_TAKEN),
                titleRes = t("Einnahme bestätigen", "Mark as taken", "Potwierdź przyjęcie", "Potvrdit užití"),
                descriptionRes = t("Vermerkt, dass ein Medikament genommen wurde.", "Notes that a medication was taken.", "Zaznacza przyjęcie leku.", "Zaznamená užití léku."),
                keywordsRes = t(
                    "tablette genommen,medikament genommen,einnahme bestaetigen",
                    "took my pills,medication taken,mark as taken",
                    "wziąłem tabletkę,lek przyjęty",
                    "vzal jsem lék,lék užit"
                ),
                execution = Flow(MEDICATION_TAKEN, noFlow)
            )
        }
        feature(
            id = TRIPS,
            trainingRes = training(TRIPS),
            titleRes = t("Reisen", "Trips", "Podróże", "Cesty"),
            descriptionRes = t("Zeigt deine Reisen.", "Shows your trips.", "Pokazuje podróże.", "Ukáže cesty."),
            keywordsRes = t(
                "reisen,reise,urlaubsreise,reiseplan,meine reisen",
                "trips,trip,travel,itinerary,my trips",
                "podróże,podróż,wyjazd,plan podróży",
                "cesty,cesta,výlet,cestovní plán"
            ),
            icon = icon,
            route = TRIPS,
            module = TRIPS,
            requiresBackend = false
        ) {
            action(
                id = TRIP_CREATE,
                trainingRes = training(TRIP_CREATE),
                titleRes = t("Reise anlegen", "New trip", "Nowa podróż", "Nová cesta"),
                descriptionRes = t("Legt eine neue Reise an.", "Creates a new trip.", "Tworzy nową podróż.", "Vytvoří novou cestu."),
                keywordsRes = t(
                    "reise planen,neue reise,reise anlegen",
                    "trip planner,new trip,create trip",
                    "zaplanuj podróż,nowa podróż",
                    "naplánuj cestu,nová cesta"
                ),
                execution = Flow(TRIP_CREATE, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = TRIP_NEXT,
                trainingRes = training(TRIP_NEXT),
                titleRes = t("Nächste Reise", "Next trip", "Najbliższa podróż", "Nejbližší cesta"),
                descriptionRes = t("Zeigt die nächste Reise.", "Shows the next trip.", "Pokazuje najbliższą podróż.", "Ukáže nejbližší cestu."),
                keywordsRes = t(
                    "naechste reise,wann fliege ich,wann geht es los",
                    "next trip,when do I fly,when do we leave",
                    "najbliższa podróż,kiedy lecę",
                    "nejbližší cesta,kdy letím"
                ),
                execution = Run(TRIP_NEXT)
            )
        }
        feature(
            id = PLANTS,
            trainingRes = training(PLANTS),
            titleRes = t("Pflanzen", "Plants", "Rośliny", "Rostliny"),
            descriptionRes = t("Zeigt deine Pflanzen.", "Shows your plants.", "Pokazuje rośliny.", "Ukáže rostliny."),
            keywordsRes = t(
                "pflanzen,pflanze,zimmerpflanzen,meine pflanzen",
                "plants,plant,houseplants,my plants",
                "rośliny,roślina,kwiaty doniczkowe",
                "rostliny,rostlina,pokojovky"
            ),
            icon = icon,
            route = PLANTS,
            module = PLANTS,
            requiresBackend = false
        ) {
            action(
                id = PLANT_WATERED,
                trainingRes = training(PLANT_WATERED),
                titleRes = t("Gießen eintragen", "Log watering", "Zapisz podlewanie", "Zapsat zalití"),
                descriptionRes = t("Vermerkt, dass eine Pflanze gegossen wurde.", "Notes that a plant was watered.", "Zapisuje podlanie rośliny.", "Zaznamená zalití rostliny."),
                keywordsRes = t(
                    "gegossen,pflanze gegossen,giessen eintragen",
                    "watered,watered the plant,log watering",
                    "podlałem,podlewanie",
                    "zalil jsem,zalití"
                ),
                execution = Flow(PLANT_WATERED, noFlow)
            )
            action(
                id = PLANT_DUE,
                trainingRes = training(PLANT_DUE),
                titleRes = t("Was braucht Wasser", "Plants due", "Co podlać", "Co zalít"),
                descriptionRes = t("Zeigt, welche Pflanzen Wasser brauchen.", "Shows which plants need water.", "Pokazuje, które rośliny trzeba podlać.", "Ukáže, které rostliny potřebují vodu."),
                keywordsRes = t(
                    "welche pflanzen giessen,durst,wasser brauchen,giessen faellig",
                    "which plants need water,thirsty,due for water",
                    "które rośliny podlać,potrzebują wody",
                    "které rostliny zalít,potřebují vodu"
                ),
                execution = Run(PLANT_DUE)
            )
        }
        feature(
            id = BOOKMARKS,
            trainingRes = training(BOOKMARKS),
            titleRes = t("Lesezeichen", "Bookmarks", "Zakładki", "Záložky"),
            descriptionRes = t("Zeigt deine Lesezeichen.", "Shows your bookmarks.", "Pokazuje zakładki.", "Ukáže záložky."),
            keywordsRes = t(
                "lesezeichen,links,favoriten,gemerkte seiten",
                "bookmarks,bookmark,saved links,favourites",
                "zakładki,zakładka,zapisane linki,ulubione",
                "záložky,záložka,uložené odkazy,oblíbené"
            ),
            icon = icon,
            route = BOOKMARKS,
            module = BOOKMARKS,
            requiresBackend = false
        ) {
            action(
                id = BOOKMARK_ADD,
                trainingRes = training(BOOKMARK_ADD),
                titleRes = t("Lesezeichen setzen", "Add a bookmark", "Dodaj zakładkę", "Přidat záložku"),
                descriptionRes = t("Merkt sich einen Link.", "Saves a link.", "Zapisuje link.", "Uloží odkaz."),
                keywordsRes = t(
                    "lesezeichen setzen,link speichern,seite merken",
                    "add bookmark,save link,bookmark this",
                    "dodaj zakładkę,zapisz link",
                    "přidej záložku,ulož odkaz"
                ),
                execution = Flow(BOOKMARK_ADD, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = BOOKMARK_SEARCH,
                trainingRes = training(BOOKMARK_SEARCH),
                titleRes = t("Lesezeichen suchen", "Search bookmarks", "Szukaj zakładki", "Hledat záložku"),
                descriptionRes = t("Findet einen gemerkten Link.", "Finds a saved link.", "Znajduje zapisany link.", "Najde uložený odkaz."),
                keywordsRes = t(
                    "lesezeichen suchen,link finden,gemerkten link",
                    "search bookmarks,find link,saved link about",
                    "szukaj zakładki,znajdź link",
                    "hledej záložku,najdi odkaz"
                ),
                execution = Flow(BOOKMARK_SEARCH, noFlow),
                verbs = setOf(SEARCH)
            )
        }
        feature(
            id = FITNESS,
            trainingRes = training(FITNESS),
            titleRes = t("Fitness", "Fitness", "Fitness", "Fitness"),
            descriptionRes = t("Zeigt deine Aktivität.", "Shows your activity.", "Pokazuje aktywność.", "Ukáže aktivitu."),
            keywordsRes = t(
                "fitness,aktivitaet,training,bewegung",
                "fitness,activity,exercise,training sessions",
                "fitness,aktywność,trening,ruch",
                "fitness,aktivita,trénink,pohyb"
            ),
            icon = icon,
            route = FITNESS,
            module = FITNESS,
            requiresBackend = false
        ) {
            action(
                id = WORKOUT_START,
                trainingRes = training(WORKOUT_START),
                titleRes = t("Training starten", "Start a workout", "Rozpocznij trening", "Spustit trénink"),
                descriptionRes = t("Startet die Aufzeichnung eines Trainings.", "Starts recording a workout.", "Rozpoczyna nagrywanie treningu.", "Spustí záznam tréninku."),
                keywordsRes = t(
                    "training starten,workout starten,lauf aufzeichnen",
                    "start workout,start a run,record a ride",
                    "rozpocznij trening,nagrywaj bieg",
                    "spusť trénink,nahrávej běh"
                ),
                execution = Run(WORKOUT_START),
                verbs = setOf(START)
            )
            action(
                id = STEPS_TODAY,
                trainingRes = training(STEPS_TODAY),
                titleRes = t("Schrittzähler", "Step count", "Licznik kroków", "Počet kroků"),
                descriptionRes = t("Zeigt, wie viele Schritte du gegangen bist.", "Shows how many steps you walked.", "Pokazuje, ile kroków zrobiłeś.", "Ukáže, kolik kroků jsi ušel."),
                keywordsRes = t(
                    "schritte,schrittzahl,wie viel gelaufen",
                    "steps,step count,how far walked",
                    "kroki,liczba kroków",
                    "kroky,počet kroků"
                ),
                execution = Run(STEPS_TODAY)
            )
        }
        feature(
            id = JOURNAL,
            trainingRes = training(JOURNAL),
            titleRes = t("Tagebuch", "Journal", "Dziennik", "Deník"),
            descriptionRes = t("Zeigt dein Tagebuch.", "Shows your journal.", "Pokazuje dziennik.", "Ukáže deník."),
            keywordsRes = t(
                "tagebuch,journal,mein tagebuch,tagebucheintraege",
                "journal,diary,my journal,journal entries",
                "dziennik,pamiętnik,mój dziennik",
                "deník,můj deník,zápisky"
            ),
            icon = icon,
            route = JOURNAL,
            module = JOURNAL,
            requiresBackend = false
        ) {
            action(
                id = JOURNAL_WRITE,
                trainingRes = training(JOURNAL_WRITE),
                titleRes = t("Tagebucheintrag", "New journal entry", "Nowy wpis", "Nový zápis"),
                descriptionRes = t("Schreibt einen Eintrag ins Tagebuch.", "Writes an entry in the journal.", "Dodaje wpis do dziennika.", "Přidá zápis do deníku."),
                keywordsRes = t(
                    "tagebucheintrag,ins tagebuch schreiben,neuer eintrag",
                    "journal entry,write in my journal,dear diary",
                    "wpis do dziennika,napisz w dzienniku",
                    "zápis do deníku,napiš do deníku"
                ),
                execution = Flow(JOURNAL_WRITE, noFlow),
                verbs = setOf(CREATE)
            )
            action(
                id = JOURNAL_PAST,
                trainingRes = training(JOURNAL_PAST),
                titleRes = t("An diesem Tag", "On this day", "Tego dnia", "V tento den"),
                descriptionRes = t("Zeigt, was an diesem Tag früher geschrieben wurde.", "Shows what was written on this day in earlier years.", "Pokazuje wpisy z tego dnia w poprzednich latach.", "Ukáže zápisy z tohoto dne v minulých letech."),
                keywordsRes = t(
                    "an diesem tag,vor einem jahr,frueher geschrieben",
                    "on this day,a year ago,back then",
                    "tego dnia,rok temu",
                    "v tento den,před rokem"
                ),
                execution = Run(JOURNAL_PAST)
            )
        }
        feature(
            id = FLASHCARDS,
            trainingRes = training(FLASHCARDS),
            titleRes = t("Karteikarten", "Flashcards", "Fiszki", "Kartičky"),
            descriptionRes = t("Zeigt deine Lernkarten.", "Shows your flashcards.", "Pokazuje fiszki.", "Ukáže kartičky."),
            keywordsRes = t(
                "karteikarten,lernkarten,vokabeln,kartensaetze",
                "flashcards,cards,vocabulary,decks",
                "fiszki,słówka,talie",
                "kartičky,slovíčka,balíčky"
            ),
            icon = icon,
            route = FLASHCARDS,
            module = FLASHCARDS,
            requiresBackend = false
        ) {
            action(
                id = STUDY_START,
                trainingRes = training(STUDY_START),
                titleRes = t("Lernen starten", "Start studying", "Zacznij naukę", "Začít se učit"),
                descriptionRes = t("Startet eine Lernrunde.", "Starts a study session.", "Rozpoczyna sesję nauki.", "Spustí lekci."),
                keywordsRes = t(
                    "lernen starten,abfragen,lernrunde,vokabeln lernen",
                    "start studying,quiz me,study session,practise vocabulary",
                    "zacznij naukę,przepytaj mnie,ucz słówek",
                    "začni učení,vyzkoušej mě,uč slovíčka"
                ),
                execution = Run(STUDY_START),
                verbs = setOf(START)
            )
            action(
                id = CARDS_DUE,
                trainingRes = training(CARDS_DUE),
                titleRes = t("Fällige Karten", "Cards due", "Fiszki do powtórki", "Kartičky k opakování"),
                descriptionRes = t("Zeigt, wie viele Karten zur Wiederholung fällig sind.", "Shows how many cards are due for review.", "Pokazuje fiszki do powtórki.", "Ukáže kartičky k opakování."),
                keywordsRes = t(
                    "faellige karten,wiederholen,wie viele karten",
                    "cards due,due for review,how many cards",
                    "fiszki do powtórki,ile fiszek",
                    "kartičky k opakování,kolik kartiček"
                ),
                execution = Run(CARDS_DUE)
            )
        }
        feature(
            id = LOYALTY,
            trainingRes = training(LOYALTY),
            titleRes = t("Kundenkarten", "Loyalty cards", "Karty lojalnościowe", "Věrnostní karty"),
            descriptionRes = t("Zeigt deine Kundenkarten.", "Shows your loyalty cards.", "Pokazuje karty lojalnościowe.", "Ukáže věrnostní karty."),
            keywordsRes = t(
                "kundenkarten,kundenkarte,bonuskarte,payback",
                "loyalty cards,loyalty card,rewards card,member card",
                "karty lojalnościowe,karta stałego klienta",
                "věrnostní karty,zákaznická karta"
            ),
            icon = icon,
            route = LOYALTY,
            module = LOYALTY,
            requiresBackend = false
        ) {
            action(
                id = CARD_SHOW,
                trainingRes = training(CARD_SHOW),
                titleRes = t("Karte vorzeigen", "Show a card", "Pokaż kartę", "Ukázat kartu"),
                descriptionRes = t("Zeigt eine Kundenkarte zum Scannen.", "Shows a loyalty card for scanning.", "Pokazuje kartę do zeskanowania.", "Ukáže kartu ke skenování."),
                keywordsRes = t(
                    "karte vorzeigen,karte zeigen,barcode zeigen",
                    "show card,show my card,show barcode",
                    "pokaż kartę,pokaż kod kreskowy",
                    "ukaž kartu,ukaž čárový kód"
                ),
                execution = Run(CARD_SHOW)
            )
            action(
                id = CARD_ADD,
                trainingRes = training(CARD_ADD),
                titleRes = t("Karte hinzufügen", "Add a card", "Dodaj kartę", "Přidat kartu"),
                descriptionRes = t("Nimmt eine neue Kundenkarte auf.", "Adds a new loyalty card.", "Dodaje nową kartę.", "Přidá novou kartu."),
                keywordsRes = t(
                    "karte hinzufuegen,neue kundenkarte,karte scannen",
                    "add card,new loyalty card,scan a card",
                    "dodaj kartę,nowa karta",
                    "přidej kartu,nová karta"
                ),
                execution = Flow(CARD_ADD, noFlow),
                verbs = setOf(CREATE)
            )
        }
        feature(
            id = SUBSCRIPTIONS,
            trainingRes = training(SUBSCRIPTIONS),
            titleRes = t("Abos", "Subscriptions", "Subskrypcje", "Předplatné"),
            descriptionRes = t("Zeigt deine Abonnements.", "Shows your subscriptions.", "Pokazuje subskrypcje.", "Ukáže předplatné."),
            keywordsRes = t(
                "abos,abo,abonnements,vertraege,meine abos",
                "subscriptions,subscription,memberships,my subscriptions",
                "subskrypcje,subskrypcja,abonamenty",
                "předplatné,předplatná,členství"
            ),
            icon = icon,
            route = SUBSCRIPTIONS,
            module = SUBSCRIPTIONS,
            requiresBackend = false
        ) {
            action(
                id = SUBSCRIPTION_CANCEL,
                trainingRes = training(SUBSCRIPTION_CANCEL),
                titleRes = t("Abo kündigen", "Cancel a subscription", "Anuluj subskrypcję", "Zrušit předplatné"),
                descriptionRes = t("Kündigt ein Abonnement.", "Cancels a subscription.", "Anuluje subskrypcję.", "Zruší předplatné."),
                keywordsRes = t(
                    "abo kuendigen,kuendigen,abo beenden",
                    "cancel subscription,unsubscribe,end membership",
                    "anuluj subskrypcję,wypowiedz abonament",
                    "zruš předplatné,odhlásit předplatné"
                ),
                execution = Run(SUBSCRIPTION_CANCEL, confirms = true, destroys = true),
                verbs = setOf(CANCEL)
            )
            action(
                id = SUBSCRIPTION_NEXT,
                trainingRes = training(SUBSCRIPTION_NEXT),
                titleRes = t("Nächste Abbuchung", "Next payment", "Najbliższa płatność", "Příští platba"),
                descriptionRes = t("Zeigt, welches Abo als Nächstes abgebucht wird.", "Shows which subscription is charged next.", "Pokazuje najbliższą płatność.", "Ukáže příští platbu."),
                keywordsRes = t(
                    "naechste abbuchung,was kostet mein abo,wann wird abgebucht",
                    "next payment,next charge,when am I charged",
                    "najbliższa płatność,kiedy opłata",
                    "příští platba,kdy se platí"
                ),
                execution = Run(SUBSCRIPTION_NEXT)
            )
        }
        feature(
            id = SETTINGS,
            trainingRes = training(SETTINGS),
            titleRes = t("Einstellungen", "Settings", "Ustawienia", "Nastavení"),
            descriptionRes = t("Öffnet die Einstellungen.", "Opens the settings.", "Otwiera ustawienia.", "Otevře nastavení."),
            keywordsRes = t(
                "einstellungen,optionen,konfiguration,einstellung",
                "settings,options,preferences,configuration",
                "ustawienia,opcje,konfiguracja",
                "nastavení,možnosti,konfigurace"
            ),
            icon = icon,
            route = SETTINGS,
            module = SETTINGS,
            requiresBackend = false
        ) {
            action(
                id = DARK_MODE,
                trainingRes = training(DARK_MODE),
                titleRes = t("Dunkelmodus", "Dark mode", "Tryb ciemny", "Tmavý režim"),
                descriptionRes = t("Schaltet das dunkle Design ein oder aus.", "Turns the dark theme on or off.", "Włącza lub wyłącza ciemny motyw.", "Zapne nebo vypne tmavý vzhled."),
                keywordsRes = t(
                    "dunkelmodus,dark mode,nachtmodus,dunkles design,dunkles thema",
                    "dark mode,night mode,dark theme",
                    "tryb ciemny,tryb nocny,ciemny motyw",
                    "tmavý režim,noční režim,tmavý vzhled"
                ),
                execution = Run(DARK_MODE, confirms = true)
            )
            action(
                id = SILENT_MODE,
                trainingRes = training(SILENT_MODE),
                titleRes = t("Lautlos", "Silent mode", "Tryb cichy", "Tichý režim"),
                descriptionRes = t("Schaltet den Ton der App aus oder ein.", "Turns the app's sound off or on.", "Wyłącza lub włącza dźwięk aplikacji.", "Vypne nebo zapne zvuk aplikace."),
                keywordsRes = t(
                    "lautlos,stummschalten,ton aus,ruhemodus,lautlos modus",
                    "silent mode,mute,sound off,quiet mode",
                    "tryb cichy,wycisz,dźwięk wyłączony,wyciszenie",
                    "tichý režim,ztlumit,vypnout zvuk,ztišit"
                ),
                execution = Run(SILENT_MODE, confirms = true)
            )
            action(
                id = LANGUAGE,
                trainingRes = training(LANGUAGE),
                titleRes = t("Sprache ändern", "Change language", "Zmień język", "Změnit jazyk"),
                descriptionRes = t("Stellt die Sprache der App um.", "Changes the app's language.", "Zmienia język aplikacji.", "Změní jazyk aplikace."),
                keywordsRes = t(
                    "sprache,sprache aendern,sprache umstellen,app sprache",
                    "language,change language,switch language,app language",
                    "język,zmień język,język aplikacji",
                    "jazyk,změnit jazyk,jazyk aplikace"
                ),
                execution = Flow(LANGUAGE, noFlow),
                verbs = setOf(CHANGE)
            )
        }
    }

    /** The index a host would build for [language] from this catalogue. */
    fun index(language: String): AssistantIndex = indexes.getOrPut(language) {
        val library = LibraryStrings.of(language)
        AssistantIndexBuilder.build(
            string = { id ->
                trainingTexts[id]?.let { skill -> CorpusTraining.of(language, skill).joinToString("|") { it.text } }
                    ?: if (id < 0) texts.getValue(id).getValue(language) else library.getValue(id)
            },
            language = language,
            commands = commands
        )
    }

    private val indexes = mutableMapOf<String, AssistantIndex>()

    /** Far below the ids of [t], so the two never meet. */
    private const val TRAINING_IDS = -1_000_000

    /** The library's own strings, resolved per language with the default resources as fallback. */
    private object LibraryStrings {

        private val entry = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)

        fun of(language: String): Map<Int, String> {
            val byName = read("values") + if (language == "de") emptyMap() else read("values-$language")
            return R.string::class.java.fields
                .filter { it.type == Int::class.javaPrimitiveType }
                .mapNotNull { field -> byName[field.name]?.let { field.getInt(null) to it } }
                .toMap()
        }

        private fun read(folder: String): Map<String, String> {
            val file = File("src/main/res/$folder/strings.xml")
            if (!file.exists()) return emptyMap()
            return entry.findAll(file.readText(Charsets.UTF_8)).associate { match ->
                match.groupValues[1] to match.groupValues[2]
                    .replace("\\'", "'")
                    .replace("\\\"", "\"")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
            }
        }
    }
}