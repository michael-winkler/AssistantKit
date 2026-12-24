package com.nmd.assistantkit.core


/**
 * The semantic role a word plays beside the subject of a command.
 *
 * A command names the groups it accepts; its feature supplies the subject. "Erstellen" and
 * "kopieren" are deliberately different groups: a booking that is copied is not a booking that
 * is created, and one synonym list for both would make the assistant guess between two skills
 * that each have a perfectly clear word of their own.
 */
enum class AssistantWordGroup {
    CREATE, REQUEST, TAKE, COPY, SHOW, OPEN, START, STOP, REPORT, PLANNED, DESIRE, BALANCE,
    CANCEL, REMAINDER, SEARCH, CHANGE;

    companion object {

        /**
         * The groups whose words are an instruction rather than a description.
         *
         * They are what [AssistantVocabulary.commandWords] hands the matcher: a sentence carrying
         * one of them is telling the assistant to do something, and an explanation is then the
         * wrong answer however well its text happens to match (see `AssistantEngine.understand`).
         *
         * [PLANNED] describes a thing, [DESIRE] and [BALANCE] belong to questions - "wie viel ist
         * noch uebrig" is asked, not ordered. None of the three is a command, and counting them
         * as one would hand the bonus to the very sentences the help is right about.
         */
        val COMMANDS: Set<AssistantWordGroup> =
            setOf(CREATE, REQUEST, TAKE, COPY, SHOW, OPEN, START, STOP, REPORT, SEARCH, CHANGE)
    }
}

/**
 * Reusable word groups, not complete sentences.
 *
 * **Why this is in the module.** "Anlegen", "eintragen" and "mach rein" mean the same thing no
 * matter which app is listening - they are properties of the language, not of a catalogue. Kept
 * here, a verb added once reaches every skill of every host app; kept in the app, the second host
 * would start its own list, and the two would differ within a month.
 *
 * **What stays outside.** The subjects - "Arbeitszeit", "Urlaub", "Fahrtkosten" - are the host's:
 * its catalogue decides which words a feature answers to. This object only knows how to say "do
 * it" in four languages. A host app spells its subjects in its own resources - the module's
 * `strings.xml` holds only what the conversation itself says.
 *
 * **What the catalogue's own keywords are for.** They are the compatibility baseline: the engine
 * adds up phrase hits, so removing a historical entry silently re-weights a skill. New wordings are
 * composed **on top** of them and only where they add a genuinely new condition (see [keywords]).
 *
 * An entry may go when the composition writes it back **word for word** - "arbeitszeit erfassen" is
 * a subject and a [AssistantWordGroup.CREATE] verb, and the catalogue declares both. Twenty-two of
 * them did, and the expanded lists came out byte for byte identical. What may **not** go is an
 * entry whose word order the composition does not reproduce ("starte arbeitszeit" against
 * "arbeitszeit starten"): the composed phrase is then filtered out as a wording already known, and
 * the two points a keyword earns for standing in the sentence as written go with it. The check is
 * not a judgement - build the expanded keywords before and after and compare the sets.
 */
object AssistantVocabulary {

    /**
     * The word groups of one language - what the semantic layer reads a sentence with.
     *
     * The same data the keywords are composed from, handed out rather than copied: a verb added to
     * a group is a verb the semantic layer knows the same day, and there is no second list to keep
     * in step (see [AssistantSemantics]).
     */
    fun groups(language: String): Map<AssistantWordGroup, List<String>> =
        families[language].orEmpty()

    /**
     * A comma-separated resource as single, normalised words - read the way an input is read
     * ([AssistantEngine.tokenize]), so that "don't" in a list is the "dont" of a sentence.
     */
    fun words(text: String): List<String> = text.split(",")
        .map { AssistantEngine.tokenize(it).joinToString(" ") }
        .filter { it.isNotBlank() }

    /**
     * The words that make a sentence an instruction, for the language given.
     *
     * Only whole words: a two-word entry like "mach rein" says nothing on its own once it is
     * split, and "rein" in a sentence is not a command.
     */
    fun commandWords(language: String): Set<String> = families[language].orEmpty()
        .filterKeys { it in AssistantWordGroup.COMMANDS }
        .values.flatten()
        .filterNot { ' ' in it }
        .toSet()

