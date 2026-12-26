package com.nmd.assistantkit.core

/**
 * The first names people have - so that "Frag Tobias, ob er kommt" is read like "Frag Anna, ob sie
 * kommt".
 *
 * **Why the library knows them.** A catalogue teaches with two or three names, and a person has
 * two hundred others in the phone. To the networks each of those was a word never seen, with
 * letters that look a little like a thing they do know, and to the decision a sign that the
 * sentence is not for this app. Which name it is says nothing about what is wanted; that it **is**
 * one says a lot.
 *
 * **What is left out.** Names that are words as well - "Mark", "Will", "Rose", "Grace", "Holly" -
 * and places. A name that a catalogue uses as a word of its own is not taken for one either (see
 * [AssistantIntentModel]). In Polish and Czech a name is found in its cases too: "Tomkowi",
 * "Petrovi", "Agnieszce".
 */
internal object AssistantNames {

    /** The name every other one is read as. */
    const val ANYBODY = "anna"

    /** Whether [word], normalised as an input is, is a first name. */
    fun isName(word: String): Boolean = word in all

    /**
     * Whether [word] is a form of a very short name: "do **Ewy**", "Napiš **Evě**". Too short to be told
     * from another word anywhere but where a person is spoken of.
     */
    fun isShortForm(word: String): Boolean = word in short

    /** Whether [said] asks where somebody out of a tale lives: "In what street does **Santa** live". Nobody has their address. */
    fun isHomeInATale(said: List<String>): Boolean = said.any { it in LIVING } && isOfATale(said)
    private val LIVING = setOf("wo", "wohnt", "where", "live", "lives", "address", "adresse", "gdzie", "mieszka", "kde", "bydli")

    private fun isOfATale(said: List<String>): Boolean =
        said.any { word -> TALES.any { word.startsWith(it) } } || " ${said.joinToString(" ")} ".let { all -> TALES_OF_TWO.any { " $it " in all } }
    private val TALES = listOf("weihnachtsm", "christkind", "osterhas", "zahnfee", "santa", "jezisek", "jezisk")
    private val TALES_OF_TWO = listOf("easter bunny", "tooth fairy", "father christmas", "swiety mikolaj", "swietego mikolaja")

    private val short: Set<String> by lazy {
        (POLISH.split(' ') + CZECH.split(' ')).flatMap(::formsOf).filter { it.length < SHORTEST }.toSet()
    }

    private val all: Set<String> by lazy {
        buildSet {
            (GERMAN + ' ' + ENGLISH).split(' ').forEach { name ->
                add(name)
                // "Annas Nummer", "Peters Geburtstag".
                if (!name.endsWith('s')) add(name + "s")
            }
            (POLISH.split(' ') + CZECH.split(' ')).forEach { addAll(cases(it)) }
            // "Zeptej se **Sabiny**", "Zadzwoń do **Petera**": a name from next door changes its end as well.
            (GERMAN + ' ' + ENGLISH).split(' ').filter { it.length >= LONG_ENOUGH }.forEach { name ->
                val stem = name.dropLast(1)
                if (name.endsWith('a') && !name.endsWith("ia")) FEMININE.mapTo(this) { stem + it }
                else if (name.last() !in "aeiouysxz") MASCULINE.mapTo(this) { name + it }
            }
        }
    }

    /** The forms of a Slavic name that are no other word. */
    private fun cases(name: String): Set<String> = formsOf(name).filter { it.length >= SHORTEST }.toSet() + name

