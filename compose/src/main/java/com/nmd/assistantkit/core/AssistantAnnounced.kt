package com.nmd.assistantkit.core

/**
 * What is on, where a sentence only says so: "Elternabend Dienstag um sieben", "on Friday I've got yoga",
 * "w piątek mam dentystę".
 *
 * **Why.** Nobody who is in a hurry asks for an entry in so many words. That one is wanted was understood from the
 * whole sentence - and then the assistant asked "What is it about?", of the only word that had been said besides
 * the day and the time.
 *
 * [AssistantContents] takes the day, the time and the length out. Taken away here are the words of having something
 * on - "hab ich", "there is", "jest" - and never one that says what it is. What somebody does is named the way it
 * is written down: "ich hole Lisa ab" is "Lisa abholen".
 */
internal object AssistantAnnounced {

    private class Said(val text: String, val plain: String)

    /** Whether [word] does something with an entry that is there: "zeig", "delete", "przesuń". */
    fun isOrder(word: String): Boolean = ORDERS.any(word::startsWith)

    /** Whether [word] is what an entry is called itself: "Termin", "reminder", "schůzka". */
    fun isKind(word: String): Boolean = word in KINDS

    /** Whether [word] says that what follows is new: "Neuer Termin: ...". */
    fun isNew(word: String): Boolean = word in NEW

    /**
     * @param left the words of the sentence without those that say when, as they were written.
     * @param isDayFirst the sentence began with the day: "Morgen hab ich Sport" tells, "Hab ich morgen Sport" asks.
     * @param isDated it says when at all. Then how long it takes is no part of what it is.
     */
    fun of(left: List<String>, isDayFirst: Boolean, isDated: Boolean = true): String? {
        val said = left.map { Said(it.trim { mark -> mark in MARKS }, AssistantEngine.normalize(it).trim()) }.filter { it.plain.isNotEmpty() }.toMutableList()
        said.dropFront { it.plain in OPENING }
        if (said.isEmpty() || said.size > MOST || said.any { it.plain in ASKING || it.plain in UNSURE }) return null
        if (isOrder(said.first().plain) || !isDayFirst && said.frame(TURNED, fromEnd = false) > 0) return null
        AssistantClause.asTask(said.map { it.text })?.let { return it }

        var isThere = false
        var isSplit = false
        while (true) {
            val count = said.frame(FRONT, fromEnd = false)
            if (count == 0) break
            val frame = said.take(count).joinToString(" ") { it.plain }.split(' ')
            isThere = isThere || frame.any { it in BEING }
            isSplit = isSplit || frame.any { it in SPLIT }
            repeat(count) { said.removeAt(0) }
            said.dropFront { it.plain in OPENING }
        }
        while (true) {
            val count = said.frame(BEHIND, fromEnd = true)
            // "Morgen steht der Umzug **an**", "findet das Konzert **statt**".
            if (count == 0 && !(isSplit && said.size > 1 && said.last().plain in SPLIT_OFF)) break
            repeat(maxOf(count, 1)) { said.removeAt(said.lastIndex) }
            if (count == 0) isSplit = false
        }
        // "Mittwoch ab zehn hab ich **eine Stunde** Klavier".
        if (isDated) (minOf(said.lastIndex, MOST_LENGTH) downTo 1).firstOrNull { count -> AssistantDurations.isLength(said.take(count).joinToString(" ") { it.text }) }
            ?.let { count -> repeat(count) { said.removeAt(0) } }
        // "Beim Zahnarzt", "bin ich in Köln".
        if (said.size > 1 && (said[0].plain in TOWARDS || isThere && said[0].plain in IN)) said.removeAt(0)
        said.dropFront { it.plain in ARTICLES && said.size > 1 }
        // "Termin Zahnarzt", "Ofen Timer" - and "Termin beim Zahnarzt" says as a whole what it is.
        if (said.size > 1 && said[0].plain in KINDS && !AssistantContents.leadsOn(said[1].plain)) said.removeAt(0)
        if (said.size > 1 && said.last().plain in KINDS) said.removeAt(said.lastIndex)
        // "Gib mir morgen eine ..." is about nothing yet.
        if (said.last().plain in ARTICLES || said.none { it.isTelling() }) return null
        val text = said.joinToString(" ") { it.text }
        // "Morgen hat Oma Geburtstag": without the day in front, she comes first again.
        return if (isDayFirst) AssistantClause.withoutDay(text) else text
    }

