package com.nmd.assistantkit.core

/**
 * Work that is done once and then done: "Die Glühbirne ist **gewechselt**", "I've finally **fixed** the fence".
 *
 * Whoever tells that has something to tick off. A catalogue teaches it with two or three such sentences -
 * a fence, a cellar - and people have a hundred others, each with a verb of its own. What they share is
 * that the verb is one of work about the house or the desk, said as finished. "The shop is closed" and "I'm
 * married" are finished as well, and no work.
 */
internal object AssistantChores {

    /** Whether [query] tells that such a piece of work is done. */
    fun isDone(query: String, language: String): Boolean {
        val words = WORDS[language] ?: return false
        if (query.trimEnd().endsWith('?') || AssistantAims.of(query, language) == AssistantAim.LOOK) return false
        val said = AssistantEngine.tokenize(query.substringBefore(',').substringBefore(';'))
        // "Müll ist **draußen**", "The bins are **out**" - and "Bring den Müll raus" is an order.
        if (said.size in 3..MOST_OUT && said.take(2).any { it in WASTE } && said.last() in OUTSIDE && said.any { it in BEING } && said.none { it in words.open }) return true
        if (said.size < 2 || said.any { it in words.open }) return false
        return said.indices.any { at ->
            words.done.any { it.matches(said[at]) } && when {
                // A German sentence ends with it, whatever stands before: "Ich hab den Keller **aufgeräumt**".
                language == "de" -> said.drop(at + 1).all { it in words.around }
                // "The fence is **painted**", "**Painted** the fence", "I've finally **painted** the fence".
                language == "en" -> at == 0 || said[at - 1] in words.around || at == said.lastIndex
                else -> true
            }
        }
    }

    private const val MOST_OUT = 6
    private val BEING = setOf("ist", "sind", "is", "are", "s", "sa", "jest", "je", "jsou", "juz", "uz")
    private val WASTE = setOf(
        "muell", "muelltonne", "muelltonnen", "tonne", "tonnen", "altpapier", "altglas", "restmuell", "biomuell", "trash", "garbage", "rubbish", "bin", "bins", "recycling",
        "smieci", "kosz", "odpadky", "popelnice", "kos"
    )
    private val OUTSIDE = setOf("draussen", "raus", "unten", "weg", "out", "outside", "wyniesione", "wyrzucone", "wyniesiony", "venku", "vynesene", "vyneseny")

    /**
     * @property done what is said of the work, by its beginning and its endings.
     * @property around what may stand between it and the end of the sentence, or in English before it.
     * @property open what says that it is still to be done: "**muss** noch gestrichen werden", "**not** painted".
     */
    private class Words(done: String, around: String, open: String) {
        val done = done.split(' ').map(::Regex)
        val around = around.split(' ').toSet()
        val open = open.split(' ').toSet()
    }

    private val WORDS = mapOf(
        "de" to Words(
            done = "(?:aus|um)?gewechselt ausgetauscht repariert geflickt gestrichen (?:ab|aus)?geputzt (?:auf|ab)?gewischt (?:ab|auf|durch)?gesaugt gemaeht " +
                "(?:auf|aus|ein|ab|weg)geraeumt gebuegelt (?:ab|auf)?gewaschen (?:ab)?gespuelt ausgemistet entruempelt sortiert montiert " +
                "(?:auf|ab|zusammen|um)gebaut angebracht (?:auf|ab)gehaengt (?:aus|ein|um)gepackt verpackt (?:ab|weg|los)geschickt eingereicht abgegeben ausgefuellt " +
                "unterschrieben (?:aus)?gedruckt abgeholt (?:weg|raus|hin|runter)gebracht entsorgt (?:aus)?geleert (?:durch)?gelueftet entkalkt geoelt " +
                "aufgepumpt (?:ab)?geschliffen lackiert tapeziert gefegt gekehrt geschrubbt poliert bezogen zurueckgegeben zurueckgeschickt umgetopft",
            around = "schon jetzt endlich bereits und worden",
            open = "nicht nie noch muss muessen soll sollen sollte will moechte gehoert gehoeren wird werden koennte kein keine wer was wann wie wo ob wenn"
        ),
        "en" to Words(
            done = "changed replaced fixed repaired mended painted repainted cleaned washed ironed folded hoovered vacuumed mopped swept dusted mowed mown trimmed " +
                "tidied sorted unpacked submitted signed printed assembled installed mounted hung emptied descaled oiled patched sanded varnished scrubbed polished " +
                "decluttered repotted raked shovelled weeded",
            around = "i ve we is are been have has finally just already now got all and",
            open = "not never need needs must should to be isn aren hasn haven isnt arent hasnt havent who what when how why if"
        ),
        "pl" to Words(
            done = "(?:wymieni|naprawi|wyczysci|wyrzuci|zlozy|odkurzy|oproznil?)(?:lem|lam|lismy|one|ona|ony) " +
                "(?:pomalowa|posprzata|wyprasowa|wydrukowa|podpisa|odda|poskleja|poskladal?|rozpakowa|pozamiata)(?:lem|lam|lismy|ne|na|ny|no) umy(?:lem|lam|lismy|te|ta|ty) " +
                "sko(?:silem|silam|szony|szona|szone) wypra(?:lem|lam|ne|na|ny) wynies(?:iony|iona|ione) wynioslem wynioslam wymienion[aey] naprawion[aey] wyczyszczon[aey] wyrzucon[aey]",
            around = "juz", open = "nie musze trzeba musi jeszcze kto co kiedy jak gdzie jesli"
        ),
        "cs" to Words(
            done = "vymeni(?:l|la|li) vymenen[aoey]? opravi(?:l|la|li) opraven[aoey]? natre(?:l|la|li) natren[aoey]? umy(?:l|la|li) umyt[aoey] uklidi(?:l|la|li) uklizen[aoey]? " +
                "vysa(?:l|la|li) vysat[aoey] vyzehli(?:l|la|li) vyzehlen[aoey] vypra(?:l|la|li) vypran[aoey] poseka(?:l|la|li) posekan[aoey] vynes(?:l|la|li) vynesen[aoey] " +
                "odevzda(?:l|la|li) odevzdan[aoey] podepsa(?:l|la|li) podepsan[aoey] vytisk(?:l|la|li) vytisten[aoey] vybali(?:l|la|li) vybalen[aoey] zamet(?:l|la|li)",
            around = "uz", open = "neni nejsou jeste musim je-treba kdo co kdy jak kde kdyz"
        )
    )
}