    /** A desire such as "will" carries intent when combined with a subject. */
    fun stopWords(text: String, language: String): Set<String> = words(text).toSet() -
            families[language]?.get(AssistantWordGroup.DESIRE).orEmpty().filterNot { ' ' in it }
                .toSet()

    /**
     * The keywords of one skill: what its catalogue entry says, plus the wordings that follow
     * from it.
     *
     * @param text the catalogue's own comma-separated keywords.
     * @param language the app's language; an unknown one simply adds nothing.
     * @param subjects the feature's subject words, which the verbs are combined with.
     * @param verbs the groups this command accepts.
     * @param stopWords words that carry no evidence, skipped when comparing.
     */
    fun keywords(
        text: String,
        language: String,
        subjects: List<String> = emptyList(),
        verbs: Set<AssistantWordGroup> = emptySet(),
        stopWords: Set<String> = emptySet()
    ): List<String> {
        val groups = families[language].orEmpty()
        // **Only words that can stand in for each other are swapped.** "noch" and "schon" share a
        // group because both look at a state - and say the opposite about it; "offen" and "steht
        // zu" both count what is left, in two different sentences. Swapped into "was ist noch
        // offen" they wrote "was ist schon offen" and "was ist noch steht zu", and the second
        // took "Was steht heute noch an" away from the appointments on the word "steht" alone.
        val synonyms = groups.filterKeys { it !in NOT_INTERCHANGEABLE }
        val written = words(text)
        // What the app wrote stays as written - "was steht auf" and "was steht in" are two phrases
        // to it, even if they share every word but the stop words. Only the swapped-in variants
        // are dropped where they repeat a condition already there.
        val seen = written.map { signature(it, stopWords) }.toMutableSet()
        val legacy = (written + written.flatMap { keyword ->
            synonyms.values.fold(listOf(keyword)) { variants, family ->
                variants.flatMap { variant ->
                    val padded = " $variant "
                    // "Phone book" books nothing: an English verb never stands behind its object.
                    val verb = family.firstOrNull { " $it " in padded && it != variant && !(language == "en" && variant.endsWith(" $it")) }
                    if (verb == null) listOf(variant) else family.map { synonym ->
                        padded.replace(" $verb ", " $synonym ").trim()
                    }
                }
            }.filter { it !in written && seen.add(signature(it, stopWords)) }
        }).distinct()

        // The engine already recognises long word prefixes. Expanding both "arbeitszeit" and
        // "arbeitszeiten" would reward the same evidence twice and distort the ranking.
        val distinctSubjects = subjects.filterNot { subject ->
            subjects.any {
                it != subject && it.length >= AssistantEngine.INFLECTION_LENGTH && subject.startsWith(
                    it
                )
            }
        }

        // Preserve historical scores, but never add a second ordering or filler-word variation
        // of an existing condition. More synonyms must not mean more votes for one input.
        val known = legacy.map { signature(it, stopWords) }.toMutableSet()
        val composed = distinctSubjects.flatMap { subject ->
            verbs.flatMap { group -> groups[group].orEmpty().map { "$subject $it" } }
        }.filter { phrase ->
            val signature = signature(phrase, stopWords)
            signature.size >= 2 && known.add(signature)
        }
        return legacy + composed
    }

    /**
     * A condition without its order and filler words. "trag urlaub ein" and "trage urlaub ein" with
     * "trag" swapped in say the same thing twice - one vote is all a condition gets.
     *
     * A keyword made only of such words keeps them: "kopieren" and "duplizieren" are two keywords,
     * not two empty conditions of which the second would go.
     */
    private fun signature(phrase: String, stopWords: Set<String>): List<String> {
        val tokens = AssistantEngine.tokenize(phrase)
        return tokens.filterNot { it in stopWords }.ifEmpty { tokens }.distinct().sorted()
    }

    /** The groups whose words belong together without meaning the same (see [keywords]). */
    private val NOT_INTERCHANGEABLE = setOf(
        AssistantWordGroup.REMAINDER, AssistantWordGroup.BALANCE, AssistantWordGroup.PLANNED
    )

