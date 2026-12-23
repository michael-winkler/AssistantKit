package com.nmd.assistantkit.core

/**
 * Words that mean the same thing - the library's own, small version of what makes a language
 * model seem to understand.
 *
 * **What a model does there.** A large model gives every word a position among the others, learnt
 * from billions of sentences, and words used alike end up close: "Termin" beside "Meeting", "löschen"
 * beside "entfernen". That nearness is why it understands a sentence whose words it was never
 * shown together. The positions are numbers nobody can read, and they are learnt from text that
 * has nothing to do with an app.
 *
 * **What this does instead.** The same nearness, written down: a **concept** is a family of words
 * one may say for another, in the four languages. Two words that share a concept count almost as
 * the same word ([AssistantEngine] scores them like an inflection), so a catalogue that wrote
 * "Termin" answers "Verabredung", and one that wrote "Fehler" answers "error". Every family is
 * readable, testable and the same on every device; nothing is learnt from anybody's sentences.
 *
 * **What belongs here.** Only words that stand in for each other in every app: everyday nouns,
 * adjectives and the like. Verbs of doing are the word groups' ([AssistantVocabulary]); a host's
 * own subjects - leave, pay, sickness, staff - stay in its catalogue (`AssistantNeutralityTest`
 * keeps them out). A word that means one thing in one app and another in the
 * next - "Störung", "Meldung", "Ansprechpartner" - is left out on purpose: a wrong family costs a
 * whole column of answers in every host at once.
 *
 * A word is found as written or by its root - one ending off ([root]) - so "Termine",
 * "Verabredungen" and "schůzku" find their family without listing every form.
 */
internal object AssistantConcepts {

    /** Whether the two words share a concept. */
    fun related(word: String, token: String): Boolean {
        if (word == token) return false
        val first = conceptsOf(word)
        if (first.isEmpty()) return false
        return conceptsOf(token).any { it in first }
    }

    /** The concepts a word belongs to, as written or by its root. */
    fun conceptsOf(word: String): Set<Int> = if (word.length < MIN_LENGTH) emptySet() else known[word]

    private val known = AssistantMemo<String, Set<Int>>(MOST_WORDS) { index[it] ?: index[root(it)] ?: emptySet() }

    /**
     * The word with one ending off, never shorter than [MIN_LENGTH]: enough to find the plural
     * and the cases of a family's word, too little to make two words of one.
     */
    private fun root(word: String): String = ENDINGS.firstOrNull {
        word.endsWith(it) && word.length - it.length >= MIN_LENGTH
    }?.let { word.dropLast(it.length) } ?: word

    /** How many concepts there are - for the knowledge table of the corpus report. */
    val families: Int get() = FAMILIES.size

    /** How many words the concepts know, across the four languages. */
    val words: Int get() = FAMILIES.sumOf { family -> AssistantVocabulary.words(family).count { it.length >= MIN_LENGTH } }

    private const val MIN_LENGTH = 4

    /** How many words are kept with their concepts - more than a catalogue has. */
    private const val MOST_WORDS = 8_192

    private val ENDINGS = listOf(
        "owie", "ami", "ach", "ych", "ich", "ego", "emu", "en", "er", "es", "em", "ow",
        "om", "ie", "ej", "ou", "um", "a", "e", "i", "o", "u", "y", "n", "s"
    )

    /** One concept per line, the four languages side by side where they have the word. */
    private val FAMILIES: List<String> = listOf(
        // Meeting someone at a time.
        "termin,verabredung,meeting,treffen,besprechung,appointment,spotkanie,wizyta,schuzka,setkani,schuzka",
        // What comes next.
        "naechste,naechster,naechsten,naechstes,kommende,kommender,kommenden,kommendes,anstehende,anstehender," +
            "next,upcoming,nastepne,nastepny,nastepna,kolejne,kolejny,najblizsze,najblizszy,pristi,dalsi",
        // Something to be done.
        "aufgabe,todo,task,chore,zadanie,ukol",
        // Something written down.
        "notiz,vermerk,memo,notizzettel,note,notatka,poznamka",
        // Something one is told.
        "nachricht,mitteilung,benachrichtigung,message,notification,wiadomosc,powiadomienie,zprava,oznameni",
        // How the app is set up.
        "einstellungen,optionen,konfiguration,settings,preferences,options,ustawienia,opcje,nastaveni,moznosti",
        // Where someone lives or something stands.
        "adresse,anschrift,address,adres,adresa",
        // The number one rings.
        "telefonnummer,rufnummer,handynummer,mobilnummer",
        // The telephone one carries.
        "handy,smartphone,mobiltelefon,cellphone,mobile,komorka,smartfon,mobil",
        // Something that does not work as it should.
        "fehler,bug,error,glitch,blad,chyba",
        // Papers.
        "dokument,dokumente,unterlagen,document,paperwork,dokumenty",
        // A picture taken.
        "foto,bild,photo,picture,image,zdjecie,fotka,fotografie,obrazek",
        // A turn of work.
        "schicht,dienst,shift,smena,dyzur",
        // A car.
        "auto,fahrzeug,pkw,dienstwagen,firmenwagen,car,vehicle,samochod,pojazd,vozidlo",
        // What opens an account.
        "passwort,kennwort,password,passcode,haslo,heslo",
        // Getting in.
        "anmelden,einloggen,login,logon,zalogowac,prihlasit",
        // Getting out.
        "abmelden,ausloggen,logout,wylogowac,odhlasit",
        // Being helped.
        "hilfe,support,unterstuetzung,help,assistance,pomoc,wsparcie,podpora",
        // The day by which something is due.
        "frist,deadline,faelligkeit,stichtag",
        // Done.
        "erledigt,abgeschlossen,completed,zakonczone,ukonczene,dokonceno",
        // Not done yet.
        "unerledigt,ausstehend,offen,pending,outstanding,unfinished,otwarte,niezrobione,otevrene,nedokoncene",
        // The one one answers to.
        "chef,chefin,vorgesetzter,vorgesetzte,boss,manager,supervisor,szef,przelozony,sef,nadrizeny",
        // The day one was born.
        "geburtstag,birthday,urodziny,narozeniny",
        // A list of what is planned.
        "kalender,terminkalender,calendar,kalendarz,kalendar",
        // People one knows.
        "kontakte,adressbuch,telefonbuch,contacts,kontakty,adresar",
        // A short text written to remember.
        "erinnerung,reminder,przypomnienie,pripominka",
        // Dark.
        "dunkel,dunkle,dunkles,dark,ciemny,tmavy",
        // Without a sound.
        "leise,stumm,lautlos,lautlosmodus,tonlos,silent,mute,muted,quiet,cicho,wyciszony,wyciszenie,bezglosny,tise,ztlumeni,potichu"
    )

    /** Word and root to the concepts they belong to. */
    private val index: Map<String, Set<Int>> by lazy {
        val map = HashMap<String, MutableSet<Int>>()
        FAMILIES.forEachIndexed { concept, family ->
            AssistantVocabulary.words(family).filter { it.length >= MIN_LENGTH && ' ' !in it }.forEach { word ->
                map.getOrPut(word) { mutableSetOf() } += concept
                map.getOrPut(root(word)) { mutableSetOf() } += concept
            }
        }
        map
    }
}