    /** The forms of a Slavic name, by its ending - a few more than there are, and none missing. */
    private fun formsOf(name: String): List<String> {
        val stem = name.dropLast(1)
        return when {
            name.endsWith("ie") || name.endsWith("ia") -> listOf("i", "ie", "ia", "ii", "io", "iu").map { name.dropLast(2) + it }
            name.endsWith("a") -> listOf("y", "i", "e", "ie", "o", "u", "ou", "ovi", "owi").map { stem + it } + when {
                name.endsWith("ka") -> listOf(stem.dropLast(1) + "ce")
                name.endsWith("da") || name.endsWith("ta") -> listOf(stem.dropLast(1) + "dzie", stem.dropLast(1) + "cie")
                name.endsWith("ra") -> listOf(stem + "ze")
                else -> emptyList()
            }
            name.endsWith("i") || name.endsWith("y") -> listOf("ho", "mu", "m", "ego", "emu").map { name + it } +
                listOf("ego", "emu", "ym").map { stem + it }
            else -> {
                // "Marek" - "Marka", "Paweł" - "Pawła".
                val short = if (name[name.lastIndex - 1] == 'e' && name.last() in "klc") name.dropLast(2) + name.last() else name
                listOf(name, short).flatMap { root -> listOf("a", "owi", "ovi", "em", "iem", "ie", "e", "u", "i").map { root + it } }
            }
        }
    }

    private const val LONG_ENOUGH = 5
    private val FEMININE = listOf("y", "e", "ie", "u", "ou")
    private val MASCULINE = listOf("a", "owi", "ovi", "em", "iem")

    /** A form shorter than this is more often a word: "ani", "ole". */
    private const val SHORTEST = 4

    private const val GERMAN =
        "alina amelie andrea angela angelika anita anja anke anna anne annette annika antje antonia astrid aylin ayse barbara " +
            "beate bettina bianca birgit brigitte britta carina carla carolin caroline charlotte christa christiane christina " +
            "christine clara claudia cornelia dagmar daniela doris edith elena elif elisabeth elke ella emilia emine emma erika esther eva " +
            "fatma franziska frauke frieda gabi gabriele gerda gertrud gisela greta gudrun hanna hannah hedwig heidi heike helena helene helga hilde " +
            "hildegard ida ilse ines inge ingeborg ingrid irene irmgard jana janina janine jennifer jenny jessica johanna josefine judith julia juliane jutta " +
            "karin karla katharina kathrin katja katrin kerstin klara kristin kristina lara larissa laura lea lena leni leonie " +
            "leyla lieselotte lilli lina linda lisa lotta lotte luisa luise lydia magdalena maike maja manuela mareike margarete margit margot " +
            "maria marianne marie marina marion marlene marlies marta martha martina mathilda meike melanie merle mia michaela michelle mila " +
            "miriam monika nadine nadja natalie natascha nele nicole nina nora olga patricia paula pauline petra pia ramona " +
            "rebecca regina renate rita ronja rosemarie ruth sabine sabrina sandra sara sarah saskia silke silvia simone sofia " +
            "sofie sonja sophia sophie stefanie steffi stephanie susanne susi svenja sylvia tamara tanja tatjana teresa theresa " +
            "tina ulla ulrike ursula uschi ute valentina vanessa vera verena veronika viktoria waltraud wiebke yvonne zeynep zoe " +
            "adam adrian ahmet alex alexander ali andi andre andreas anton armin arne arthur axel basti bastian ben benedikt " +
            "benjamin bernd bernhard bjoern boris bruno carl carsten cem chris christian christoph christopher claus clemens " +
            "daniel david dennis detlef dieter dirk dominik eberhard edgar elias emil emre erich erik erwin eugen fabian felix " +
            "ferdinand finn florian frank franz fred friedrich fritz gabriel georg gerald gerd gerhard gregor guenter guenther " +
            "gustav hannes hans harald hartmut hasan heiko heiner heinrich heinz helmut henrik henry herbert hermann holger " +
            "horst hubert hugo ibrahim ingo jakob jan jannik jannis jens joachim jochen joerg johann johannes jonas jonathan " +
            "josef joshua juergen julian julius justin karl karsten kevin klaus konrad konstantin kurt lars lasse leon leonard " +
            "leonhard linus lothar louis luca ludwig luis lukas magnus malte manfred manuel marc marcel marco marcus mario " +
            "marius marko markus martin marvin matteo matthias maximilian mehmet michael michi mika mirko mohammed moritz murat " +
            "mustafa nico nicolas niels niklas nikolaus nils noah norbert oliver oskar otto pascal patrick paul peter philipp " +
            "rainer ralf ralph raphael reiner reinhard reinhold rene richard robert robin roland rolf ronny rudi rudolf " +
            "ruediger samuel sascha sebastian siegfried simon soeren stefan steffen stephan sven theo theodor thomas thorsten " +
            "tilo tim timo tobi tobias tom toni torben torsten udo ulf uli ulrich uwe valentin viktor vincent volker walter " +
            "werner wilhelm willi wolfgang yannick yusuf"

