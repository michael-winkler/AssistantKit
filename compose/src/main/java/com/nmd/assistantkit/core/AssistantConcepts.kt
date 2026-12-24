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
        "termin,verabredung,meeting,treffen,besprechung,veranstaltung,ereignis,ereignisse,event,kalendereintrag," +
            "appointment,spotkanie,spotkania,wizyta,wydarzenie,wydarzenia,schuzka,setkani,udalost",
        // What comes next.
        "naechste,naechster,naechsten,naechstes,kommende,kommender,kommenden,kommendes,anstehende,anstehender," +
            "next,upcoming,nastepne,nastepny,nastepna,kolejne,kolejny,najblizsze,najblizszy,pristi,dalsi",
        // Something to be done.
        "aufgabe,todo,task,chore,zadanie,ukol",
        // Something written down.
        "notiz,vermerk,memo,notizzettel,note,notatka,poznamka",
        // Something one is told.
        "nachricht,mitteilung,benachrichtigung,message,notification,wiadomosc,powiadomienie,zprava,oznameni," +
            "email,mail,posteingang,postfach,mailbox,inbox,skrzynka,poczta,posta,schranka",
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
        "dokument,dokumente,unterlagen,dateien,document,paperwork,files,dokumenty,plik,pliki,soubor,soubory",
        // A picture taken.
        "foto,bild,fotogalerie,schnappschuss,photo,picture,image,gallery,snapshot,zdjecie,fotka,fotografie,obrazek,galeria,galerie",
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
        "leise,stumm,lautlos,lautlosmodus,tonlos,silent,mute,muted,quiet,cicho,wyciszony,wyciszenie,bezglosny,tise,ztlumeni,potichu," +
            "silence,silenced,stummschalten,stummstellen,wycisz,wyciszyc,ztlum,ztlumit,ztisit",
        // What one takes when ill.
        "medikament,medikamente,medizin,arznei,arzneimittel,tablette,tabletten,medicine,medicines,medication,medications,meds,pills,tablets,lekarstwo," +
            "leki,tabletka,tabletki,leky,prasky,tabletky",
        // What is watered.
        "pflanze,pflanzen,blume,blumen,zimmerpflanzen,plant,plants,flowers,flower,kwiaty,kwiatki,rosliny,kvetiny,rostliny,kytky",
        // What is bought, and the list of it.
        "einkauf,einkaufen,einkaufe,einkaufsliste,einkaufszettel,shopping,groceries,grocery,zakupy,zakupow,zakupowa,nakup,nakupy,nakupni,nakupu",
        // Being away.
        "reise,reisen,trip,trips,journey,podroz,podroze,podrozy,wycieczka,cesta,cesty,vylet",
        // What was paid for things.
        "ausgabe,ausgaben,ausgegeben,kosten,expense,expenses,spending,spendings,spent,wydatek,wydatki,wydatkow,wydalem,wydalam,vydaj,vydaje,utratil,utratila," +
            "utrata,utraty",
        // What is on its way to somebody.
        "paket,pakete,paeckchen,sendung,sendungen,lieferung,lieferungen,parcel,parcels,package,packages,delivery,deliveries,shipment,shipments,paczka,paczki," +
            "przesylka,przesylki,dostawa,balik,baliky,balicek,zasilka,zasilky",
        // What the days were like.
        "tagebuch,tagebucheintrag,journal,diary,dziennik,pamietnik,denik,denicek",
        // A page to come back to.
        "lesezeichen,bookmark,bookmarks,zakladka,zakladki,zalozka,zalozky",
        // What is paid for month after month.
        "abonnement,abonnements,subscription,subscriptions,subskrypcja,subskrypcje,abonament,abonamenty,predplatne",
        // What one means to do every day.
        "gewohnheit,gewohnheiten,habit,habits,nawyk,nawyki,navyk,navyky,zvyk,zvyky",
        // What counts down.
        "timer,countdown,eieruhr,kuechentimer,kurzzeitwecker,minutnik,minutka,odpocet",
        // What one learns with.
        "karteikarte,karteikarten,lernkarten,vokabelkarten,flashcard,flashcards,fiszka,fiszki,karticky",
        // What earns points in a shop.
        "kundenkarte,kundenkarten,bonuskarte,treuekarte,punktekarte",
        // What the app speaks.
        "sprache,sprachen,language,languages,jezyk,jezyki,jazyk,jazyky",
        // Moving to stay fit.
        "training,workout,workouts,sporteinheit,trening,treningi,treninky",
        // Getting somebody out of bed.
        "weck,wecken,geweckt,weckst,weckt,aufwecken,wachmachen,wake,waking,woken,awaken,obudz,obudzic,zbudz,budz,budzic,vzbud,vzbudit,probud"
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