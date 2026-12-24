package com.nmd.assistantkit.core

/**
 * What kind of thing a word names: "Quark" is something one buys, a concert something that takes place, a
 * sister-in-law somebody one is related to.
 *
 * **Why.** A catalogue teaches with a few words of each kind - milk, a dentist, mum - and people say all
 * the others. What to do does not hang on which it is: whoever knows what to do with "Kauf Milch" knows
 * it for "Kauf Quark", if only somebody tells them that Quark is bought as well. A large model has read
 * that somewhere; here it is written down. [AssistantIntentModel] reads a word nobody ever taught it as
 * the word of the same kind it was taught most often.
 *
 * **What it is not.** Words of a kind do not mean the same - that is what [AssistantConcepts] is for -
 * and nothing here answers for a word a catalogue does know. Left out are words that are something else
 * just as often: "water" is given to plants, "game" is mostly played, "Kurs" is what a currency has.
 *
 * Per language: "pasta" is eaten in one and squeezed from a tube in the next.
 */
internal object AssistantKinds {

    /** The kinds; each has its words in every language, those one thinks of first at the beginning. */
    enum class Kind { GOODS, OCCASION, VISIT, RELATIVE, PLACE, SPORT, MEDICINE, PLANT, PAPER, SHOP, SERVICE, LANGUAGE, HOME, MONEY, WEEKDAY, MONTH, NUMBER, ELSEWHERE }

    /** The kind of [word], normalised as an input is, or `null` where it is not known. */
    fun of(word: String, language: String): Kind? = (languages[language] ?: languages.getValue("en")).value.of(word)

    /** The words of a kind, those one thinks of first at the beginning. */
    fun examples(kind: Kind, language: String): List<String> =
        (WORDS[language] ?: WORDS.getValue("en")).getValue(kind).split(' ').map(AssistantEngine::normalize)

    /** How many words have a kind, across the four languages - for the knowledge table of the corpus report. */
    val words: Int get() = WORDS.values.sumOf { of -> of.values.sumOf { it.split(' ').size } }

    /** The words of one language, each with its kind. */
    private class Words(private val language: String) {

        private val index: Map<String, Kind> = HashMap<String, Kind>().apply {
            WORDS.getValue(language).forEach { (kind, words) ->
                words.split(' ').forEach { word -> putIfAbsent(AssistantEngine.normalize(word), kind) }
            }
        }

        private val known = AssistantMemo<String, List<Kind>>(MOST_WORDS) { listOfNotNull(index[it] ?: shorter(it) ?: headOf(it)) }

        fun of(word: String): Kind? = known[word].firstOrNull()

        /** One ending off: "Hochzeiten", "weddings", "koncertu". */
        private fun shorter(word: String): Kind? = ENDINGS.getValue(language)
            .filter { word.endsWith(it) && word.length - it.length >= SHORTEST }.firstNotNullOfOrNull { index[word.dropLast(it.length)] }

        /** The last word of a German compound says what it is: "Kartoffel**suppe**", "Betriebs**feier**". */
        private fun headOf(word: String): Kind? = if (language != "de") null else
            (SHORTEST_PART..word.length - SHORTEST_HEAD).firstNotNullOfOrNull { index[word.substring(it)] }
    }

    private val languages = listOf("de", "en", "pl", "cs").associateWith { lazy { Words(it) } }

    /** "Reise" is no form of "Reis". */
    private const val SHORTEST = 5
    private const val SHORTEST_PART = 3
    private const val SHORTEST_HEAD = 5
    private const val MOST_WORDS = 2_048

    private val ENDINGS = mapOf(
        "de" to listOf("en", "er", "es", "e", "n", "s"), "en" to listOf("es", "s"),
        "pl" to listOf("ami", "ach", "owi", "iem", "em", "ie", "ow", "om", "a", "e", "i", "o", "u", "y"),
        "cs" to listOf("ami", "ech", "ovi", "em", "um", "ou", "a", "e", "i", "o", "u", "y")
    )

    private val SHOPS = "rewe edeka aldi lidl kaufland netto penny rossmann ikea amazon zalando otto ebay dhl hermes dpd ups fedex mediamarkt saturn obi bauhaus " +
        "hornbach starbucks tesco sainsbury walmart costco asda argos biedronka zabka allegro auchan carrefour albert billa alza inpost decathlon etsy shein"

