package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Questions for what is on: "What's happening this weekend", "Bin ich Freitag frei", "When is the party".
 *
 * None of them names the calendar, and there is no other place in an app that could answer them. What
 * gives them away is that nothing else is left in the sentence: a day, and the small words people use
 * for having something on. "What's the weather this weekend" has a word left over, and it is about that.
 * The other shape asks when something takes place that people put into calendars (see [AssistantKinds]) -
 * and not when it opens, which no calendar knows.
 */
internal object AssistantAgenda {

    /** Whether [query] asks for what is on. */
    fun isMeant(query: String, language: String, today: LocalDate): Boolean {
        val words = WORDS[language] ?: return false
        if (AssistantAims.of(query, language) != AssistantAim.LOOK) return false
        val said = AssistantEngine.tokenize(query)
        if (isAnywhere(query, language)) return false
        return said.none { it in words.others } && (
            asksForDay(said, query, words, today, AssistantAims.isShown(query, language)) || asksWhen(said, words, language) || asksAbout(said, query, words, today, language))
    }

    /** "Wo ist **das Konzert am Freitag**", "Tell me all about **the tournament on the third**" - and not who won it. */
    private fun asksAbout(said: List<String>, query: String, words: Words, today: LocalDate, language: String): Boolean {
        val dated = AssistantPeriods.words(query, today)
        if (dated.isEmpty() || said.none { isOccasion(it, words, language) }) return false
        return said.all {
            isOccasion(it, words, language) || it in dated || it in words.small || it in words.spans || it in words.clock || it in words.busy || it in ASKING_ABOUT ||
                AssistantNumbers.of(it) != null || AssistantTimes.isHour(it)
        }
    }

    /** "Fußball**spiel**" is one of the matches. */
    private fun isOccasion(word: String, words: Words, language: String): Boolean = word in words.occasions ||
        language == "de" && words.occasions.any { word.length > it.length + 2 && word.endsWith(it) } ||
        AssistantKinds.of(word, language).let { it == AssistantKinds.Kind.OCCASION || it == AssistantKinds.Kind.VISIT }

    private val ASKING_ABOUT = words(
        "informationen information infos info details alles mehr genaueres wo wer nenne nenn gib about all more where who everything known find out " +
            "informacje informacji szczegoly wszystko wiecej gdzie kto o podrobnosti informace vsechno vic kde kdo"
    )

    private fun asksForDay(said: List<String>, query: String, words: Words, today: LocalDate, isShown: Boolean): Boolean {
        val dated = AssistantPeriods.words(query, today)
        // "My day", "Wie sieht meine Woche aus".
        val isOwnDay = said.any { it in words.spans } && said.any { it in words.own }
        // "Was hab ich zwischen zwölf und drei zu tun" is about the hours, "was hab ich zu tun" about the tasks.
        val isTimed = said.any { it in words.clock } && said.any { AssistantTimes.isHour(it) }
        val left = said.filter {
            it !in dated && it !in words.small && it !in words.spans && it !in words.clock && AssistantNumbers.of(it) == null && !AssistantTimes.isHour(it) &&
                !(isTimed && it in words.doing)
        }
        // "Zeig mir mal **den Dezember**", "Show me **tomorrow**": nothing but a day.
        if (dated.isNotEmpty() && isShown && left.isEmpty()) return true
        if (left.any { it !in words.busy && it !in words.plans }) return false
        // "What's my schedule" needs no day.
        if (left.any { it in words.plans } && (isOwnDay || dated.isNotEmpty() || said.any { it in words.own })) return true
        val isDated = isOwnDay || dated.isNotEmpty()
        // "What's on Saturday", "Have I got anything on Saturday" - but "what is today" asks for the date.
        return isDated && (left.isNotEmpty() || isTimed && said.any { it in words.doing } ||
            said.first() in words.what && said.any { it in words.at || it in HAVING_ON || AssistantPeriods.monthOf(it) != null })
    }

    private fun asksWhen(said: List<String>, words: Words, language: String): Boolean =
        words.whens.any { asked -> said.take(MOST_LEADING + asked.size).windowed(asked.size).any { it == asked } } &&
            said.none { it in words.opening } &&
            said.any { isOccasion(it, words, language) || AssistantKinds.of(it, language) == AssistantKinds.Kind.SPORT && said.any(BEGINNING::contains) }

