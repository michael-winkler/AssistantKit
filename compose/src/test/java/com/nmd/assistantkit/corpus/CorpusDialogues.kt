package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantContext
import com.nmd.assistantkit.core.AssistantContextResolver
import com.nmd.assistantkit.core.AssistantDialogue
import com.nmd.assistantkit.core.AssistantDialogueTurn
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantUnderstanding
import java.time.LocalDate

/**
 * Conversations: what the last sentence means only because of the one before.
 *
 * "Lösch sie", "und Butter", "nein, Lisa", "lieber halb acht" - each is noise by itself. A turn is
 * understood when it reaches the skill that is meant **and** the request handed to the host carries
 * the word it is about: a message to "ihr" is of no use to anybody.
 */
internal object CorpusDialogues {

    /** What stands between two turns of one conversation. */
    private const val NEXT = " > "

    /** The last turn of [talk], with everything before it said first. */
    fun lastTurn(talk: String, index: AssistantIndex, today: LocalDate): AssistantDialogueTurn {
        var context = AssistantContext()
        return talk.split(NEXT).map { said ->
            AssistantDialogue.interpret(context, said, index, today).also { context = next(context, said, it, index, today) }
        }.last()
    }

    /** What the conversation is about afterwards, as the view model keeps it. */
    private fun next(
        context: AssistantContext, said: String, turn: AssistantDialogueTurn, index: AssistantIndex, today: LocalDate
    ): AssistantContext = when (val result = turn.reading.result) {
        is AssistantUnderstanding.Act -> context.about(result.skill, turn.request)
        is AssistantUnderstanding.NeedsClarification -> AssistantContext(
            query = turn.request, pending = result.candidates, doubt = result.doubt, topic = context.topic
        )
        is AssistantUnderstanding.Explain -> result.skill?.let { context.about(it, said) } ?: context.forgotten()
        is AssistantUnderstanding.Unclear -> when {
            AssistantContextResolver.needsTopic(said, index, today) -> AssistantContext(unresolved = said)
            context.isRepairing -> context
            else -> context.forgotten()
        }
    }

    private infix fun String.to(expected: String) = CorpusCases.Case(this, expected)

    /** The request of the last turn has to carry [words]. */
    private infix fun CorpusCases.Case.about(words: String) = copy(carries = words)