    /** What one pays for month after month. */
    private const val SERVICES = "spotify netflix disney dazn audible paramount hulu hbo joyn crunchyroll deezer tidal patreon"

    private val WORDS: Map<String, Map<Kind, String>> = mapOf(
        "de" to mapOf(
            Kind.GOODS to "milch butter käse quark joghurt sahne eier brot brötchen toast mehl zucker salz pfeffer olivenöl speiseöl essig reis nudeln spaghetti " +
                "kartoffeln zwiebeln knoblauch tomaten gurke gurken paprika karotten möhren salat spinat brokkoli blumenkohl zucchini aubergine auberginen pilze " +
                "champignons mais bohnen erbsen linsen apfel äpfel birnen bananen orangen zitronen limetten trauben weintrauben erdbeeren himbeeren blaubeeren " +
                "kirschen pfirsiche mango ananas melone avocado avocados kiwis nüsse walnüsse mandeln rosinen haferflocken müsli cornflakes honig marmelade " +
                "schokolade kekse kuchen chips gummibärchen kaffee kaffeebohnen espresso tee saft mineralwasser sprudel cola limonade bier wein sekt " +
                "fleisch hackfleisch hähnchen hühnchen wurst würstchen schinken salami speck fisch lachs thunfisch garnelen tofu hefe backpulver soße ketchup " +
                "senf mayonnaise brühe suppe pizza pommes toilettenpapier klopapier küchenrolle taschentücher servietten windeln feuchttücher zahnpasta zahncreme " +
                "zahnbürste zahnseide shampoo duschgel seife deo rasierklingen sonnencreme handcreme watte pflaster waschmittel weichspüler spülmittel " +
                "spülmaschinentabs schwämme müllbeutel müllsäcke alufolie frischhaltefolie backpapier batterien glühbirnen kerzen streichhölzer feuerzeug " +
                "katzenfutter hundefutter tierfutter katzenstreu kaugummi petersilie schnittlauch ingwer zimt getränke obst gemüse süßigkeiten putzmittel",
            Kind.OCCASION to "konzert hochzeit party feier fest sommerfest grillfest straßenfest stadtfest taufe festival aufführung premiere ausstellung vernissage " +
                "turnier fußballspiel konferenz tagung kongress seminar workshop webinar vortrag vorlesung schulung probe elternabend elternsprechtag " +
                "klassentreffen vorstellungsgespräch bewerbungsgespräch prüfung klausur beerdigung brunch stammtisch grillabend spieleabend filmabend " +
                "kino theater oper zirkus musical lesung besichtigung sitzung versammlung empfang jubiläum abschlussball",
            Kind.VISIT to "zahnarzt zahnärztin arzt ärztin hausarzt hautarzt augenarzt kinderarzt frauenarzt orthopäde kardiologe physiotherapeut physiotherapie " +
                "physio massage friseur friseurin kosmetikerin nagelstudio optiker tierarzt notar anwalt anwältin steuerberater steuerberaterin werkstatt " +
                "inspektion impfung blutabnahme vorsorge therapeut therapeutin therapie hebamme akupunktur osteopath röntgen ultraschall",
            Kind.RELATIVE to "oma mama papa mutti vati mutter vater opa großmutter großvater eltern großeltern schwester bruder geschwister tochter sohn kinder " +
                "enkel enkelin tante onkel cousin cousine neffe nichte schwager schwägerin schwiegermutter schwiegervater schwiegereltern frau mann ehefrau " +
                "ehemann freund freundin verlobte verlobter partner partnerin nachbar nachbarin nachbarn kollege kollegin kollegen chef chefin vermieter " +
                "vermieterin hausmeister mitbewohner mitbewohnerin babysitter lehrer lehrerin trainer patenkind klempner " +
                "elektriker handwerker installateur maler schornsteinfeger gärtner putzfrau tagesmutter schreiner tischler dachdecker schlüsseldienst steuerberater steuerberaterin anwalt anwältin",
            Kind.PLACE to "lissabon paris berlin hamburg münchen köln frankfurt stuttgart düsseldorf leipzig dresden hannover nürnberg bremen wien zürich salzburg london rom " +
                "madrid barcelona amsterdam brüssel kopenhagen stockholm oslo prag warschau krakau budapest athen istanbul dubai tokio bangkok mallorca " +
                "italien spanien frankreich portugal griechenland türkei kroatien österreich schweiz dänemark schweden norwegen polen tschechien ungarn holland " +
                "niederlande belgien england schottland irland island amerika usa kanada japan thailand australien ägypten marokko gardasee ostsee nordsee bodensee " +
                "venedig florenz mailand neapel sizilien sardinien kreta teneriffa sylt rügen toskana",
            Kind.SPORT to "yoga joggen laufen schwimmen radfahren pilates krafttraining fitnessstudio klettern tennis fußball handball basketball volleyball " +
                "badminton golf reiten tanzen wandern rudern boxen spinning zumba stretching dehnen meditation meditieren",
            Kind.MEDICINE to "vitamin eisentabletten ibuprofen paracetamol aspirin antibiotikum antibiotika kopfschmerztablette kopfschmerztabletten schmerztablette schmerztabletten " +
                "schmerzmittel vitamine magnesium hustensaft nasenspray augentropfen salbe insulin pille kapsel kapseln tropfen",
            Kind.PLANT to "orchidee monstera rose rosen orchideen kaktus kakteen ficus efeu farn palme geranien tulpen sukkulente sukkulenten bonsai lavendel " +
                "hortensie hortensien gummibaum drachenbaum basilikum",
            Kind.PAPER to "mietvertrag rechnung vertrag kaufvertrag stromrechnung quittung kassenbon bescheinigung zeugnis zertifikat urkunde geburtsurkunde " +
                "reisepass personalausweis versicherungspolice versicherungsschein police steuererklärung steuerbescheid kontoauszug kontoauszüge lebenslauf " +
                "präsentation gutachten attest garantieschein bedienungsanleitung impfpass formular pdf pdfs",
            Kind.SHOP to SHOPS,
            Kind.SERVICE to SERVICES,
            Kind.LANGUAGE to "deutsch englisch polnisch tschechisch französisch spanisch italienisch türkisch russisch ukrainisch arabisch niederländisch portugiesisch griechisch",
            Kind.HOME to "keller fenster garage dachboden balkon terrasse garten bad badezimmer küche wohnzimmer schlafzimmer kinderzimmer flur treppenhaus fahrrad " +
                "waschmaschine spülmaschine geschirrspüler trockner herd ofen backofen kühlschrank rasen hecke müll wäsche geschirr heizung schuppen dachrinne",
            Kind.MONEY to "euro geld cent franken dollar bargeld kohle",
            Kind.WEEKDAY to "freitag montag dienstag mittwoch donnerstag samstag sonnabend sonntag",
            Kind.MONTH to "mai januar februar märz april juni juli august september oktober november dezember",
            Kind.NUMBER to "acht zehn zwei drei vier fünf sechs sieben neun elf zwölf dreizehn vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn zwanzig " +
                "einundzwanzig zweiundzwanzig dreiundzwanzig vierundzwanzig fünfundzwanzig dreißig fünfunddreißig vierzig fünfundvierzig fünfzig sechzig siebzig " +
                "achtzig neunzig hundert",
            Kind.ELSEWHERE to "wetter wetterbericht wettervorhersage regen schnee gewitter sonnenschein temperatur temperaturen regenschirm glatteis nebel hagel unwetter pollenflug luftfeuchtigkeit " +
                "musik lied lieder song songs album playlist radio radiosender podcast podcasts hörbuch hörbücher sänger sängerin band jazz techno popmusik rockmusik klassik " +
                "licht lichter lampe lampen beleuchtung steckdose steckdosen jalousie jalousien rollladen thermostat klimaanlage staubsauger staubsaugerroboter kaffeemaschine fernseher " +
                "taxi uber zug züge bahn s-bahn u-bahn bus busse straßenbahn fahrplan fahrkarte fahrkarten stau verkehr verkehrslage mietwagen tankstelle " +
                "restaurant restaurants lieferdienst lieferservice pizzeria imbiss speisekarte sushi döner burger rezept rezepte " +
                "schlagzeilen schlagzeile tagesschau zeitung wahl wahlen politik bundesliga börse aktie aktien aktienkurs wechselkurs lotto lottozahlen " +
                "film filme serie serien fernsehprogramm kinoprogramm twitter facebook instagram tiktok youtube tweet " +
                "witz witze rätsel gedicht hauptstadt präsident präsidentin bundeskanzler einwohner planet universum wikipedia horoskop"
        ),
        "en" to mapOf(
            Kind.GOODS to "milk butter cheese yogurt yoghurt cream eggs bread rolls toast flour sugar salt vinegar rice pasta noodles spaghetti potatoes onions garlic " +
                "tomatoes cucumber cucumbers peppers carrots lettuce salad spinach broccoli cauliflower courgettes zucchini aubergine eggplant mushrooms sweetcorn " +
                "beans peas lentils apples pears bananas oranges lemons limes grapes strawberries raspberries blueberries cherries peaches mango pineapple melon " +
                "avocado avocados kiwis nuts almonds raisins oats oatmeal cereal honey jam marmalade chocolate cookies biscuits cake crisps sweets candy coffee " +
                "tea juice lemonade cola beer wine meat beef pork mince chicken sausage sausages ham bacon salami fish salmon tuna shrimp prawns tofu yeast ketchup " +
                "mustard mayonnaise mayo soup pizza fries napkins tissues nappies diapers wipes toothpaste toothbrush floss shampoo conditioner soap deodorant " +
                "razors sunscreen detergent sponges batteries lightbulbs candles parsley ginger cinnamon groceries drinks fruit vegetables snacks bagels tortillas",
            Kind.OCCASION to "concert wedding party parties baptism christening festival gig exhibition premiere recital tournament conference congress convention " +
                "seminar workshop webinar lecture exam interview funeral brunch barbecue bbq picnic reunion rehearsal ceremony graduation banquet gala briefing " +
                "opera theatre theater cinema circus ballet",
            Kind.VISIT to "dentist doctor physician gp dermatologist optometrist optician pediatrician paediatrician gynecologist gynaecologist orthopedist cardiologist " +
                "physiotherapist physio physiotherapy massage hairdresser barber haircut manicure pedicure vet lawyer solicitor notary accountant mechanic garage " +
                "vaccination checkup therapist therapy midwife acupuncture osteopath chiropractor ultrasound",
            Kind.RELATIVE to "mum grandma mom mummy mommy dad daddy mother father grandpa granny grandmother grandfather parents grandparents sister brother siblings " +
                "daughter son kids children grandson granddaughter aunt uncle cousin nephew niece wife husband girlfriend boyfriend fiance fiancee partner neighbour " +
                "neighbor neighbours neighbors colleague colleagues coworker boss landlord landlady flatmate roommate babysitter teacher coach friend friends " +
                "plumber electrician handyman builder decorator gardener cleaner childminder carpenter roofer locksmith accountant lawyer",
            Kind.PLACE to "lisbon paris berlin munich hamburg vienna zurich london rome madrid barcelona amsterdam brussels copenhagen stockholm oslo prague warsaw " +
                "krakow budapest athens istanbul dubai tokyo bangkok majorca mallorca italy spain france portugal greece turkey croatia austria switzerland denmark " +
                "sweden norway poland germany hungary netherlands holland belgium england scotland wales ireland iceland america canada japan thailand australia " +
                "egypt morocco venice florence milan naples sicily sardinia crete tenerife york boston chicago miami seattle edinburgh dublin manchester liverpool",
            Kind.SPORT to "yoga running jogging swimming cycling pilates climbing tennis football soccer basketball volleyball badminton golf riding dancing hiking " +
                "rowing boxing spinning zumba stretching meditation gym",
            Kind.MEDICINE to "antibiotics vitamin ibuprofen paracetamol aspirin antibiotic painkiller painkillers vitamins magnesium insulin syrup ointment inhaler " +
                "antihistamine capsule capsules",
            Kind.PLANT to "orchid monstera rose roses orchids cactus cacti ficus ivy fern palm geraniums tulips succulent succulents bonsai lavender hydrangea basil",
            Kind.PAPER to "lease invoice contract receipt certificate diploma passport policy statement statements resume cv presentation spreadsheet warranty pdf pdfs visa agreement paperwork",
            Kind.SHOP to SHOPS,
            Kind.SERVICE to SERVICES,
            Kind.LANGUAGE to "english german polish czech french spanish italian turkish russian ukrainian arabic dutch portuguese greek",
            Kind.HOME to "basement cellar garage attic balcony terrace garden bathroom kitchen bedroom hallway windows bike bicycle washing dishwasher dryer oven stove " +
                "fridge lawn hedge trash rubbish laundry dishes heating shed gutter floor",
            Kind.MONEY to "euros euro pounds dollars money cash bucks quid pence cents",
            Kind.WEEKDAY to "friday monday tuesday wednesday thursday saturday sunday",
            Kind.MONTH to "july january february march april june august september october november december",
            Kind.NUMBER to "eight ten two three four five six seven nine eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty thirty " +
                "forty fifty sixty seventy eighty ninety hundred",
            Kind.ELSEWHERE to "weather forecast rain raining rainy snow snowing sunny sunshine thunderstorm storm temperature temperatures umbrella humidity fog hail windy pollen " +
                "music song songs album playlist playlists radio podcast podcasts audiobook audiobooks singer band jazz techno pop rock tune tunes " +
                "light lights lamp lamps lighting socket blinds shutters thermostat vacuum hoover heating tv television " +
                "taxi cab uber lyft train trains bus buses tube subway tram traffic timetable petrol " +
                "restaurant restaurants takeaway takeout pizzeria sushi burger burgers kebab recipe recipes " +
                "headline headlines newspaper election elections politics football stock stocks shares lottery " +
                "movie movies film films episode series twitter facebook instagram tiktok youtube tweet tweets " +
                "joke jokes riddle poem capital president population planet universe wikipedia horoscope"
        ),
        "pl" to mapOf(
            Kind.GOODS to "mleko chleb masło ser twaróg jogurt śmietana śmietanę jajka jajek bułki bułek mąka mąkę cukier sól pieprz olej oliwa oliwę ocet ryż makaron " +
                "ziemniaki ziemniaków cebula cebulę czosnek pomidory pomidorów ogórek ogórki papryka paprykę marchewka marchewkę marchew sałata sałatę szpinak " +
                "brokuły kalafior cukinia cukinię bakłażan pieczarki grzyby kukurydza fasola groszek soczewica jabłka jabłek gruszki banany bananów pomarańcze " +
                "cytryny cytrynę winogrona truskawki maliny borówki wiśnie brzoskwinie mango ananas arbuz awokado orzechy migdały rodzynki płatki owsianka musli " +
                "miód dżem czekolada czekoladę ciastka ciasto chipsy cukierki lody kawa kawę herbata herbatę sok woda wodę cola colę piwo wino mięso kurczak " +
                "kurczaka kiełbasa kiełbasę szynka szynkę boczek ryba rybę łosoś łososia tuńczyk krewetki tofu drożdże ketchup musztarda musztardę majonez zupa " +
                "pizza pizzę frytki chusteczki serwetki pieluchy pampersy szampon mydło dezodorant proszek gąbki baterie żarówki świece karma karmę żwirek " +
                "pietruszka imbir cynamon owoce warzywa napoje słodycze pieczywo",
            Kind.OCCASION to "koncert wywiadówka impreza imprezę przyjęcie wesele ślub chrzciny festiwal wystawa wystawę premiera przedstawienie turniej konferencja konferencję " +
                "kongres seminarium warsztaty webinar wykład szkolenie egzamin pogrzeb brunch randka randkę grill piknik zjazd zebranie kino teatr " +
                "opera cyrk targi mecz",
            Kind.VISIT to "dentystę fryzjera dentysta dentysty lekarz lekarza okulista okulisty dermatolog dermatologa pediatra pediatry ginekolog ginekologa ortopeda ortopedy " +
                "kardiolog kardiologa fizjoterapeuta fizjoterapeuty fizjoterapia masaż fryzjer kosmetyczka kosmetyczki weterynarz weterynarza notariusz " +
                "notariusza prawnik prawnika adwokat adwokata księgowy księgowa mechanik mechanika warsztat szczepienie terapeuta terapia położna rentgen",
            Kind.RELATIVE to "babci mamy mama mamie mamę tata tacie tatę taty matka matce ojciec ojcu babcia babcię dziadek dziadka dziadkowi rodzice rodziców siostra " +
                "siostrze siostrę siostry brat brata bratu córka córce córkę syn syna synowi dzieci wnuk wnuczka ciocia cioci wujek wujka kuzyn kuzynka siostrzeniec " +
                "bratanek siostrzenica bratanica szwagier szwagierka teściowa teściowej teść żona żonie żonę żony mąż męża mężowi dziewczyna chłopak narzeczony " +
                "narzeczona partner partnerka sąsiad sąsiadka sąsiadce sąsiadowi kolega koledze koleżanka koleżance szef szefa szefowi szefowa właściciel " +
                "współlokator opiekunka nauczyciel nauczycielka trener przyjaciel przyjaciółka hydraulik hydraulika " +
                "elektryk elektryka stolarz ogrodnik kominiarz ślusarz księgowa księgowy adwokat prawnik",
            Kind.PLACE to "rzymu lizbony berlin berlina londyn londynu paryż paryża rzym madryt madrytu barcelona barcelony lizbona praga pragi wiedeń wiednia budapeszt " +
                "budapesztu warszawa warszawy kraków krakowa gdańsk gdańska wrocław wrocławia poznań poznania zakopane zakopanego sopot sopotu włochy włoch hiszpania " +
                "hiszpanii francja francji grecja grecji chorwacja chorwacji niemcy niemiec turcja turcji egipt egiptu norwegia norwegii szwecja szwecji portugalia " +
                "portugalii austria austrii szwajcaria szwajcarii",
            Kind.SPORT to "basen joga jogę jogging bieganie pływanie pilates siłownia siłownię wspinaczka tenis piłka koszykówka siatkówka badminton golf taniec medytacja " +
                "medytację rozciąganie",
            Kind.MEDICINE to "witaminę antybiotyk ibuprofen paracetamol aspiryna aspirynę witamina witaminy magnez insulina insulinę syrop maść krople kapsułka kapsułkę",
            Kind.PLANT to "monstera fikus róża róże storczyk storczyka storczyki kaktus kaktusa kaktusy monsterę fikusa bluszcz paproć palma palmę pelargonie tulipany " +
                "sukulenty lawenda bazylia",
            Kind.PAPER to "umowa umowy faktura umowę fakturę faktury rachunek rachunki paragon zaświadczenie świadectwo certyfikat dyplom paszport paszportu polisa polisę " +
                "zeznanie wyciąg cv życiorys prezentacja prezentację instrukcja instrukcję gwarancja gwarancję formularz pdf",
            Kind.SHOP to SHOPS,
            Kind.SERVICE to SERVICES,
            Kind.LANGUAGE to "polski polsku angielski angielsku niemiecki niemiecku czeski czesku francuski francusku hiszpański hiszpańsku włoski włosku rosyjski ukraiński",
            Kind.HOME to "piwnicę okna piwnica garaż strych balkon taras ogród łazienka łazienkę kuchnia kuchnię salon sypialnia sypialnię rower pralka pralkę zmywarka " +
                "zmywarkę piekarnik lodówka lodówkę trawnik żywopłot śmieci pranie naczynia ogrzewanie",
            Kind.MONEY to "złotych złote euro pieniądze pieniędzy kasy groszy dolarów",
            Kind.WEEKDAY to "piątek poniedziałek wtorek środa środę czwartek sobota sobotę niedziela niedzielę",
            Kind.MONTH to "maja styczeń stycznia luty lutego marzec marca kwiecień kwietnia maj czerwiec czerwca lipiec lipca sierpień sierpnia wrzesień września październik " +
                "października listopad listopada grudzień grudnia",
            Kind.NUMBER to "dziesięć osiem dwa dwie trzy cztery pięć sześć siedem dziewięć jedenaście dwanaście trzynaście czternaście piętnaście szesnaście siedemnaście " +
                "osiemnaście dziewiętnaście dwadzieścia trzydzieści czterdzieści pięćdziesiąt sześćdziesiąt sto druga drugą trzecia trzecią trzeciej czwarta czwartą " +
                "czwartej piąta piątą piątej szósta szóstą szóstej siódma siódmą siódmej ósma ósmą ósmej dziewiąta dziewiątą dziewiątej dziesiąta dziesiątą dziesiątej " +
                "jedenasta jedenastą jedenastej dwunasta dwunastą dwunastej trzynastej czternastej piętnastej szesnastej siedemnastej osiemnastej dziewiętnastej",
            Kind.ELSEWHERE to "pogoda pogodę pogody pogodzie prognoza prognozę deszcz deszczu śnieg śniegu burza burzy temperatura temperaturę parasol parasolkę mgła grad słonecznie stopni " +
                "muzyka muzykę muzyki piosenka piosenkę piosenki utwór utwory album playlista playlistę playlisty radio podcast podcasty audiobook piosenkarz piosenkarka zespół jazz " +
                "światło światła lampa lampę lampy oświetlenie gniazdko rolety termostat klimatyzacja klimatyzację odkurzacz telewizor ogrzewanie " +
                "taksówka taksówkę taksówki uber pociąg pociągi pociągu pociągiem autobus autobusy metro tramwaj korek korki korków rozkład bilet bilety " +
                "restauracja restaurację restauracje restauracji pizzeria knajpa sushi burger burgery kebab przepis przepisy " +
                "nagłówki gazeta gazetę wybory polityka polityki giełda giełdzie akcje akcji lotto " +
                "film filmy serial seriale odcinek twitter facebook instagram tiktok youtube tweet " +
                "żart żarty dowcip kawał zagadka wiersz stolica stolicą prezydent prezydentem planeta wszechświat wikipedia horoskop"
        ),
        "cs" to mapOf(
            Kind.GOODS to "mléko chleba máslo sýr tvaroh jogurt smetana smetanu vejce vajíčka chléb rohlíky rohlíků housky mouka mouku cukr sůl pepř olej ocet rýže rýži " +
                "těstoviny špagety brambory brambor cibule cibuli česnek rajčata rajčat okurka okurky okurku paprika papriky papriku mrkev salát špenát brokolice " +
                "brokolici květák cuketa cuketu lilek houby žampiony kukuřice fazole hrášek čočka čočku jablka jablek hrušky banány banánů pomeranče citrony citron " +
                "hrozny jahody maliny borůvky třešně broskve mango ananas meloun avokádo ořechy mandle rozinky vločky müsli marmeláda marmeládu džem čokoláda " +
                "čokoládu sušenky koláč dort chipsy bonbony zmrzlina zmrzlinu káva kávu čaj džus voda vodu kola kolu pivo víno maso kuře párky klobása klobásu " +
                "šunka šunku slanina slaninu ryba rybu losos lososa tuňák krevety tofu droždí kečup hořčice hořčici majonéza majonézu polévka pizza pizzu hranolky " +
                "kapesníky ubrousky pleny plenky šampon mýdlo deodorant houbičky baterie žárovky svíčky granule stelivo žvýkačky petržel zázvor skořice ovoce " +
                "zelenina zeleninu pití sladkosti potraviny pečivo",
            Kind.OCCASION to "koncert turnaj party oslava oslavu večírek svatba svatbu křtiny festival výstava výstavu premiéra představení konference konferenci kongres " +
                "seminář workshop webinář přednáška přednášku školení zkouška zkoušku pohovor pohřeb rande grilovačka grilovačku piknik sraz kino divadlo opera cirkus " +
                "muzikál veletrh zápas",
            Kind.VISIT to "zubaře doktora zubař zubařem lékař lékaře doktor doktorem kožař oční pediatr pediatra gynekolog gynekologa ortoped ortopeda kardiolog kardiologa " +
                "fyzioterapeut fyzioterapeuta fyzioterapie masáž kadeřník kadeřníka kadeřnice kadeřnici holič holiče kosmetička kosmetičku veterinář veterináře notář " +
                "notáře právník právníka advokát účetní mechanik servis očkování prohlídka prohlídku terapeut terapie rentgen ultrazvuk",
            Kind.RELATIVE to "babičce mámě máma mámu mámy mamka mamce táta tátovi tátu matka matce otec otci babička babičku děda dědovi dědeček rodiče rodičům sestra sestře " +
                "sestru bratr bratrovi bratra dcera dceři dceru syn synovi syna děti vnuk vnučka teta tetě tetu strýc strýček bratranec sestřenice synovec neteř švagr " +
                "švagrovi švagrová tchyně tchyni tchán manželka manželce manželku manžel manželovi přítelkyně přítelkyni přítel příteli snoubenec snoubenka partner " +
                "partnerka soused sousedka sousedce sousedovi kolega kolegovi kolegyně kolegyni šéf šéfovi šéfa šéfová majitel spolubydlící chůva učitel učitelka " +
                "trenér kamarád kamarádka kamarádce kamarádovi instalatér instalatéra elektrikář elektrikáře truhlář zahradník kominík zámečník účetní právník advokát",
            Kind.PLACE to "vídně říma berlín berlína londýn londýna paříž paříže řím madrid madridu barcelona barcelony lisabon lisabonu vídeň budapešť budapešti praha prahy " +
                "brno brna ostrava ostravy plzeň plzně varšava varšavy krakov krakova itálie španělsko španělska francie řecko řecka chorvatsko chorvatska německo " +
                "německa turecko turecka egypt egypta norsko norska rakousko rakouska švýcarsko švýcarska polsko polska slovensko slovenska",
            Kind.SPORT to "bazén jóga jógu jogging běhání plavání pilates posilovna posilovnu lezení tenis fotbal basketbal volejbal badminton golf tanec turistika meditace " +
                "meditaci protahování",
            Kind.MEDICINE to "vitamin antibiotika ibuprofen paralen aspirin antibiotikum vitamín vitamíny hořčík inzulin inzulín sirup mast kapky kapsle",
            Kind.PLANT to "orchidej fíkus růže růži orchideje kaktus kaktusy monstera monsteru břečťan kapradina kapradinu palma palmu muškáty tulipány sukulenty levandule " +
                "bazalka bazalku",
            Kind.PAPER to "smlouva smlouvu smlouvy faktura fakturu faktury účtenka účtenku potvrzení vysvědčení certifikát diplom občanka pojistka pojistku přiznání výpis " +
                "životopis prezentace prezentaci návod záruka záruku formulář pdf",
            Kind.SHOP to SHOPS,
            Kind.SERVICE to SERVICES,
            Kind.LANGUAGE to "čeština češtiny češtinu česky angličtina angličtiny angličtinu anglicky němčina němčiny němčinu německy polština polštinu polsky francouzština francouzsky španělština španělsky slovenština slovensky ukrajinština ukrajinsky",
            Kind.HOME to "okna sklep garáž půda balkon terasa terasu zahrada zahradu koupelna koupelnu kuchyň kuchyni obývák ložnice ložnici kolo pračka pračku myčka myčku " +
                "trouba troubu lednice lednici trávník odpadky koš prádlo nádobí topení",
            Kind.MONEY to "korun koruny euro peníze peněz haléřů dolarů",
            Kind.WEEKDAY to "pátek pondělí úterý středa středu čtvrtek sobota sobotu neděle neděli",
            Kind.MONTH to "května leden ledna únor února březen března duben dubna květen červen června červenec července srpen srpna září říjen října listopad listopadu " +
                "prosinec prosince",
            Kind.NUMBER to "deset osm dva dvě tři čtyři pět šest sedm devět jedenáct dvanáct třináct čtrnáct patnáct šestnáct sedmnáct osmnáct devatenáct dvacet třicet " +
                "čtyřicet padesát šedesát sto druhá druhé třetí čtvrtá čtvrté pátá páté šestá šesté sedmá sedmé osmá osmé devátá deváté desátá desáté jedenáctá " +
                "jedenácté dvanáctá dvanácté",
            Kind.ELSEWHERE to "počasí předpověď déšť dešti prší sníh sněžit bouřka bouřku teplota teplotu deštník mlha kroupy slunečno stupňů " +
                "hudba hudbu hudby písnička písničku písničky píseň písně skladba skladbu album playlist rádio podcast podcasty audiokniha zpěvák zpěvačka kapela jazz " +
                "světlo světla lampa lampu lampy osvětlení zásuvka zásuvku žaluzie termostat klimatizace klimatizaci vysavač kávovar televize televizi topení " +
                "taxi taxík taxíka uber vlak vlaky vlaku vlakem autobus autobusy metro tramvaj zácpa zácpy doprava dopravu jízdenka jízdenku " +
                "restaurace restauraci pizzerie hospoda sushi burger burgery kebab recept recepty " +
                "titulky noviny volby politika politiky burza burze akcie lotto " +
                "film filmy seriál seriály epizoda twitter facebook instagram tiktok youtube tweet " +
                "vtip vtipy hádanka báseň hlavní prezident prezidentem planeta vesmír wikipedie horoskop"
        )
    )
}