    /** A word that says something by itself: neither "noch" nor "Termin", and not the "weck" of "weck mich um sechs". */
    private fun Said.isTelling() = plain.count(Char::isLetter) > 1 && plain !in KINDS && plain !in WAKING && plain !in ARTICLES &&
        !AssistantContents.isKept(plain) && !AssistantContents.saysNothing(plain) && !AssistantContents.keeps(listOf(plain))

    private inline fun MutableList<Said>.dropFront(isLoose: (Said) -> Boolean) {
        while (isNotEmpty() && isLoose(first())) removeAt(0)
    }

    /** How many words at one end are one of [frames], and never all of them. */
    private fun List<Said>.frame(frames: Set<String>, fromEnd: Boolean): Int = (minOf(MOST_FRAME, size - 1) downTo 1).firstOrNull { count ->
        (if (fromEnd) takeLast(count) else take(count)).joinToString(" ") { it.plain } in frames
    } ?: 0

    private fun words(list: String): Set<String> = list.split(' ', '\n').filter { it.isNotBlank() }.toSet()
    private fun frames(list: String): Set<String> = list.split('|').map { it.trim() }.toSet()

    private const val MOST_FRAME = 4

    /** How many words a length of time takes at most: "drei viertel Stunden", "an hour and a half". */
    private const val MOST_LENGTH = 5

    /** A longer sentence tells a story, and its first words are not what an entry is called. */
    private const val MOST = 14
    private const val MARKS = ",;.!"

    /** What stands in front of a sentence and says nothing. */
    private val OPENING = words(
        "also so ok okay ja hey hallo aeh aehm hm und dann da noch mal bitte wieder oh ach naja well and then please no wiec to i tak pak teda tedy a jo uh um err schon nur just"
    )

    /** Something is asked, not told. */
    private val ASKING = words(
        "was wann wo wie wer wen wem welche welcher welches welchen warum wieso wohin what when where how who which why whose czy co kiedy gdzie kto ktory " +
            "ktora ktore ile dlaczego kdy kde kdo kolik proc ktery jestli"
    )

    /** Nothing is settled yet, or somebody is asked for something. */
    private val UNSURE = words(
        "kann kannst koennen koennte koennten koenntest vielleicht eventuell wenn falls weil obwohl can cant could would maybe perhaps if because unless moge mozemy moze " +
            "mozesz mozna gdy jezeli bo muzu muzeme muzes mozna kdyz kdyby protoze du dir you dich ty ci tobie"
    )

    /** What is done to an entry that is there, by the beginnings of the verbs. */
    private val ORDERS = words(
        "zeig anzeig anzuzeig oeffn such find loesch entfern verschieb aender streich storn sag lies gib leer show open search look delete remove move change cancel clear share " +
            "tell read give pokaz otworz szukaj znajdz usun przesun przeloz zmien odwolaj powiedz przeczytaj wyczysc udostepnij ukaz otevr hledej najdi smaz vymaz presun zmen zrus " +
            "rekni precti dej"
    )
    private val WAKING = words(
        "weck wecke wecken weckst aufwecken aufstehen raus wake waking get up out bed obudz budzik wstac wstaje wstawac pobudka vzbud vzbudit budit vstavat vstavam vstat mich uns me us mnie nas me mi"
    )
    private val NEW = words("neu neue neuer neues neuen new nowy nowa nowe novy nova nove")

    /** A verb in front of who does it asks, where no day stands before it. */
    private val TURNED = frames(
        "hab ich|habe ich|haben wir|hast du|bin ich|sind wir|muss ich|muessen wir|soll ich|sollen wir|darf ich|will ich|gibt es|gibt s|ist|sind|kommt|kommen|findet|steht|stehen|" +
            "have i|have we|do i|do we|did i|am i|are we|is there|are there|is|are|does|should i|must i|will"
    )