    val german = listOf(
        "Zeig mir meine Notizen > und die Aufgaben" to CorpusCatalog.TASKS,
        "Ruf Anna an > und schick ihr eine Nachricht" to CorpusCatalog.MESSAGE_SEND about "Anna",
        "Ruf Anna an > schreib ihr, dass ich später komme" to CorpusCatalog.MESSAGE_SEND about "Anna",
        "Schreib Jonas eine Nachricht > ruf ihn lieber an" to CorpusCatalog.CONTACT_CALL about "Jonas",
        "Schreib Jonas eine Nachricht > doch lieber anrufen" to CorpusCatalog.CONTACT_CALL about "Jonas",
        "Wann hat Anna Geburtstag > ruf sie an" to CorpusCatalog.CONTACT_CALL about "Anna",
        "Such die Nummer von Peter > ruf ihn an" to CorpusCatalog.CONTACT_CALL about "Peter",
        "Wie viele Notizen habe ich > zeig sie mir" to CorpusCatalog.NOTES,
        "Wie viele Notizen habe ich > zeig mal" to CorpusCatalog.NOTES,
        "Zeig mir die Aufgaben > nur die offenen" to CorpusCatalog.TASK_OPEN,
        "Zeig mir die Erinnerungen > lösch sie" to CorpusCatalog.REMINDER_CLEAR,
        "Zeig mir die Erinnerungen > lösch sie alle" to CorpusCatalog.REMINDER_CLEAR,
        "Zeig mir die Erinnerungen > weg damit" to CorpusCatalog.REMINDER_CLEAR,
        "Such die Notiz über den Urlaub > lösch sie" to CorpusCatalog.NOTE_DELETE about "Urlaub",
        "Such die Notiz über den Urlaub > und die über Kochen" to CorpusCatalog.NOTE_SEARCH about "Kochen",
        "Such in meinen Notizen nach Rezept > und nach Garten" to CorpusCatalog.NOTE_SEARCH about "Garten",
        "Öffne die Einkaufsliste > setz Milch drauf" to CorpusCatalog.SHOPPING_ADD about "Milch",
        "Öffne die Einkaufsliste > Milch und Butter" to CorpusCatalog.SHOPPING_ADD about "Milch",
        "Setz Milch auf die Einkaufsliste > und Butter" to CorpusCatalog.SHOPPING_ADD about "Butter",
        "Setz Milch auf die Einkaufsliste > Butter auch" to CorpusCatalog.SHOPPING_ADD about "Butter",
        "Setz Milch auf die Einkaufsliste > zeig sie mir" to CorpusCatalog.SHOPPING,
        "Stell einen Wecker auf sieben > nein, halb acht" to CorpusCatalog.ALARM_CREATE about "halb acht",
        "Stell einen Wecker auf sieben > lieber halb acht" to CorpusCatalog.ALARM_CREATE about "halb acht",
        "Stell einen Wecker auf sieben > und noch einen auf acht" to CorpusCatalog.ALARM_CREATE about "acht",
        "Stell einen Timer auf 10 Minuten > mach 15 draus" to CorpusCatalog.TIMER_START about "15",
        "Erinnere mich morgen an den Müll > und übermorgen auch" to CorpusCatalog.REMINDER_CREATE about "Müll",
        "Erinnere mich morgen an den Müll > und an die Wäsche" to CorpusCatalog.REMINDER_CREATE about "Wäsche",
        "Erinnere mich morgen an den Müll > schreib das auch als Aufgabe auf" to CorpusCatalog.TASK_CREATE about "Müll",
        "Was steht heute an > und morgen?" to CorpusCatalog.APPOINTMENT_NEXT about "morgen",
        "Was steht heute an > und am Freitag" to CorpusCatalog.APPOINTMENT_NEXT about "Freitag",
        "Wann ist mein nächster Termin > sag ihn ab" to CorpusCatalog.APPOINTMENT_CANCEL,
        "Wann ist mein nächster Termin > erinnere mich daran" to CorpusCatalog.REMINDER_CREATE,
        "Trag morgen um zehn Zahnarzt ein > erinnere mich daran" to CorpusCatalog.REMINDER_CREATE about "Zahnarzt",
        "Trag morgen um zehn Zahnarzt ein > verschieb das auf elf" to CorpusCatalog.APPOINTMENT_CREATE about "elf",
        "Zeig mir meine Fotos > nur das letzte" to CorpusCatalog.PHOTO_LAST,
        "Zeig mir das letzte Foto > teil es" to CorpusCatalog.PHOTO_SHARE,
        "Zeig mir das letzte Foto > schick es Anna" to CorpusCatalog.PHOTO_SHARE about "Anna",
        "Wie viel habe ich diesen Monat ausgegeben > und letzten Monat?" to CorpusCatalog.EXPENSE_MONTH about "letzten Monat",
        "Wo ist mein Paket > zeig alle" to CorpusCatalog.PARCELS,
        "Mach das Licht dunkel > wieder zurück" to CorpusCatalog.DARK_MODE,
        "Welche Aufgaben sind offen > die erste ist erledigt" to CorpusCatalog.TASK_DONE,
        "Neue Aufgabe: Fenster putzen > ist erledigt" to CorpusCatalog.TASK_DONE about "Fenster",
        "Neue Notiz: Reifen wechseln > lösch sie wieder" to CorpusCatalog.NOTE_DELETE about "Reifen",
        "Wie ist das Wetter > und morgen?" to CorpusCases.NO_ACTION,
        "Erinnere mich um sieben an den Müll > nein, um acht" to CorpusCatalog.REMINDER_CREATE about "um acht an den Müll",
        "Stell einen Timer auf 10 Minuten > doch lieber 20 Minuten" to CorpusCatalog.TIMER_START about "20 Minuten",
        "Weck mich um 6:30 Uhr > mach 7 Uhr draus" to CorpusCatalog.ALARM_CREATE about "7 Uhr",
        "Wann hat Anna Geburtstag > und Peter?" to CorpusCatalog.BIRTHDAY_NEXT about "Peter",
        "Wann hat Anna Geburtstag > wie ist ihre Nummer" to CorpusCatalog.CONTACT_SEARCH about "Anna",
        "Ruf Anna an > und Peter auch" to CorpusCatalog.CONTACT_CALL about "Peter",
        "Neue Notiz: Reifen wechseln > mach daraus eine Aufgabe" to CorpusCatalog.TASK_CREATE about "Reifen wechseln",
        "Neue Notiz: Reifen wechseln > setz das auf die Einkaufsliste" to CorpusCatalog.SHOPPING_ADD about "Reifen",
        "Zeig mir meine Notizen > mach es dunkel" to CorpusCatalog.DARK_MODE about "mach es dunkel",
        "Ruf Anna an > zeig mir die Aufgaben" to CorpusCatalog.TASKS about "zeig mir die Aufgaben",
        "Ruf Anna an > Können Sie mir den Kalender zeigen" to CorpusCatalog.CALENDAR about "Können Sie mir",
        "Setz Milch auf die Einkaufsliste > und das Wetter?" to CorpusCases.NO_ACTION,
        "Setz Milch auf die Einkaufsliste > und was steht morgen an" to CorpusCatalog.APPOINTMENT_NEXT about "morgen",
        "Zeig mir die Erinnerungen > erinnere mich daran, dass ich Milch kaufe" to CorpusCatalog.REMINDER_CREATE about "daran, dass ich Milch",
        "Wie viele Notizen habe ich > wie spät ist es" to CorpusCases.NO_ACTION,
        "Setz Milch auf die Einkaufsliste > erzähl mir einen Witz" to CorpusCases.NO_ACTION,
        "Zeig mir die Nummer von Lisa > schick ihr eine SMS" to CorpusCatalog.MESSAGE_SEND about "Lisa",
        "Hat mir Peter geschrieben > ruf ihn mal zurück" to CorpusCatalog.CONTACT_CALL about "Peter",
        "Schreib meiner Schwester, dass ich komme > wann hat sie eigentlich Geburtstag" to CorpusCatalog.BIRTHDAY_NEXT about "Schwester",
        "Trag Zahnarzt für Montag um neun in den Kalender ein > erinner mich dran" to CorpusCatalog.REMINDER_CREATE about "Zahnarzt",
        "Trag einen Termin für Montag um neun ein > nee, um zehn" to CorpusCatalog.APPOINTMENT_CREATE about "zehn",
        "Erinnere mich an die Wäsche > ach nein, vergiss es" to CorpusCases.NO_ACTION,
        "Was hab ich morgen vor > sag das Zweite ab" to CorpusCatalog.APPOINTMENT_CANCEL,
        "Neue Aufgabe: Rasen mähen > schreib noch Hecke schneiden dazu" to CorpusCatalog.TASK_CREATE about "Hecke",
        "Schreib Brot auf die Einkaufsliste > und Käse und Wurst" to CorpusCatalog.SHOPPING_ADD about "Käse",
        "Schreib Brot auf die Einkaufsliste > Käse brauch ich auch noch" to CorpusCatalog.SHOPPING_ADD about "Käse",
        "Schreib Brot auf die Einkaufsliste > lösch das wieder" to CorpusCatalog.SHOPPING_CLEAR,
        "Such die Notiz mit dem WLAN Passwort > und jetzt lösch sie bitte" to CorpusCatalog.NOTE_DELETE about "WLAN",
        "Zeig mir meine Aufgaben > mach die mit dem Keller fertig" to CorpusCatalog.TASK_DONE about "Keller",
        "Stell den Wecker auf halb sieben > mach viertel nach draus" to CorpusCatalog.ALARM_CREATE about "viertel",
        "Stell den Wecker auf halb sieben > schalt ihn wieder aus" to CorpusCatalog.ALARM_OFF,
        "Starte einen Timer für 5 Minuten > stopp ihn" to CorpusCatalog.TIMER_STOP,
        "Starte einen Timer für 5 Minuten > doch lieber 7" to CorpusCatalog.TIMER_START about "7 Minuten",
        "Wer hat als nächstes Geburtstag > ruf da mal an" to CorpusCatalog.CONTACT_CALL,
        "Ruf Oma an > und danach Peter" to CorpusCatalog.CONTACT_CALL about "Peter",
        "Ich hab 20 Euro fürs Tanken ausgegeben > nein, 25" to CorpusCatalog.EXPENSE_ADD about "25 Euro",
        "Ich hab 20 Euro fürs Tanken ausgegeben > wie viel ist das diesen Monat insgesamt" to CorpusCatalog.EXPENSE_MONTH,
        "Mach den Bildschirm dunkel > mach es wieder hell" to CorpusCatalog.DARK_MODE,
        "Notiere: Reifendruck prüfen > und erinner mich morgen daran" to CorpusCatalog.REMINDER_CREATE about "Reifendruck",
        "Zeig mir das letzte Foto > schick das an Lisa" to CorpusCatalog.PHOTO_SHARE about "Lisa",
        "Wo wohnt Peter > und wie ist seine Nummer" to CorpusCatalog.CONTACT_SEARCH about "Peter",
        "Zeig mir meine Termine > und die Geburtstage" to CorpusCatalog.BIRTHDAYS,
        "Wie viele Notizen habe ich > öffne sie" to CorpusCatalog.NOTES,
        "Welche Pflanzen muss ich heute gießen > hab ich gemacht" to CorpusCatalog.PLANT_WATERED,
        "Muss ich noch was erledigen > zeig mir die alle" to CorpusCatalog.TASKS,
        "Welche Termine hab ich am Montag > sag den ersten ab" to CorpusCatalog.APPOINTMENT_CANCEL,
        "Wann hat Mama Geburtstag > schreib ihr einen Glückwunsch" to CorpusCatalog.MESSAGE_SEND about "Mama",
        "Zeig mir den Kontakt von Herrn Weber > schick ihm eine Nachricht" to CorpusCatalog.MESSAGE_SEND about "Weber",
        "Zeig mir den Kontakt von Herrn Weber > lösch ihn" to CorpusCases.NO_ACTION,
        "Neue Notiz: Idee für den Garten > zeig mir alle" to CorpusCatalog.NOTES,
        "Such meine Notiz zum Elternabend > hab ich dazu auch eine Aufgabe" to CorpusCatalog.TASK_OPEN,
        "Erinnere mich heute Abend an die Tabletten > und morgen Abend auch" to CorpusCatalog.REMINDER_CREATE about "Tabletten",
        "Erinnere mich heute Abend an die Tabletten > mach morgen draus" to CorpusCatalog.REMINDER_CREATE about "Tabletten",
        "Setz Eier auf die Einkaufsliste > und noch Mehl" to CorpusCatalog.SHOPPING_ADD about "Mehl",
        "Setz Eier auf die Einkaufsliste > ach und Hefe bitte" to CorpusCatalog.SHOPPING_ADD about "Hefe",
        "Setz Eier auf die Einkaufsliste > leer sie" to CorpusCatalog.SHOPPING_CLEAR,
        "Öffne den Kalender > trag da morgen Zahnarzt ein" to CorpusCatalog.APPOINTMENT_CREATE about "Zahnarzt",
        "Wann muss ich morgen aufstehen > stell mir dafür einen Wecker" to CorpusCatalog.ALARM_CREATE,
        "Weck mich um sieben > und um acht nochmal" to CorpusCatalog.ALARM_CREATE about "acht",
        "Hab ich ungelesene Nachrichten > lies sie vor" to CorpusCatalog.MESSAGE_UNREAD,
        "Zeig mir die offenen Aufgaben > hak die erste ab" to CorpusCatalog.TASK_DONE,
        "Ruf Peter an > doch nicht" to CorpusCases.NO_ACTION,
        "Ruf Peter an > Quatsch, Lisa" to CorpusCatalog.CONTACT_CALL about "Lisa",
        "Ruf Peter an > nein, Lisa" to CorpusCatalog.CONTACT_CALL about "Lisa",
        "Schreib Peter dass ich später komme > und Lisa auch" to CorpusCatalog.MESSAGE_SEND about "Lisa",
        "Wie viel hab ich im November ausgegeben > und im Dezember" to CorpusCatalog.EXPENSE_MONTH about "Dezember",
        "Wie viel hab ich im November ausgegeben > zeig mir die Ausgaben" to CorpusCatalog.EXPENSES,
        "Was steht am Samstag an > und Sonntag" to CorpusCatalog.APPOINTMENT_NEXT about "Sonntag",
        "Spiel Musik > und lauter" to CorpusCases.NO_ACTION,
        "Setz Eier auf die Einkaufsliste > wie wird das Wetter" to CorpusCases.NO_ACTION,
        "Setz Eier auf die Einkaufsliste > und wie wird das Wetter" to CorpusCases.NO_ACTION,
        "Such die Notiz zum Umzug > lies sie mir vor" to CorpusCatalog.NOTE_SEARCH about "Umzug",
        "Such die Notiz zum Umzug > wirf die weg" to CorpusCatalog.NOTE_DELETE about "Umzug",
        "Welche Aufgaben sind noch offen > leg eine neue an" to CorpusCatalog.TASK_CREATE,
        "Ruf meinen Bruder an > schreib ihm lieber" to CorpusCatalog.MESSAGE_SEND about "Bruder",
        "Schreib Lisa, dass ich im Stau stehe > und Tom auch" to CorpusCatalog.MESSAGE_SEND about "Tom",
        "Setz Brot auf die Einkaufsliste > und Käse und Wurst" to CorpusCatalog.SHOPPING_ADD about "Käse",
        "Setz Brot auf die Einkaufsliste > zeig sie mir mal" to CorpusCatalog.SHOPPING,
        "Stell einen Timer auf 20 Minuten > mach lieber 25" to CorpusCatalog.TIMER_START about "25",
        "Stell einen Timer auf 20 Minuten > halt ihn an" to CorpusCatalog.TIMER_STOP,
        "Weck mich morgen um sechs > ach nee, halb sieben" to CorpusCatalog.ALARM_CREATE about "halb sieben",
        "Erinnere mich um drei an den Anruf > sagen wir vier" to CorpusCatalog.REMINDER_CREATE about "vier",
        "Was kostet mich der Dezember > wie viele Notizen hab ich" to CorpusCatalog.NOTE_COUNT,
        "Zeig mir die Einkaufsliste > mach es heller" to CorpusCatalog.DARK_MODE,
        "Wann hat Papa Geburtstag > und Oma" to CorpusCatalog.BIRTHDAY_NEXT about "Oma",
        "Neue Aufgabe: Steuer machen > erinner mich daran" to CorpusCatalog.REMINDER_CREATE about "Steuer",
        "Trag am Freitag einen Termin mit Jonas ein > nein, am Samstag" to CorpusCatalog.APPOINTMENT_CREATE about "Samstag",
        "Öffne die Notizen > wie wird das Wetter morgen" to CorpusCases.NO_ACTION,
        "Ruf Tom an > nee, die Lisa" to CorpusCatalog.CONTACT_CALL about "Lisa",
        "Wie viele Aufgaben hab ich noch > lösch sie alle" to CorpusCases.NO_ACTION
    )

