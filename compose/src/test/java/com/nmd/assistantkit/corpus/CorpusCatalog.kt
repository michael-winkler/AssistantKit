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
import com.nmd.assistantkit.core.AssistantWordGroup.CREATE
import com.nmd.assistantkit.core.AssistantWordGroup.SEARCH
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
                    "erinnere mich,erinnerung anlegen,neue erinnerung,erinnerung erstellen,erinner mich,denk dran",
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
                execution = Run(APPOINTMENT_NEXT)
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