    /** "Was **hab** ich morgen", "Co **mam** jutro". */
    private val HAVING_ON = words("habe hab haben mam mamy mame")

    private val BEGINNING = words("beginnt faengt startet start starts begin begins zaczyna rozpoczyna zacina zacne")

    /**
     * Whether [query] says what is on at a day and a time, and no more: "Ich bin morgen um drei beim Friseur",
     * "The plumber comes on Monday at nine", "**Add** running on Sunday at ten". Nothing is asked there, no part
     * of the app is named, and there is one place for what has a day and a time.
     */
    fun isEntered(query: String, language: String, today: LocalDate): Boolean {
        val words = WORDS[language] ?: return false
        val said = AssistantEngine.tokenize(query)
        val isRight = when (AssistantAims.of(query, language)) {
            AssistantAim.MAKE -> said.any { it in words.entering }
            null -> !query.trimEnd().endsWith('?') && said.none { it in words.past } && said.firstOrNull() !in words.conditions
            else -> false
        }
        if (!isRight || AssistantTimes.times(query).isEmpty()) return false
        val days = AssistantDates.days(query, today)
        // "I drink coffee every morning at eight" tells of a habit, "every Thursday at five" of something to go to.
        if (days.isEmpty() || days.any { it < today } || AssistantRepeats.of(query)?.weekdays?.isEmpty() == true) return false
        val dated = AssistantPeriods.words(query, today)
        return AssistantAims.heads(query, language).none { AssistantKinds.of(it, language) in EVERYDAY } && said.any {
            it.length >= SHORTEST && it !in dated && it !in words.small && it !in words.spans && it !in words.clock && it !in words.entering && it !in words.busy &&
                AssistantNumbers.of(it) == null && !AssistantTimes.isHour(it)
        }
    }

    /** Whether [word] is what one calls one's plan. */
    fun isPlan(word: String, language: String): Boolean = WORDS[language]?.let { word in it.plans } == true

    /** Whether [query] asks what is on around here or in some town: "Welche Veranstaltungen gibt es **in der Nähe**". No calendar of one's own knows. */
    fun isAnywhere(query: String, language: String): Boolean = AssistantEngine.tokenize(query).let { said ->
        said.any { it in AROUND } && said.none { it in WORDS[language]?.own.orEmpty() && it !in ME } ||
            said.any { it in PUBLIC } && said.none { it in WORDS[language]?.own.orEmpty() } && said.any { AssistantKinds.of(it, language) == AssistantKinds.Kind.PLACE }
    }

    private val AROUND = words(
        "naehe umgebung lokal lokale lokalen lokales standort gegend nearby local location vicinity area poblizu okolicy lokalne lokalnych lokalny pobliska pobliskie " +
            "okoli blizkosti mistni poblizku"
    )
    private val ME = words("ich mir mein meine meinen meinem meiner i my me mi mnie moj moja moje mojej moim me muj moje mem meho we")
    private val PUBLIC = words("veranstaltungen veranstaltung events event wydarzenia wydarzenie imprezy akce udalosti")

    /** The shortest word that says what is on. */
    private const val SHORTEST = 3

    /** Whether [query] wants what one calls one's plan gone, and names nothing else: "Lösch meinen **Plan** für heute", "Clear my **schedule**". */
    fun isCleared(query: String, language: String, today: LocalDate): Boolean {
        val words = WORDS[language] ?: return false
        if (AssistantAims.of(query, language) != AssistantAim.TAKE) return false
        val said = AssistantEngine.tokenize(query)
        return said.any { it in words.plans } && (said.any { it in words.own } || AssistantPeriods.words(query, today).isNotEmpty())
    }

    /** Whether [query] tells of something that is over: "Heute **war** ich joggen". */
    fun isPast(query: String, language: String): Boolean = AssistantEngine.tokenize(query).let { said ->
        val words = WORDS[language] ?: return false
        said.any { it in words.past } || language == "de" && said.any { it in HAVING } && said.last().let { it.startsWith("ge") || it.endsWith("t") }
    }