    val english = listOf(
        "Call Anna > and send her a message" to CorpusCatalog.MESSAGE_SEND about "Anna",
        "Text Tom > actually call him" to CorpusCatalog.CONTACT_CALL about "Tom",
        "How many notes do I have > show them to me" to CorpusCatalog.NOTES,
        "Show my reminders > delete them" to CorpusCatalog.REMINDER_CLEAR,
        "Show my tasks > only the open ones" to CorpusCatalog.TASK_OPEN,
        "Find my note about the trip > delete it" to CorpusCatalog.NOTE_DELETE about "trip",
        "Open the shopping list > add milk" to CorpusCatalog.SHOPPING_ADD about "milk",
        "Add milk to the shopping list > and butter" to CorpusCatalog.SHOPPING_ADD about "butter",
        "Set an alarm for seven > make it eight" to CorpusCatalog.ALARM_CREATE about "eight",
        "When is my next appointment > remind me about it" to CorpusCatalog.REMINDER_CREATE,
        "When is my next appointment > cancel it" to CorpusCatalog.APPOINTMENT_CANCEL,
        "Remind me tomorrow about the bins > and on Friday too" to CorpusCatalog.REMINDER_CREATE about "bins",
        "Show me the last photo > share it" to CorpusCatalog.PHOTO_SHARE,
        "What's on today > and tomorrow?" to CorpusCatalog.APPOINTMENT_NEXT about "tomorrow",
        "Find Peter's number > call him" to CorpusCatalog.CONTACT_CALL about "Peter",
        "Remind me at seven about the bins > no, at eight" to CorpusCatalog.REMINDER_CREATE about "eight about the bins",
        "Set a timer for 10 minutes > make it 15" to CorpusCatalog.TIMER_START about "15 minutes",
        "When is Anna's birthday > and Tom's?" to CorpusCatalog.BIRTHDAY_NEXT about "Tom",
        "New note: change tyres > delete it" to CorpusCatalog.NOTE_DELETE about "tyres",
        "Show my notes > what's the weather like" to CorpusCases.NO_ACTION,
        "Find Lisa's number > text her that I'm late" to CorpusCatalog.MESSAGE_SEND about "Lisa",
        "Add bread to the shopping list > and cheese" to CorpusCatalog.SHOPPING_ADD about "cheese",
        "Add bread to the shopping list > cheese too" to CorpusCatalog.SHOPPING_ADD about "cheese",
        "Remind me to water the plants > actually at six" to CorpusCatalog.REMINDER_CREATE about "six",
        "Set the alarm for half past six > no, quarter to seven" to CorpusCatalog.ALARM_CREATE about "quarter to seven",
        "Set the alarm for half past six > turn it off again" to CorpusCatalog.ALARM_OFF,
        "Start a timer for five minutes > stop it" to CorpusCatalog.TIMER_STOP,
        "Start a timer for five minutes > make that ten" to CorpusCatalog.TIMER_START about "ten minutes",
        "Find the note with the wifi password > get rid of it" to CorpusCatalog.NOTE_DELETE about "wifi",
        "Call grandma > and then Peter" to CorpusCatalog.CONTACT_CALL about "Peter",
        "How many notes do I have > open them" to CorpusCatalog.NOTES,
        "New task: mow the lawn > remind me about it tomorrow" to CorpusCatalog.REMINDER_CREATE about "mow",
        "What's my next appointment > call it off" to CorpusCatalog.APPOINTMENT_CANCEL,
        "Where does Peter live > and what's his number" to CorpusCatalog.CONTACT_SEARCH about "Peter",
        "Show me the last photo > send it to Lisa" to CorpusCatalog.PHOTO_SHARE about "Lisa",
        "When's mum's birthday > call her" to CorpusCatalog.CONTACT_CALL about "mum",
        "Call Peter > no, Lisa" to CorpusCatalog.CONTACT_CALL about "Lisa",
        "Text Peter that I'm late > and Lisa too" to CorpusCatalog.MESSAGE_SEND about "Lisa",
        "Add eggs to the shopping list > oh and yeast" to CorpusCatalog.SHOPPING_ADD about "yeast",
        "Wake me at seven > and again at eight" to CorpusCatalog.ALARM_CREATE about "eight",
        "How much did I spend in November > and in December" to CorpusCatalog.EXPENSE_MONTH about "December",
        "Show my open tasks > tick off the first one" to CorpusCatalog.TASK_DONE,
        "New note: garden idea > turn it into a task" to CorpusCatalog.TASK_CREATE about "garden",
        "Open the calendar > put the dentist in there for tomorrow" to CorpusCatalog.APPOINTMENT_CREATE about "dentist",
        "Find my note about the move > delete it" to CorpusCatalog.NOTE_DELETE about "move",
        "Find my note about the move > read it to me" to CorpusCatalog.NOTE_SEARCH about "move",
        "Call my brother > text him instead" to CorpusCatalog.MESSAGE_SEND about "brother",
        "Put bread on the shopping list > and cheese" to CorpusCatalog.SHOPPING_ADD about "cheese",
        "Set a timer for 20 minutes > make that 25" to CorpusCatalog.TIMER_START about "25",
        "Wake me at six > no, half past six" to CorpusCatalog.ALARM_CREATE about "half past six",
        "When's my next appointment > cancel it" to CorpusCatalog.APPOINTMENT_CANCEL,
        "New task: do the taxes > remind me about it" to CorpusCatalog.REMINDER_CREATE about "taxes",
        "When is dad's birthday > and grandma's" to CorpusCatalog.BIRTHDAY_NEXT about "grandma",
        "Text Lisa that I'm stuck in traffic > Tom as well" to CorpusCatalog.MESSAGE_SEND about "Tom"
    )