    /** There is something, or somebody has it on. */
    private val FRONT = frames(
        "faengt|beginnt|startet|laeuft|hab i|i hab|muss i|i muss|bin i|muss i an|muss ich an|ich muss an|denk an|denk an den|hab ich|habe ich|haben wir|ich hab|ich habe|wir haben|hab|habe|haben|ist|sind|kommt|kommen|bin ich|ich bin|sind wir|wir sind|bin|steht|stehen|findet|finden|gibt es|gibt s|" +
            "gibts|es gibt|es ist|ist es|geht es|geht s|gehts|muss ich|ich muss|muessen wir|wir muessen|muss|soll ich|ich soll|sollen wir|wir sollen|will ich|ich will|wollen wir|" +
            "wir wollen|moechte ich|ich moechte|werde ich|ich werde|werden wir|wir werden|darf ich nicht vergessen|ich darf nicht vergessen|duerfen wir nicht vergessen|nicht vergessen|" +
            "i|we|i have|i ve|i ve got|i have got|ive|ive got|we have|we ve|we ve got|we have got|i got|there is|there s|theres|there are|it is|it s|is|are|i am|i m|we are|we re|i need to|" +
            "i have to|i ve got to|i ve to|we need to|we have to|we ve got to|i should|i must|we must|i want to|we want to|got|have|have to|need to|gotta|let s|" +
            "i mustn t forget|i must not forget|i can t forget|i mustn t forget to|i must not forget to|i can t forget to|don t forget|don t forget to|not forget|not to forget|" +
            "przychodzi|przyjdzie|przyjezdza|przyjedzie|zaczyna sie|mam|mamy|jest|sa|jestem|jestesmy|bedzie|beda|bede|musze|musimy|trzeba|odbedzie sie|odbywa sie|czeka mnie|czeka nas|chce|chcemy|musze jeszcze|nie moge zapomniec|nie mozemy zapomniec|nie zapomniec|" +
            "prijde|prijede|prichazi|zacina|mame|je|jsou|jsem|jsme|bude|budou|budu|budeme|musim|musime|chci|chceme|je potreba|je treba|je nutne|at nezapomenu|at nezapomeneme|nesmim zapomenout|nesmime zapomenout|nezapomenout|ceka me|ceka nas|kona se"
    )

    /** The same behind it: "Der Elternabend **ist** ...", "the concert **starts** at eight". */
    private val BEHIND = frames(
        "denken|dran denken|zu denken|nicht vergessen|ist|sind|kommt|kommen|steht an|stehen an|findet statt|finden statt|beginnt|faengt an|geht los|is|are|is on|is at|is coming|are coming|is coming round|is coming over|is coming by|comes|starts|begins|jest|sa|bedzie|beda|odbedzie sie|odbywa sie|" +
            "zaczyna sie|je|jsou|bude|budou|kona se|zacina|bitte|please|prosze|prosim|danke|thanks|dzieki|diky|mam|mame|mamy|hab ich|habe ich|haben wir"
    )

    /** Somebody is somewhere: what follows is the place. */
    private val BEING = words("bin sind am are m re jestem jestesmy jsem jsme budu budeme bede")
    private val IN = words("in im auf at on w we na v ve u do")
    private val TOWARDS = words("beim bei zum zur zu to")

    /** Verbs that leave a word at the end, and what they leave there. */
    private val SPLIT = words("steht stehen findet finden kommt kommen faengt")
    private val SPLIT_OFF = words("an statt vorbei")

    private val ARTICLES = words("der die das den dem ein eine einen einem einer mein meine meinen meinem meiner unser unsere unseren the a an my our moj moja moje mojego muj ma")

    /** What an entry is called itself. */
    private val KINDS = words(
        "termin termine erinnerung wecker timer alarm eintrag aufgabe notiz appointment reminder event task entry przypomnienie budzik minutnik zadanie wydarzenie " +
            "pripominka budik minutka casovac ukol udalost"
    )
}