    /** Longest first, so that "trage ein" is replaced before "trag". */
    private fun family(variants: String): List<String> = words(variants)
        .sortedByDescending { it.length }

    private val families = mapOf(
        "de" to mapOf(
            AssistantWordGroup.CREATE to family(
                // "mach" stands alone as well as in "mach rein". It only ever counts together with
                // the subject - the composed keyword is "urlaub mach", never "mach" on its own -
                // and without it the plainest way anyone asks for a day off ("Mach fuer morgen
                // Urlaub") reached nothing but the module's own door.
                "erstellen,anlegen,eintragen,erfassen,eingeben,hinzufuegen,aufschreiben," +
                        "nachtragen,nachpflegen,nachbuchen," +
                        "trage ein,trag ein,lege an,leg an,fuege hinzu,schreibe auf,schreib auf," +
                        "mach rein,mache rein,mache,mach," +
                        // "Setz das auf die Liste", "nimm das als Aufgabe auf": putting a thing
                        // somewhere is creating it there. Not "nimm auf": without its particle
                        // it is the TAKE word "nimm". The matcher glues the particle back onto the
                        // verb it walked off from, so "nimm ... auf" is read as "aufnimm".
                        "setzen,setze,setz,aufnehmen,aufnimm,aufnehme,packen,packe,pack," +
                        "planen,plane,einplanen,einplane,festlegen,festlege,festleg," +
                        // "Trag mir für Montag einen Termin in den Kalender", "Merk mir den Termin
                        // vor", "Halte das fest", "Füg Rasen mähen auf die Liste": the verb without
                        // the particle a dictionary would give it, as people say it.
                        "trag,trage,vormerken,vormerke,vormerk,festhalten,festhalte,festhalt,fuege,fueg"
            ),
            // No "stellen": the Stellenausschreibungen own that word as a noun, and a verb group
            // is multiplied across every capability that names it - "Urlaubsantrag stellen" went
            // to the job postings the moment the noun in front of it was mistyped.
            AssistantWordGroup.REQUEST to family(
                "beantragen,einreichen,anfordern,reiche ein,abgeben,gib ab,gebe ab"
            ),
            AssistantWordGroup.REPORT to family(
                "melden,melde,meld,mitteilen,teile mit,bescheid geben"
            ),
            AssistantWordGroup.TAKE to family("nehmen,nehme,nimm"),
            AssistantWordGroup.COPY to family(
                "kopieren,kopiere,kopier,duplizieren,uebernehmen,uebernimm,uebertragen"
            ),
            // Deliberately short. Every word here is multiplied by every subject of every
            // capability that asks for the group, so a loose one does not cost one wrong match but
            // a whole column of them - "nachsehen" and "nachschauen" were quietly claiming every
            // sentence with the word "nach" in it.
            AssistantWordGroup.SHOW to family("anzeigen,zeigen,zeige,zeig,ansehen,anschauen"),

            // **Opening is not showing, and the difference is a whole screen.** "Zeig mir die
            // Arbeitszeiten" may well mean the evaluation - that is what showing is. "Oeffne die
            // Arbeitszeiten" means the module and nothing else. While both verbs sat in one group,
            // the evaluation carried the subject noun with a [SHOW] verb attached and took every
            // sentence that asked to open the thing.
            AssistantWordGroup.OPEN to family(
                "oeffnen,oeffne,aufmachen,aufrufen,wechsle zu"
            ),
            // "anmachen", "einschalten": the matcher glues "mach ... an" into "anmach".
            AssistantWordGroup.START to family(
                "starten,starte,beginnen,beginne,anfangen,fange an,fang an,loslegen," +
                        "anmachen,anmach,einschalten,einschalt"
            ),
            AssistantWordGroup.STOP to family(
                "beenden,beende,stoppen,stoppe,aufhoeren,hoere auf,hoer auf,schluss machen," +
                        "ausmachen,ausmach,ausschalten,ausschalt"
            ),
            // Changing what is there: an address, a bank account, an entry.
            AssistantWordGroup.CHANGE to family(
                "aendern,aendere,aender,geaendert,korrigieren,korrigiere,anpassen"
            ),
            AssistantWordGroup.CANCEL to family(
                "stornieren,storniere,storno,loeschen,loesche,entfernen,entferne,zuruecknehmen," +
                        "zurueckziehen,abbrechen,brich ab,rueckgaengig,widerrufen,absagen,absage," +
                        "weg mit,mach weg,wegmachen,loswerden,leeren,leere"
            ),
            // Looking for one thing in a list. "Wo ist ..." is read as "suchen" by the matcher
            // (see `AssistantEngine.words`), so the first word stays the infinitive.
            AssistantWordGroup.SEARCH to family(
                "suchen,suche,such,finden,finde,durchsuchen,durchsuche"
            ),
            AssistantWordGroup.PLANNED to family("geplanter,geplanten"),
            AssistantWordGroup.DESIRE to family("moechte,brauche,haette gern,haett gern,will"),
            // "wie steht" asks how a stock stands ("Wie steht mein Konto"); "steht zu" is what one
            // is entitled to and is read as "zusteht" - the particle is glued back on.
            AssistantWordGroup.BALANCE to family(
                "uebrig,restlich,verbleibend,wie viel,wie viele,wieviel,steht zu,stehen zu,offen," +
                        "wie steht"
            ),
            // The two words a sentence looks at a state with: what is **still** to be done and
            // what has **already** been done. Both turn a sentence about doing something into a
            // sentence about where that thing stands. The further wordings for the first -
            // "uebrig", "restlich", "verbleibend" - already stand in [BALANCE].
            AssistantWordGroup.REMAINDER to family("noch,schon,bereits")
        ),
        "en" to mapOf(
            AssistantWordGroup.CREATE to family(
                "create,add,enter,log,record,book,write down,make,put,set up,schedule,arrange,plan,pencil in"
            ),
            AssistantWordGroup.REQUEST to family("request,apply for,submit,hand in,ask for,file"),
            AssistantWordGroup.REPORT to family("report,notify,tell,inform,let know,flag"),
            AssistantWordGroup.COPY to family("copy,duplicate,repeat"),
            AssistantWordGroup.SHOW to family("show,display,bring up,pull up"),
            AssistantWordGroup.OPEN to family("open,go to,launch,navigate to,switch to"),
            AssistantWordGroup.START to family("start,begin,turn on,switch on,enable,activate"),
            AssistantWordGroup.STOP to family("stop,end,finish,turn off,switch off,disable,deactivate,pause"),
            AssistantWordGroup.DESIRE to family("want,need,would like,wanna,wish"),
            AssistantWordGroup.TAKE to family("take"),
            AssistantWordGroup.SEARCH to family("search,find,look for,look up,locate,track down,check for"),
            AssistantWordGroup.CHANGE to family("change,changed,edit,update,correct,modify,adjust,alter,rename"),
            AssistantWordGroup.BALANCE to family("remaining,left,how much,how many"),
            AssistantWordGroup.REMAINDER to family("still,already"),
            AssistantWordGroup.CANCEL to family("cancel,delete,remove,withdraw,undo,revoke,clear,get rid of,wipe,erase,discard,scrap,call off,abort")
        ),
        "pl" to mapOf(
            AssistantWordGroup.CREATE to family(
                "wprowadz,wprowadź,dodaj,zarejestruj,utworz,utwórz,zapisz,zrob,zrób,napisz," +
                        "dodac,dodać,utworzyc,utworzyć,stworz,stwórz,stworzyc,stworzyć,wpisz,wpisac,wpisać," +
                        "zapisac,zapisać,dopisz,ustaw,ustawic,ustawić," +
                        "zorganizuj,zorganizowac,zorganizować,zaplanuj,zaplanowac,zaplanować,umow,umów,umowic,umówić"
            ),
            AssistantWordGroup.COPY to family("skopiuj,kopiuj,duplikuj"),
            AssistantWordGroup.SHOW to family("pokaz,pokaż,wyswietl,wyświetl,pokazac,pokazać,wyswietlic,wyświetlić,zobacz"),
            AssistantWordGroup.OPEN to family("otworz,otwórz,przejdz,przejdź,otworzyc,otworzyć,przejsc,przejść"),
            AssistantWordGroup.REPORT to family("zglos,zgłoś,zglosic,zgłosić,powiadom,powiadomic,powiadomić"),
            AssistantWordGroup.DESIRE to family("chce,chcę,potrzebuje,potrzebuję,chcialbym,chciałbym,chcialabym,chciałabym"),
            AssistantWordGroup.REQUEST to family("wnioskuj,zloz wniosek,złóż wniosek"),
            AssistantWordGroup.TAKE to family("wez,weź"),
            AssistantWordGroup.SEARCH to family("szukaj,znajdz,znajdź,wyszukaj,poszukaj,szukac,szukać,znalezc,znaleźć,wyszukac,wyszukać"),
            AssistantWordGroup.START to family("zacznij,rozpocznij,startuj,uruchom,zaczac,zacząć,rozpoczac,rozpocząć,uruchomic,uruchomić,wlacz,włącz,wlaczyc,włączyć"),
            AssistantWordGroup.CHANGE to family("zmien,zmień,zmienil,zmienił,edytuj,popraw,zaktualizuj,zmienic,zmienić,edytowac,edytować,poprawic,poprawić"),
            AssistantWordGroup.STOP to family("zakoncz,zakończ,zatrzymaj,skoncz,skończ,zakonczyc,zakończyć,zatrzymac,zatrzymać,wylacz,wyłącz,wylaczyc,wyłączyć"),
            AssistantWordGroup.BALANCE to family("pozostaly,pozostały,ile,zostalo,zostało"),
            AssistantWordGroup.REMAINDER to family("jeszcze,juz,już"),
            AssistantWordGroup.CANCEL to family("anuluj,usun,usuń,wycofaj,skasuj,odwolaj,odwołaj,wyczysc,wyczyść,usunac,usunąć,anulowac,anulować,skasowac,skasować,wyczyscic,wyczyścić")
        ),
        "cs" to mapOf(
            AssistantWordGroup.CREATE to family(
                "zadej,pridej,přidej,zaevidovat,vytvor,vytvoř,zapis,zapiš,udelej,udělej,napis,napiš," +
                        "pridat,přidat,vytvorit,vytvořit,zapsat,udelat,udělat,zadat,napsat," +
                        "zorganizuj,zorganizovat,naplanuj,naplánuj,naplanovat,naplánovat,domluv,domluvit,pripis,připiš"
            ),
            AssistantWordGroup.COPY to family("kopiruj,kopíruj,zkopiruj,zkopíruj,duplikuj"),
            AssistantWordGroup.SHOW to family("ukaz,ukaž,zobraz,ukazat,ukázat,zobrazit"),
            AssistantWordGroup.OPEN to family("otevri,otevři,prejdi,přejdi,otevrit,otevřít,prejit,přejít"),
            AssistantWordGroup.REPORT to family("nahlas,nahlaš,nahlasit,nahlásit,oznam,oznamit,oznámit"),
            AssistantWordGroup.DESIRE to family("chci,potrebuji,potřebuji,chtel bych,chtěl bych,chtela bych,chtěla bych"),
            AssistantWordGroup.REQUEST to family("zazadat,zažádat,podat zadost,podat žádost"),
            AssistantWordGroup.TAKE to family("vzit,vzít"),
            AssistantWordGroup.SEARCH to family("hledej,najdi,vyhledej,hledat,najit,najít"),
            AssistantWordGroup.START to family("zacni,začni,spust,spusť,zahaj,zacit,začít,spustit,zapni,zapnout"),
            AssistantWordGroup.CHANGE to family("zmen,změň,zmenil,změnil,uprav,oprav,aktualizuj,zmenit,změnit,upravit,opravit"),
            AssistantWordGroup.STOP to family("ukonci,ukonči,zastav,skonci,skonči,ukoncit,ukončit,zastavit,vypni,vypnout"),
            AssistantWordGroup.BALANCE to family("zbyvajici,zbývající,kolik,zbyva,zbývá"),
            AssistantWordGroup.REMAINDER to family("jeste,ještě,uz,už"),
            AssistantWordGroup.CANCEL to family("zrus,zruš,smaz,smaž,odstran,odstraň,stornovat,vymaz,vymaž,zrusit,zrušit,smazat,odstranit,vymazat")
        )
    )
}