    val polish = listOf(
        "Zadzwoń do Anny > i wyślij jej wiadomość" to CorpusCatalog.MESSAGE_SEND about "Ann",
        "Ile mam notatek > pokaż je" to CorpusCatalog.NOTES,
        "Pokaż przypomnienia > usuń je" to CorpusCatalog.REMINDER_CLEAR,
        "Otwórz listę zakupów > dodaj mleko" to CorpusCatalog.SHOPPING_ADD about "mleko",
        "Co mam dzisiaj > a jutro?" to CorpusCatalog.APPOINTMENT_NEXT about "jutro",
        "Znajdź notatkę o urlopie > usuń ją" to CorpusCatalog.NOTE_DELETE about "urlop",
        "Ustaw budzik na siódmą > raczej na ósmą" to CorpusCatalog.ALARM_CREATE about "ósmą",
        "Ustaw minutnik na 10 minut > zmień na 15" to CorpusCatalog.TIMER_START about "15 minut",
        "Dodaj mleko do listy zakupów > i masło" to CorpusCatalog.SHOPPING_ADD about "masło",
        "Znajdź numer Lisy > napisz do niej, że się spóźnię" to CorpusCatalog.MESSAGE_SEND about "Lis",
        "Dodaj chleb do listy zakupów > i ser" to CorpusCatalog.SHOPPING_ADD about "ser",
        "Ustaw budzik na wpół do siódmej > wyłącz go" to CorpusCatalog.ALARM_OFF,
        "Uruchom minutnik na 5 minut > nie, na 7" to CorpusCatalog.TIMER_START about "7 minut",
        "Ile mam notatek > otwórz je" to CorpusCatalog.NOTES,
        "Znajdź notatkę z hasłem > skasuj ją" to CorpusCatalog.NOTE_DELETE about "hasł",
        "Zadzwoń do Piotra > nie, do Lisy" to CorpusCatalog.CONTACT_CALL about "Lisy",
        "Kiedy mama ma urodziny > zadzwoń do niej" to CorpusCatalog.CONTACT_CALL about "mam",
        "Obudź mnie o siódmej > i o ósmej" to CorpusCatalog.ALARM_CREATE about "ósmej",
        "Dodaj jajka do listy zakupów > i jeszcze drożdże" to CorpusCatalog.SHOPPING_ADD about "drożdże",
        "Znajdź notatkę o przeprowadzce > usuń ją" to CorpusCatalog.NOTE_DELETE about "przeprowadz",
        "Ustaw minutnik na 20 minut > lepiej na 25" to CorpusCatalog.TIMER_START about "25",
        "Zadzwoń do Tomka > napisz do niego" to CorpusCatalog.MESSAGE_SEND about "Tom"
    )