    private const val ENGLISH =
        "aaron adam alan albert alexander alfie andrew anthony archie barry benjamin billy bob bobby brandon brian bruce bryan " +
            "carl charles charlie christian colin craig dan daniel darren dave derek donald douglas dylan edward elijah eric " +
            "ethan eugene freddie gareth gary geoff george gerald graham greg gregory harold harry hugh ian isaac jack jacob " +
            "jake james jason jeff jeffrey jeremy jerry jesse jim jimmy joe joel johnny john jonathan jordan jose joseph josh " +
            "joshua juan keith kenneth kyle larry lawrence lee leo liam logan luke malcolm marcus matt matthew mike mohamed " +
            "muhammad nathan neil nicholas nigel oscar owen patrick paul peter phil philip ralph randy raymond richard rob " +
            "robert roger ronald russell ryan sam samuel scott sean stephen steve steven stuart ted terry thomas timothy tony " +
            "trevor tyler vincent walter wayne william zachary " +
            "abigail aisha alexis alice amanda amy angela ann anne ashley barbara betty beverly brenda brittany carol carolyn " +
            "catherine cheryl chloe christine cindy claire cynthia danielle debbie deborah debra denise diana diane donna " +
            "dorothy eleanor elizabeth ellie emily evelyn fiona frances gemma gloria hannah heather helen isabella isla jackie " +
            "jacqueline jane janet janice jenna jessica joan joyce judith judy julia julie karen kate katherine kathleen " +
            "kathryn katie kayla kelly kimberly laura lauren leah lisa liz lori lucy margaret marilyn martha mary megan melissa " +
            "michelle mollie molly nancy natalie nicole olivia pamela patricia rachel rebecca rosie sally samantha sandra " +
            "sharon shirley stephanie susan tracy wendy zoe"

    private const val POLISH =
        "agata agnieszka aleksandra alicja amelia aneta anna ania asia barbara basia beata bozena danuta dorota edyta ela " +
            "elzbieta emilia ewa ewelina gabriela gosia grazyna halina hania hanna helena irena iwona izabela jadwiga joanna " +
            "jolanta julia justyna karolina kasia katarzyna kinga klaudia krystyna lena magda magdalena maja malgorzata " +
            "marianna marta marzena monika natalia nina ola oliwia patrycja paulina renata sylwia teresa urszula wanda " +
            "weronika wiktoria zofia zosia " +
            "adam aleksander andrzej antek antoni artur bartek bartosz damian daniel darek dariusz dawid filip franciszek " +
            "franek grzegorz henryk hubert igor jacek jakub jan janek jerzy jozef kacper kamil konrad krzysiek krzysztof kuba " +
            "leon lukasz maciej maciek marcin marek mariusz mateusz michal mikolaj olek oskar patryk pawel piotr piotrek " +
            "przemek przemyslaw rafal robert ryszard sebastian slawomir stanislaw staszek szymon tadeusz tomasz tomek wiktor " +
            "wojciech wojtek zbigniew"

    private const val CZECH =
        "adela alena andrea anna barbora blanka denisa eliska eva gabriela hana helena irena ivana jana jarmila jaroslava " +
            "jirina jitka karolina katerina katka klara kristyna lenka lucie ludmila marcela marie marketa martina michaela " +
            "milena monika natalie pavla petra renata sarka simona tereza vendula veronika zdenka zuzana " +
            "adam ales antonin daniel david dominik filip frantisek franta honza jakub jan jaroslav jarda jindrich jiri jirka " +
            "karel kuba ladislav libor lubos lukas marek martin matej michal mirek miroslav oldrich ondra ondrej patrik pavel " +
            "petr radek robert roman rudolf simon stanislav standa tomas tonda vaclav vasek viktor vladimir vojta vojtech zdenek"
}