    private val HAVING = words("hab habe haben bin sind")

    /** What has a place of its own, whenever it is to be bought, taken or watered - or none in an app like this. */
    private val EVERYDAY = setOf(
        AssistantKinds.Kind.GOODS, AssistantKinds.Kind.MEDICINE, AssistantKinds.Kind.PLANT, AssistantKinds.Kind.MONEY, AssistantKinds.Kind.ELSEWHERE
    )

    /** "**Um** wie viel Uhr", "**o** której". */
    private const val MOST_LEADING = 1

    /**
     * What one language asks for its day with.
     *
     * @property what the words such a question starts with, and [at] what stands before the day in it.
     * @property whens the ways to ask for a time.
     * @property busy what one says for having something on, and [plans] what a list of it is called.
     * @property spans what one calls one's own: "my **day**".
     * @property clock what belongs to a time of day.
     * @property small the words that say nothing here.
     * @property others whom somebody else's day belongs to: "are **you** free".
     * @property occasions what takes place only when it is asked when: "the **match**".
     * @property opening what makes a place of it: "when does the doctor **open**".
     * @property doing what one has to do between two times of a day, and not some day.
     * @property entering the verbs that put something down for a day.
     * @property past what is over, and [conditions] what is not certain.
     */
    private class Words(
        what: String, at: String, whens: String, busy: String, plans: String, spans: String, own: String, clock: String, small: String, others: String,
        occasions: String, opening: String, doing: String, entering: String, past: String, conditions: String
    ) {
        val doing = words(doing)
        val entering = words(entering)
        val past = words(past)
        val conditions = words(conditions)
        val what = words(what)
        val at = words(at)
        val whens = whens.split(',').map { it.trim().split(' ') }
        val busy = words(busy)
        val plans = words(plans)
        val spans = words(spans)
        val own = words(own)
        val clock = words(clock)
        val small = words(small)
        val others = words(others)
        val occasions = words(occasions)
        val opening = words(opening)
    }

    private fun words(text: String): Set<String> = text.split(' ').filter { it.isNotBlank() }.toSet()

