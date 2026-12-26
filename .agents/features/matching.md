# Matching & Conversation

## From input to answer
1. **Normalize** (`AssistantEngine.normalize`): lowercase, umlauts spelled out, punctuation off.
2. **Index** (`AssistantIndexBuilder`): the host's skills with their keywords, subject words and
   verb groups (`AssistantWordGroup`), plus optional help entries.
   What the app wrote down itself - a title, a keyword, an example, a practice sentence - is taken at its word
   before anything is scored (`AssistantIndex.writtenFor`), with any number in it. Where several skills
   have the same and the reading is not clearly one of them, it asks which is meant. What the person's own
   choice taught goes first.
3. **Score**: exact keyword, inflection, typo and sound-alike (`AssistantPhonetics`) matches,
   weighted by how much a word separates one skill from the others (`AssistantWeights`).
   German particles are glued back onto their verb, in the input and in keywords alike ("steht
   ... an" = "ansteht"); only interchangeable groups are swapped into keywords (never
   `REMAINDER`/`BALANCE`). Before an infinitive marker ("remind me *to* call") only the main
   clause is scored when it names something by itself. "Wo ist/liegt/befindet sich meine ..." (one thing) is read
   as the `SEARCH` group; "Wo sind meine ..." (the list) still opens it. Each word of a phrase
   must be carried by its own input word; hyphenated words are also read joined ("E-Mail" ->
   "email"), counted only as themselves.
   A particle ("nach", "unter") never counts as the start of a longer keyword; words written
   together ("wieviele") are split; "daran"/"dass" open a German clause like "to"; a refusal of
   forgetting ("vergiss nicht", "don't let me forget") adds the verb of reminding. Words that
   share a concept (`AssistantConcepts`: "Termin/Verabredung/Meeting", "příští/další") count
   like an inflection; a host's subjects never go there.
   "Gibt es eine ...", "Is there a ..." search like "Wo ist ..." when the thing is a door's own
   noun and no other capability's word; a Polish or Czech infinitive
   shares its stem with the imperative ("zanotować"/"zanotuj").
   "don't" is joined back into "dont"; a Czech verb with "ne" written on ("nemaž") refuses. A
   refusal of what is gone refuses nothing ("Wir haben keine Butter mehr"), and neither does "bevor
   ich's vergesse". A refusal followed by "sondern"/"but"/"ale"/"nur" (or at the start of the sentence, by a comma)
   is a correction: what follows is read on its own when it names something. So is an order to show
   or open something after the comma ("Ich will nicht in den Kalender, zeig mir die Notizen").
   A word that is only part of a date (the "nächste" of "nächste Woche", the "next" of "next
   week") counts for no keyword; a word that is a date by itself ("heute") still does.
   The intent model reads concepts as features too, so a class taught "Termin" knows
   "Verabredung"; a host's `trainingRes` sentences (separated by `|`) train it, never the keywords.
   The corpus report ends with a knowledge table: verb words, expanded keywords and the intent
   model's parameters per language, and the size of the concepts.
4. **Semantics** (`AssistantSemantics`): negation scope, questions vs. instructions.
   **Two requests in one sentence** (`AssistantRequests`) come before everything else: the sentence
   is cut at the "and" of its own language (the Polish "i" is the English "I"), at commas and full
   stops, never in front of a subordinate clause; each piece then runs through all the steps by
   itself. A piece that asks for nothing of its own goes back to the one before ("an Milch und
   Brot", "Mam wizytę jutro, zapisz to"); a second noun borrows the verb ("Lösch die Notizen und
   die Einkaufsliste"). `Act.requests` holds the words of each. The conversation takes the next one
   up when the one before is finished: reading is answered at once, writing is asked about first.
5. **Help or skill**: the question bonus goes to help only when the question reached its heading,
   never for "my ..." questions, "wo/where" questions a door answers, or questions after one's
   own state ("schon", "noch nicht"); a statement whose skill keyword was said outright is acted
   on. "Was bedeutet ...", "Was ist das ..." and "Wie ... ich" questions are explained when the
   heading is reached. Date words never count for help; "wie viele" questions never get the
   help bonus. A day beside a door, or a span of hours in a statement that reached a reader,
   means the action the host declared with `impliedBy` - also when the verb is one of creating.
   A door's word with a number of five digits and more names one item: the reading the host
   declared with `impliedBy` NUMBER takes it (else a reader that scored close), never a writer.
6. **Decide**: a clear winner is answered; close candidates are offered as chips; writing skills
   are never carried out on a guess (`AssistantRisk`). A verb of creating with a day and no
   subject asks back among the actions that day implies (`impliedBy`).
   When the rules only found a door, the intent model may take a writing action behind it if the
   meaning agrees: always confirmed, never in a question, a refusal or a sentence that asks to see
   or find, and a destroying one only with a verb of writing. A single harmless reading left to
   ask back about is answered instead when the meaning puts it first as well.

7. **Weigh** (`AssistantDecision`): where the grammar left something open, everything known - the
   points of the rules, the shares and votes of the networks, what people mean by it (see below), the
   nearness in meaning, the verbs, a day, a question - gives each offered skill **and "none of these"** a
   score, and softmax turns the scores into likelihoods. From 0.5 the skill is carried out, from
   0.3 for the app as a whole it is asked between those that share it, below that the sentence is
   not for this app. A catalogue is taught from six sentences beyond the keywords per skill on
   average (`AssistantIndex.isTaught`); without them the steps above have the last word wherever they
   found a skill that is like nothing the network knows.
   - **It looks twice** (`weigh`). The first look goes by what the app was taught, and what it settles stays
     settled (`isSettled`): a skill it is sure of (0.9), one it finds likely where the rules are sure of the
     same, and what other apps are for (a taxi). Only what it leaves open is looked at again together with
     what people mean by such a sentence - with other weights, since that is worth a lot there and says
     nothing new where the app knows better. The second look is believed to 77 %, so that a guess becomes a
     question back - and to less than half where the app has no practice sentences and the network itself
     would as soon take it for nothing.
     Each kind of evidence therefore has three weights: `alone`, `taught` for the second look in an app
     with practice sentences, `untaught` for one without.
   - Of two requests in one sentence each half is judged by the app's own words alone (`isPart`): half a
     sentence sounds like a lot of things.
   - The rules keep the say over small talk, sums, a noun alone, corrections, refusals, two
     requests in one, and "put it down for Friday" without a place.
   - A writing skill the rules did not find gets a confidence below `AssistantPolicy.SURE`, so it
     is always confirmed; a destroying one without a verb for it is asked beside its list.
   - The networks learn the `outOfScopeExamples` as a class of their own; they are six, each with
     words left out while learning, and how many agree is evidence as well.
   - To the networks every first name is the same name (`AssistantNames`) and every number only its
     shape: which one it is says nothing about what is wanted. Names that are words as well ("Mark",
     "Will") stay words.
   - Where one word named a screen and nothing else speaks for it ("The meeting was dull"), the
     screen is offered, not opened. "Zeig mir **alle** Notizen" is the list, whatever is weighed.
   - A yes-or-no question ("Müssen die Blumen gegossen werden") is answered by the one thing of the
     module that reads, never by writing - unless it asks a favour ("Kannst du ..."). An order to read
     something out, or to delete, never ends in a skill that makes something.
   - What a person knows without the catalogue is evidence as well, and none of it is a word of a host:
     `AssistantAims` (see, make or take away - by the shape of the question or the first verb with its
     particle), `AssistantSubjects` (which part of the app is named, by the names of its screens),
     `AssistantSayings` (a part meant without its name: "be up at five" is an alarm, "turns forty" a
     birthday), `AssistantAgenda` (questions for what is on: "Am I free on Friday"), `AssistantChores`
     (work told as finished ticks something off).
   - A word nobody taught is read by the networks as one of its kind (`AssistantKinds`): quark like
     milk, a concert like an appointment.
   - `AssistantWithin` puts what an order at the end points at in its place: "Der Kaffee ist alle, setz
     den auf die Liste" is "setz Kaffee auf die Liste".
   - A "no" means the thing stays (`AssistantAims.isToStay`: "I need the timer, don't stop it"), and what
     is not to be forgotten is kept, never taken away ("Vergiss den Termin nicht"). Neither a refusal nor
     a question sets anything going, and that holds for `AssistantIndex.doing`: what writes, and what
     merely runs where its own sentences mostly want something done, like stopping a timer.
   - The weights are per **kind of evidence**, never per word or skill. After a change to the
     networks, the vectors or the points, fit them again:
     `ASSISTANT_FIT=1 ./gradlew :compose:testDebugUnitTest --tests '*AssistantDecisionFitTest' --rerun`,
     and carry the figures of `build/reports/assistant-decision-fit.md` over.

8. **Something is to go** (`AssistantTakingBack`): an order ("Wirf die Notiz weg", "Get rid of ..."),
   a thing not needed ("Morgen brauche ich keinen Wecker") or an event that will not be ("Der Termin
   fällt aus") takes the one action of the found module that is named after cancelling - else, where
   the module was named and no event is off, after stopping. What writes is always confirmed. No such order:
   a question, a duty ("Ich muss ... absagen"), what is told to somebody or to be written down.
   The other way round, an order to keep something ("..., merk dir das") never opens a screen.
9. **What the person taught** (`AssistantLessons`): the answer to a question of the assistant's own
   is remembered on the device. The same words again - whatever day they name - mean the same
   again; a sentence near them in meaning and with the same verbs follows only where the steps above
   left it open. A "Ja" to a reading that was not certain counts at once as well, a correction ("Nein,
   ich meinte ...") or a tap on another reading from the second time. "Nicht gemeint?" under an answer
   (`AssistantViewModel.onNotMeant`) offers `AssistantEngine.candidates` without the wrong one, and what
   is chosen counts at once. What only made sense behind the sentence before it teaches nothing
   (`AssistantDialogueTurn.alone`). No network is changed by it, writing stays confirmed, and clearing the
   history clears the lessons; the menu lists them and forgets single ones (`AssistantLessons.without`).

10. **Said another way** (`AssistantEngine.plainly`): where the steps above left it open, the same
   is read once more in plainer words, and what comes of it is confirmed before it writes:
   - `AssistantNeeds`: "Zahnpasta ist leer", "We're out of milk", "Kończy się mleko" is "Wir brauchen
     ...". What nobody buys (battery, time, help) is none.
     "The list" is the one of things to do where something to do goes on it (`isToDo`: "add buy stamps to my list").
   - `AssistantContents.beforeTold`: "Tell Mike I'm running ten minutes late" is "Tell Mike", and no
     timer. Somebody else told is always a message ("Gib Lena Bescheid"), oneself a reminder.
   - `AssistantRequests.orderBehindReason`: "Ich bin gleich im Kino, mach das Handy leise" is the order
     at its end - without the comma as well, which a recogniser leaves out.

## What people mean by it
How people put things - the turns of phrase, the half sentences, what is left out - no app writes down.
- `AssistantKnowledge` knows it: a transformer of eight layers, 384 wide, with weights of half a byte
  each and a table of 24,000 word pieces (`assistant-knowledge.bin`, 9.2 MB; the rarer pieces take theirs
  from `AssistantVectors`). It tells 80 kinds of wishes apart, by what they are about and what is to be
  done (`alarm.make`, `parcel.look`), and "nothing an assistant does" from all of them. Beside that it says
  which look at a thing is wanted - all, a day, the next, one of them, how many, the last, what is open,
  how it stands - and what a sentence is that wants nothing: thanks, praise, a complaint, a remark
  (`AssistantItself`). It writes nothing, learns nothing and asks nobody.
- **It did not begin at nothing.** Eight layers (1, 2, 4, 5, 7, 9, 10 and 12) of a network that had read a great deal in
  many languages learnt this on top. Networks of the same size and larger that had read nothing before
  stayed far behind, however long they learnt: on 600 sentences 478 kinds were right with 1 MB and 468
  with 5 MB, 519 with four such layers and 561 with these eight. It learnt in half bytes from the start; cut down to
  them afterwards, it lost five times as much.
- `AssistantAcquaintance` finds out which skill of an app is which of these: the network reads the title and
  the sentences of each skill, and what it takes them for is what the skill is for. A host declares
  nothing. A skill that is like none of them says nothing, and nothing is held against it.
- It is given what was understood last. "Längst gemacht" means nothing alone, and after a task that it is
  done (`AssistantContextResolver.known`); whether a sentence changes what was just asked for is known the
  same way (`isChange`). What was said before draws everything to itself, "und wer hat gewonnen?" as well: so
  a sentence is read by itself first, and a refusal or "das war's" is not asked about again. What has
  nothing to do with the topic is only as likely as it is without it (`AssistantAcquaintance.after`): no question
  is about a trip because it follows an alarm. Only where it is certain - by 0.7 likelier than nothing - does it
  overrule what the app's own words loosely say, and what they never heard anything like.
- It hears what a sentence is about better than whether it says no: "don't delete anything" sounds like
  deleting, "leave it on" like stopping. So nothing goes that is said to stay (`AssistantAims.isToStay`, `isHeld`),
  and nothing is written or sent that is not to be (`isUnwanted`). **Any other "no" is no refusal**: "da bin ich
  gar nicht in der Stadt" is why an appointment goes, "sag ihr, ich komme nicht" is what she is to be told. When
  every "no" counted as one, ten of 180 unread talks were lost.
- Everything is deleted only with a word for it or a strong hint ("weg damit"), and what begins or ends something
  is asked about unless the sentence says so.
- A name with nothing around it is for the host first (`AssistantHost.answerUnmatched`), whatever was spoken of.
- What it says is evidence among the rest (`KNOWN`, `NONE_KNOWN`), and what writes is confirmed as always.
- **Where it is certain it has the last word** (`AssistantEngine.certainly`): 0.5 likelier than nothing in place of
  a question, 0.7 in place of something else - and 0.1 where the app itself holds the same for likely (0.35). The rules end where they never heard the like - at a word misspelt,
  at "120 x 25" in a note, which is no sum, at "ich will nichts mehr hören", which refuses nothing. It says which
  kind of wish that is, and the app which of its skills for it. It is not asked where an order that writes was found
  by its own words ("schreib auf, dass Anna kommt"), where
  the app itself never thought of it, or where what it would write down is all but as likely (1.2) to be another of the skills in question,
  or where a name of another one, longer than a word, stands in the sentence: that is asked. Something is deleted on its word only from 0.8 on, and is asked about like
  everything that is deleted. Where the app is as sure that it is nothing
  of its own as the network is of something ("wann kommt die nächste Bahn"), the nearest skill is only offered.
- **Where it is certain that nothing is wanted, nothing is done** (0.6, against a word that orders something 0.7,
  against the app's own words 0.9): "meine
  Schwester hat hundert ungelesene Nachrichten" opens none. Only skills it knows well are held back by that.
- **Its certainty stands above single words**: from 0.8 on a "no" in front of a name refuses nothing ("ruf Paul an, nicht
  den aus dem Büro"), from 0.55 on "nach dem Essen" tells of no habit - unless the skill starts something this moment.
- **Looks are akin** (`AssistantAcquaintance.SEVERAL`): all, those of a day, how many and those still open are at several
  things, the others at one. Where an app has no look that is wanted, one of the same kind comes before the others.
- **A look is given and not asked about** where all that is in question are looks at the one kind of thing it hears:
  nothing happens by a look, and the others are offered beside it.
- "Nimm es wieder runter" is said of the one thing just put on the list (`AssistantTakingBack.takesOff`), so
  the list is only offered to be emptied. "Da bin ich gar nicht da" behind what was just put down is why it
  goes, and is asked about even where the network is not sure of it.
- **How it was made**, once and offline: a teacher (`paraphrase-multilingual-mpnet-base-v2`, Apache 2.0)
  learnt from sentences in four languages, written for this and labelled; the network that ships (eight
  layers of `paraphrase-multilingual-MiniLM-L12-v2`, Apache 2.0) learnt from the same sentences and from
  what the teacher says to many more, among them 100,000 sentences of Tatoeba.
  No sentence of the corpus
  and none anybody typed is among them. Licences: `assistant-knowledge.LICENSE`. Another network has to
  be measured with `AssistantDecision`, whose weights are for how sure this one is.

## What somebody usually asks
- `AssistantHabits`: what began a conversation on three days or more around this time of day - on this
  day of the week, or on most of them - stands on the welcome pane to be asked again. Only what was
  typed or spoken counts, and only its words: it is never read as a skill, and it is asked like any
  sentence when it is tapped. Asked today already, or not for three weeks, it is not offered.
- It is told anew from the history each time (`AssistantHistoryStore.begun`). Nothing is stored for it,
  so clearing the history clears it.

## What a phone knows by itself
- `AssistantFacts`: the time (also in large cities), the date, the days until a day, the week.
  Every word of the question has to be known for it: one too many, and the sentence is read like any
  other. A skill of the app whose keywords ask for the same thing goes first, and so does a lesson.
- `AssistantAlmanac`: what else a calendar and a clock can be asked - the week a holiday is in and the
  days a week has, how long ago or how far apart two days are, the day in so many weeks, how long a
  month is, leap years, the time in an hour and a half, how long until or from one time to another, an
  age, when the clocks change, when a film is over. Each day, week, month, time and length that is
  named takes the place of its words. Every word that is left has a role - it counts, it asks for a
  date, it means since - and what the roles ask for together is written once for all languages. A new
  way to ask is a word in a list (`AssistantAlmanacWords`), hardly ever a line of code.
- One word that nobody knows is let through there, as long as the app has no use for it either and the
  sentence is plainly a question: "Wie viele Stunden Schlaf sind das von 23 bis 7 Uhr?". What the app
  has a use for are the words of its keywords, titles and practice sentences. Whoever speaks of their
  own days or hours means those the app knows about: "Wie viele Stunden habe ich ..." is left to it.
- `AssistantSums`: sums and the ways people come by one - "49 Euro plus 19 Prozent", "half of 46", "20
  von 80 in Prozent", "120 Euro durch vier Leute". A discount is taken off and a tip put on top without
  anybody saying so, money keeps its currency, and what is shared out has to be plainly shared.
- `AssistantMeasures`: one measure in another. Only what is the same everywhere and every day - no
  money, no months, no cups of flour. A new measure is one line for each language: how it is written
  behind a number, then whatever else it is known by.
- `AssistantChance`: a coin, dice, any number between two others, one of several things. It says only
  what is thrown; how it falls is up to `AssistantFactReply`, whose chip throws again.
- `AssistantBigNumbers` reads numbers of any size in words, `AssistantNamedDays` the holidays that
  move and those that do not; `AssistantFactReply` words the answer as a card. Weeks, hours and years
  are written by Android for every language; days are the app's own words.

## What is said about the assistant
- `AssistantItself`: "Was kannst du?", "Hörst du mit?", "Vergiss alles", "Falsch!". It comes right
  behind the facts and before the app's own, so a sentence has to be such a phrase from its first word
  to its last: "Kannst du mir helfen, die Koffer zu packen?" is read like any other. Two of them in one
  sentence get two answers. A phrase an app may mean something of its own by (`?hilfe`, `?verlauf`)
  counts only where no capability has that keyword.
- The phrases stand in `assistant-itself-<language>.txt`, one a line, topics in the order they are
  tried; `AssistantItself` says how they are written. A new one goes into all four files, and
  `AssistantItselfTest` keeps what is said to the app from being taken for it.
- `AssistantItselfReply` words the answers. They promise only what is true of every app: what is
  spoken is recognised by the device's own speech recognition, which may use the network.

## What is said to the assistant as to a person
- The same phrases, in `assistant-social-<language>.txt` (German so far): thanks, praise, insults,
  curses, apologies, moods, good wishes, jokes, a greeting. Only one of them is answered (`WEIGHT`),
  before the facts.
- **The app's own words are in it.** "Danke für die Erinnerung" is a thank-you and once made a
  reminder. "Danke, erinnere mich an ..." is for the app: what stands behind a comma or an exclamation
  is *open*, and then the app is asked first. Only where it is not sure, and nothing was asked for in
  the open words, is the rest answered (`inPassing`).
- What the app itself wrote down is the app's (`AssistantIndex.isItsOwn`): "Urlaub" is no cheer where
  there is one to apply for. A noun or an adjective that is a phrase by itself gets a `?`, and then the
  app is asked first as well. A day alone is a day while something is spoken of, not "Morgen!".
- A slip is only looked for where the word is none (`AssistantVectors.isWord`): "weitergeben" is not
  "weiterleben".
- `NEED`, somebody who does not want to live any more, comes before everything else, in any part of a
  sentence of any length, even as the answer to a question for a text. The card of `AssistantHelpline`
  goes by the time zone of the phone, not by its language, and guesses no number.
- **What is said beside a request is no part of it** (`AssistantManners`): "Du Trottel, stell den Wecker", "setz
  Brot auf die Liste danke dir", "wo zum Kuckuck sind meine Notizen". It is cut before anything reads the
  sentence, or the list had "Brot danke dir" on it. The same phrases are looked for at the beginning and at the
  end, with a comma or without; swearing (`[SWORN]`, `[SWORNAT]`) wherever it stands. What somebody else is to
  be told keeps it, and so does what stands behind a colon or in quotation marks, or is dictated.
- `AssistantSocialReply` words the answers: a sentence or two, never offended, and no second question
  while one is open. An insult right after an answer asks what was meant and teaches nothing.
- Measure what a new phrase takes from the apps before it is kept; `AssistantSocialTalkTest` holds both
  sides.

## Taken back in the same breath
- `AssistantPoliteness.without` comes first: "Wärst du so nett und schreibst das auf" is "schreib das auf",
  "do me a favour and ..." the order alone. None of these words is for anything in an app. What is to be said to
  somebody else keeps them, and so does a Polish or Czech "byłbyś tak miły i zapisał", whose order looks like
  something done.
- `AssistantSelfCorrection.settled` runs before anything else reads the sentence: "Dienstag, nein,
  Mittwoch" is Wednesday, "Milch, ich meine Hafermilch" oat milk, an "äh" is gone. Only a value by one
  of its kind or the thing just named; a "nein" that finds neither stays. "Äpfel nein Birnen" needs no
  comma. The host's flow gets the settled sentence.

## While somebody types
- `AssistantCompletion`: what was asked before, then what the app calls its skills, then the sentences
  they give as examples. Every word typed has to begin a word of what is offered; the last one may only
  have been begun. Off the main thread, once a letter has stood for a moment.
- With a question for one of many answers open, the answers that fit are offered instead.

## In the middle of an operation
- `AssistantLine.read` works out off the main thread everything one line can mean while an operation
  runs; the view model only picks. With a question for a **text** open, any words are the answer.
- `AssistantFlowReading`: every value in a line goes to the question it belongs to - the open one, then
  those still to come, then those answered before. So "morgen um neun, Zahnarzt" answers three, and
  "um zehn", "eine Stunde später", "nicht um neun, sondern um zehn", "verschieb es auf Montag" change
  the summary. It asks the host's own `parse` and `prefill`; nothing is sent by any of it.
  - A **text** is only replaced where that is said outright ("nein, Friseur", "nenn es ..."), and never
    by a day or a time: "nein, übermorgen" is a day.
  - A value among other words changes nothing: "um zehn kommt Lena".
- `AssistantLine.Aside`: what the telephone or the assistant itself can tell ("Welcher Tag ist heute?",
  "Hörst du mich ab?", "Hilfe") is told at once, and the question comes again. A question about the
  calendar is one even where its words name a day; everything else only where it answers nothing.
  A thank-you, a curse or "Bist du noch da?" is answered the same way; "Halt den Mund" and "Tschüss"
  end the operation.
- `AssistantReferences.agrees` / `refuses` know yes and no in any words and as a thumb, but only for an
  open question. The public `cancels` stays narrow: "stopp" is also said to a timer.
- `AssistantLine.Place`: something else asked for meanwhile. What only shows is done at once and the
  question comes again; what writes waits until the operation is finished; "vergiss es, zeig mir ..."
  ends it; "nein, als Erinnerung" starts the other operation with the values given so far.

## Once it is done
- `AssistantReferences.undoes` ("mach das rückgängig", "take that back") is about what was carried out
  last, whenever that was, and said once more about the one before. `regrets` ("ach nee, doch nicht",
  "lösch das wieder") is so only right under the answer. "Kann ich das rückgängig machen?" is a question.
- What takes it back is the host's (`AssistantJobResult.undo`). Where it brings none, the answer says so.
  While an operation is open nothing is done yet: there the last answer goes, or the operation.

## Dates and times
- `AssistantNumbers` reads one to ninety-nine in words, in the four languages; lengths
  (`AssistantDurations`) and times take them wherever they take digits.
- `AssistantWordedDays` writes described days out as dates: "der letzte Freitag im Monat", "Freitag in
  zwei Wochen", "in zwei Wochen am Montag", "am ersten April", "on the 15th", "Ende des Monats", "the
  day after tomorrow", "am zwölften Fünften", "4/22".
- `AssistantNamedDays` knows the days that are called by a name, the ones that move with Easter or are
  counted back from Advent included. One with a weekday in it ("Karsamstag", "Black Friday") has to be
  listed there: left out it is read as the coming weekday, which is worse than no day at all.
- `AssistantShortDays`: "Fr 14 Uhr", "sat 10am", "w pt o 15", "Mo-Fr". Nearly every short name is a word
  of its own in one of the four languages ("do", "so", "tue", "sat", "mi"), so what stands around it
  decides: a time behind it, a word days are said with in front of it, or another short name beside it.
- `AssistantDayTypos`: one slip in the name of a day ("Donerstag", "tomorow"), never another letter in the
  place of one - "borgen" is no "morgen".
- `AssistantRepeats` reads how often something comes back ("jeden Montag", "alle zwei Wochen", "am 1. und
  15. jedes Monats", "on weekdays") into the rule calendars use (RFC 5545), gives the first day and the
  sentence without those words. `Reading` goes over one phrase from left to right, `Around` looks for
  the rest anywhere in the sentence: until when, for how long, from when on, which days not. What a
  rule cannot say ("dreimal täglich", "jeden zweiten Werktag") gives none, and an exception that is
  not understood stays in the text. A flow keeps it in a slot it never asks for; `AssistantFlow.stepFor`
  is the question for a value that was given without being asked, so that it can be changed. Changed
  alone, the day and the repetition would contradict each other: `AssistantFlowRepeating` moves the other
  one along, and asks where it cannot tell ("montags und mittwochs", put onto a Friday).
- `AssistantWhen` answers the other way round: whether some words say when **and nothing else**.
- `AssistantPeriods.fold` is the one spelling dates are read in: accents dropped, "heute Morgen"
  read as the morning, "8.10 Uhr" as a time. Months and Slavic weekdays are listed in their forms;
  a beginning alone is no match ("3 Mails"). A week named beside a weekday decides which one.
- `AssistantTimes.times`: a span first ("von neun bis elf", "from two to four pm"), then what is
  marked as a time ("um 9", "halb acht", "fünf nach halb acht", "ten to six", "3 pm"), and only
  without any of it a bare number that belongs to no date and counts nothing: "morgen 8 Zahnarzt" is a
  time, "3 Pakete" are three. An hour from one to five that
  is said and not written ("um drei") is the afternoon, unless the sentence is about the morning, the
  night or getting up; "von neun bis drei" ends in the afternoon. "Mittags" is twelve.
- Words that stand before an amount as well as before an hour ("ab", "bis", "nach", "by", "na", "do")
  mark a time only where nothing is counted behind it: "nach drei bin ich da" and "nach drei Runden".
- `AssistantDurations` reads a length as a quality too: "dreistündige Sitzung", "a 90-minute lesson".

## Context
- `AssistantContext` keeps one turn: follow-ups ("und danach?", "den zweiten") refer to the last
  answer; a word with a subject of its own starts a new question.
- `AssistantMentions` writes out what a sentence leaves out because it was said a moment ago, and
  the full sentence runs through all the steps above. Only the last request is looked at:
  - "lösch **sie**", "schick **ihr** ...", "wirf **die** weg": the thing or the person it was about. An
    "es" that stands for nothing ("wie spät ist es") and a polite "Sie" point at nothing.
  - "und Butter", "nein, Lisa": the last request with another thing or person.
  - "lieber halb acht", "make it eight", "mach morgen draus", "am Samstag aber erst um neun", "und
    letzten?", "verschieb das auf elf": the last request with another value.
  - "zehn Minuten früher", "add another five": the last request with its value moved by as much.
  - "nicht Fritz, Franz": the last request with the right one in place of the wrong one (`replaced`). A value
    that is refused is never the new one: "lieber um zehn, nicht um neun" (`newest`).
  - "zwei Liter": how much of what was just written down. "Doch lieber wieder hell": the other way round.
  - "Hab ich ungelesene Nachrichten" - "lies **sie** vor": the unread ones, and not all there are.
  - "stopp", "lies nochmal vor": an order alone is for what was said last. "Was steht da jetzt drauf"
    is the list it went to, "eine Stunde vorher" is before what was put down.
  - One more of the same stays in the list it was for, whatever the new word would be by itself.
  - Kept only where it leads to what the talk is about; a sentence clear by itself stays what it is
    ("mach es dunkel"). What cannot be deleted there deletes nothing elsewhere, and what empties a whole list
    needs a verb for that: "nimm es wieder runter" is said of the flour. A refusal ("ach nee, lass gut sein")
    is never the next thing for the list. The host gets the full request, and what writes and was not named by
    the sentence itself is confirmed.
- Of several readings, the one that belongs to what the talk is about is taken ("Öffne den
  Kalender" - "trag morgen Zahnarzt ein").
- Flows (`AssistantFlow`) collect slots; `prefill` takes what the first sentence already said.
- `AssistantContents.text` reads the free text for it: the request is taken off the front and the
  end, with the day and the time unless `keepsDates`; no content is `null`, never a guess. What is
  told to somebody is written the way they would read it: "Schreib Lisa, dass ich später komme" is
  "Ich komme später" (`AssistantClause`).
- Most entries are not asked for at all: "Elternabend Dienstag um sieben", "On Saturday we've got the
  school fair". Where a sentence says when and asks nothing, `AssistantAnnounced` takes off what only
  says **that** something is on, and what is left is what it is about. A question has none.
- `AssistantNeeds` reads what has run out ("wir brauchen noch ..."), `AssistantWithin` what an order at the
  end of a sentence is about ("..., leg die Reise mal an", "..., das dürfen wir nicht vergessen").

## Speed
- A sentence is held against several thousand keywords, made of a few hundred words. What hangs on
  a word alone - its stem, its concepts, its plain spelling - is worked out once (`AssistantMemo`),
  and so is which word of the sentence a keyword word answered to (`AssistantWords.found`).
- The words of a keyword are taken apart once per skill (`AssistantSkillEntry.wordings`).
- A memo only ever holds what follows from its key. Anything that depends on the day, the index or
  the conversation has that in its key or is not kept.
- `AssistantLearned` keeps the networks, the meaning of each skill and what it is for in the app's cache,
  filed under a fingerprint of the catalogue's sentences and the app's build: learnt once, then read.
- `AssistantKnowledge` keeps what it said to the last sentences: one turn asks about the same words often.

## Dictation
- `AssistantDictation` (pure text) joins the utterances; `AssistantSpeech` opens the recogniser
  again after each pause. A tick puts the text into the field, the arrow sends it, the cross drops
  it; it ends by itself only after two silent rounds, and then never sends.

## Tests
- Every wording that went wrong gets a JVM test in `compose/src/test`.
- `AssistantFixture` is the test host's catalogue; extend it rather than building ad-hoc ones.
- The corpus (`compose/src/test/.../corpus`) measures how much natural speech the core understands
  against a neutral catalogue in four languages; `corpus-floor.properties` keeps every figure from
  dropping. Skill `improve-matching` is the way to raise it. Conversations are in
  `CorpusDialogues`: the last sentence has to reach the skill **and** carry what it is about.