    val czech = listOf(
        "Zavolej Anně > a pošli jí zprávu" to CorpusCatalog.MESSAGE_SEND about "Ann",
        "Kolik mám poznámek > ukaž je" to CorpusCatalog.NOTES,
        "Ukaž připomínky > smaž je" to CorpusCatalog.REMINDER_CLEAR,
        "Otevři nákupní seznam > přidej mléko" to CorpusCatalog.SHOPPING_ADD about "mléko",
        "Co mám dnes > a zítra?" to CorpusCatalog.APPOINTMENT_NEXT about "zítra",
        "Najdi poznámku o dovolené > smaž ji" to CorpusCatalog.NOTE_DELETE about "dovolen",
        "Nastav budík na sedm > radši na osm" to CorpusCatalog.ALARM_CREATE about "osm",
        "Přidej mléko na nákupní seznam > a máslo" to CorpusCatalog.SHOPPING_ADD about "máslo",
        "Nastav minutku na 10 minut > ne, 15" to CorpusCatalog.TIMER_START about "15 minut",
        "Najdi číslo na Lucii > napiš jí, že přijdu pozdě" to CorpusCatalog.MESSAGE_SEND about "Luci",
        "Přidej chleba na nákupní seznam > a sýr" to CorpusCatalog.SHOPPING_ADD about "sýr",
        "Nastav budík na půl sedmé > vypni ho" to CorpusCatalog.ALARM_OFF,
        "Spusť minutku na 5 minut > ne, na 7" to CorpusCatalog.TIMER_START about "7 minut",
        "Kolik mám poznámek > otevři je" to CorpusCatalog.NOTES,
        "Najdi poznámku s heslem > vymaž ji" to CorpusCatalog.NOTE_DELETE about "hesl",
        "Zavolej Petrovi > ne, Lucii" to CorpusCatalog.CONTACT_CALL about "Lucii",
        "Kdy má máma narozeniny > zavolej jí" to CorpusCatalog.CONTACT_CALL about "mám",
        "Vzbuď mě v sedm > a v osm" to CorpusCatalog.ALARM_CREATE about "osm",
        "Přidej vejce na nákupní seznam > a ještě droždí" to CorpusCatalog.SHOPPING_ADD about "droždí",
        "Najdi poznámku o stěhování > smaž ji" to CorpusCatalog.NOTE_DELETE about "stěhov",
        "Nastav minutku na 20 minut > radši 25" to CorpusCatalog.TIMER_START about "25",
        "Zavolej Tomášovi > napiš mu" to CorpusCatalog.MESSAGE_SEND about "Tom"
    )
}