    private val WORDS = mapOf(
        "de" to Words(
            what = "was", at = "am an fuer im in ueber",
            whens = "wann,um wie viel uhr,wie viel uhr,um wieviel uhr,welcher uhrzeit,welche uhrzeit",
            busy = "los vor vorhaben vorhabe vorhabt passiert geschieht statt findet liegt anliegt ansteht steht an geplant verplant geplantes irgendwo irgendwas " +
                "etwas frei zeit beschaeftigt verfuegbar mache machen unternehmen",
            plans = "plan plaene plaenen tagesplan wochenplan zeitplan terminplan arbeitsplan tagesablauf programm agenda",
            spans = "tag woche wochenende monat abend morgen vormittag nachmittag", own = "ich mein meine meinen meinem meiner wir unser unsere unserem",
            clock = "uhr um von bis zwischen ab gegen vormittag vormittags mittag mittags nachmittag nachmittags abend abends nacht nachts frueh morgens",
            small = "was wie ist sind gibt gibts es habe hab haben ich wir mein meine meinen meinem meiner unser unsere bin bei mir uns da so denn noch schon alles " +
                "sonst eigentlich heute dieses diese diesen diesem am an im in der die das den dem fuer auf ueber und oder mal bitte sag sage zeig zeige nenn sieht " +
                "schaut aus sein muss soll nochmal gerade jetzt ein eine einen irgendwelche welche welcher welchen guck schau nach pruef pruefe",
            others = "du dein deine deinen euer eure ihr sie",
            occasions = "spiel match partie abendessen mittagessen essen film vorstellung show anpfiff",
            opening = "offen geoeffnet oeffnet oeffnen macht auf zu schliesst schliessen geschlossen oeffnungszeiten sprechstunde",
            doing = "zu tun", entering = "trag trage eintragen eintrage setz setze setzen plan plane planen einplanen buch buche buchen vormerken",
            past = "war waren warst hatte hatten gestern vorgestern wurde wurden ging kam", conditions = "wenn falls sobald ob"
        ),
        "en" to Words(
            what = "what whats", at = "on at in for", whens = "when,whens,what time,at what time",
            busy = "happening going on up doing do have got anything something anywhere somewhere be scheduled planned free busy available booked look looks looking like",
            plans = "plan plans schedule agenda diary program programme itinerary", spans = "day week weekend month morning afternoon evening",
            own = "i my we our", clock = "am pm a p m o clock noon midnight between and from until till to at by around morning afternoon evening night",
            small = "what whats what's s is are am was do does did have has got i we my our the a an any to on in for at of with there this that me us so far still " +
                "already else please tell show give how can today it be will should all check see look if whether",
            others = "you your he she his her their they",
            occasions = "game match dinner lunch brunch show movie film kickoff play ceremony", opening = "open opens opening close closes closed closing hours",
            doing = "to do", entering = "add put enter schedule book plan pencil log", past = "was were had went took did got came yesterday ago", conditions = "if when once unless"
        ),
        "pl" to Words(
            what = "co", at = "w we na o od do", whens = "kiedy,o ktorej,o ktorej godzinie,ktora godzina",
            busy = "dzieje robie robimy zaplanowane zaplanowany zaplanowanego zaplanowalem zaplanowalam planach planie cos gdzies byc wolny wolna wolne zajety zajeta " +
                "czas odbywa wypada czeka",
            plans = "plan plany planow planu harmonogram harmonogramu grafik grafiku terminarz terminarza rozklad agenda", spans = "dzien dnia tydzien tygodnia weekend miesiac",
            own = "mam mi mnie moj moje mojego mojej moim nas nasz jestem mamy robie", clock = "rano wieczorem poludniu poludnie godzina godziny godzinie miedzy a od do przed po",
            small = "co jaki jaka jakie jest sa mam mamy mi mnie moj moje mojego mojej moim nas nasz jestem czy sie w we na o od do z ze i a po przed tym ten ta te to " +
                "jeszcze juz mozesz powiedz powiedziec pokaz podaj wyglada prosze dla pracy tygodniowy dzienny sprawdz zobacz zerknij",
            others = "masz twoj twoje jestes",
            occasions = "mecz mecze kolacja obiad film spektakl pokaz ceremonia", opening = "otwarty otwarta otwarte otwieraja otwiera zamkniety zamkniete zamykaja zamyka godziny",
            doing = "zrobienia zrobic robic", entering = "dodaj dodac wpisz wpisac zaplanuj zaplanowac umow umowic zapisz wstaw wprowadz",
            past = "byl byla bylo byli bylem bylam mialem mialam wczoraj przedwczoraj", conditions = "jesli jezeli gdy kiedy czy"
        ),
        "cs" to Words(
            what = "co", at = "v ve na o od do", whens = "kdy,v kolik,v kolik hodin,kolik hodin",
            busy = "deje delam delame planu planovano naplanovano naplanovaneho naplanovane neco nekde byt volno volny volna zaneprazdneny zaneprazdnena cas chysta kona ceka",
            plans = "plan plany planu rozvrh rozvrhu program harmonogram harmonogramu diar diare agenda", spans = "den dne tyden tydne vikend mesic",
            own = "mam me mi muj moje meho mem nas jsem mame delam", clock = "rano vecer odpoledne dopoledne poledne hodin hodinu hodiny mezi a od do pred po",
            small = "co jaky jaka jake je jsou mam mame me mi muj moje meho mem nas jsem se v ve na o od do z ze s i a po pred tento tuto ta to ten jeste uz muzes " +
                "rekni rict ukaz vypada prosim pro pracovni tydenni denni podivej koukni zkontroluj jestli zda",
            others = "mas tvuj tvoje jsi",
            occasions = "zapas zapasy vecere obed film predstaveni ceremonie", opening = "otevreno otevreny otevrena oteviraji otevira zavreno zavreny zaviraji zavira",
            doing = "udelat delat", entering = "pridej pridat zapis zapsat naplanuj naplanovat domluv domluvit vloz zadej dopis",
            past = "byl byla bylo byli mel mela vcera predevcirem", conditions = "kdyz pokud jestli az"
        )
    )
}
