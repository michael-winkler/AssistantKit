---
name: assistantkit
description: >-
  Integrate AssistantKit (an offline assistant screen for Jetpack Compose) into an Android app and
  teach it the app's abilities: dependency, catalogue of skills, strings in every language, the
  host, the screen, multi-step flows and the tests that keep matching right. Use when the user
  asks to "add AssistantKit", "add an assistant to the app", "add a skill/action/flow to the
  assistant", "the assistant does not understand X", or "den Assistenten einbauen".
---

# AssistantKit in your app

AssistantKit brings the assistant screen, the conversation and the matching - all on the device,
with no server and nothing to download. Your app brings **what it can do**: a catalogue of skills, the jobs
behind them and its navigation. Everything below happens in the app; the library is used as it is.

Docs: https://github.com/michael-winkler/AssistantKit (README and `compose/README.md`).
The `:app` module there is a complete host to copy from (`SampleAssistantHost.kt`, `SampleFlows.kt`).

## 1. Wire it up (once)

1. JitPack in `settings.gradle.kts` (`maven { url = uri("https://jitpack.io") }`) and
   `implementation("com.github.michael-winkler:AssistantKit:<latest>")`. Min SDK 29, Compose
   with Material3.
2. A host object implementing `AssistantHost`:
   - `catalog` - the skills of your catalogue (`assistantCatalog { feature(...) { action(...) } }`),
   - `buildIndex(resources) = AssistantIndexBuilder.build(resources, commands)`,
   - `runJob(job, query)` - answers a `Run` skill with an `AssistantJobResult` (text, optional
     `route` for "Open", optional detail rows),
   - `flowFor(job)` - the `AssistantFlow` of a `Flow` skill.
3. `Assistant.install(host)` in `Application.onCreate()`.
4. `AssistantScreen(onBack, onOpenRoute = { navigate(it as Route) })` inside the app's own
   `MaterialTheme` (or `AssistantTheme`), reachable from a button of the app.
5. `style = AssistantStyle(buttonHeight = ..., columnWidth = ...)` with the app's measures.

## 2. Add a skill

For each thing a person may ask:

1. **Decide the kind.** `feature(...)` opens a screen. `action(...)` with
   `AssistantExecution.Run(job)` answers at once (reads); `Run(job, confirms = true)` writes after
   a question; `destroys = true` removes something and is always asked about;
   `AssistantExecution.Flow(job) { MyFlow() }` asks for missing values first.
2. **Strings in every language the app ships** (the library speaks German, English, Polish and
   Czech and follows the app's language): title, description, keywords, optionally an example.
3. **Keywords are nouns and short phrases**, lowercase, comma-separated, umlauts may be written
   `ae/oe/ue`: `"orders,order,my orders,order list"`. Do **not** list verbs - name the word groups
   instead: `verbs = setOf(AssistantWordGroup.CREATE)` (also `SHOW`, `OPEN`, `SEARCH`, `CANCEL`,
   `CHANGE`, `START`, `STOP`, `REPORT`, ...). The library knows their words in four languages,
   their inflections, typos and synonyms, and combines them with the subject.
4. **Say what a sentence implies.** `impliedBy = setOf(AssistantSemanticCategory.DATE)` - a day
   beside the bare subject ("orders tomorrow") means this action. `NUMBER` - a reference of five
   digits and more ("order 2027003") is the lookup of that one item.
5. **The job**: a constant handled in `runJob`, or the flow's `submit`.
6. `isStarter = true` puts it into the suggestions on the welcome pane.
7. **Teach it how people ask - this is what helps most.** `trainingRes = R.string.order_lookup_training`
   with sentences separated by `|` ("Wo steht mein Auftrag|Ist das Paket für Kunz schon raus?").
   Write **ten to fifteen for every skill, screens included, in every language**; with fewer than six
   on average the networks stay out of the decision. Of 240 sentences nobody had written down, the
   demo app understands 53 % without them, 68 % with seven for each skill and 78 % with fourteen.
   They have to differ from each other as people do: a plain order, a question, a polite one, one
   that only says why ("sonst vergesse ich das wieder"), one without a verb, one with a day, a name
   or a number. The same sentence with another word in it teaches nothing. Two skills that are easily
   confused need sentences that keep them apart. Translate none of them: write each language anew.

## 3. Write a flow (when the skill needs values)

`prepare()` (intro and first step) · `prefill(text)` - take what the first sentence already says
with `AssistantDates`, `AssistantTimes`, `AssistantDurations` · `parse(step, input)` (one value or
`null` to ask again) · `next(values)` · `summary(values)` (rows with their `slot`, each editable) ·
`submit(values)` (the write; return a `route` to offer "Open" and an `undo` that takes it back - then
"undo that" works, and a button does). Slot kinds: `DATE`, `TIME`, `CHOICE`, `TEXT`, `NUMBER`.

## 4. Prove it understands (JVM test, no device)

Build the index from the app's strings and check the sentences people really say:

```kotlin
private val index = AssistantIndexBuilder.build(
    string = { id -> context.getString(id) },   // Robolectric context, or a strings.xml reader
    language = "de",
    commands = MyAssistantHost.commands
)

private fun understood(sentence: String) =
    (AssistantEngine.understand(sentence, index) as? AssistantUnderstanding.Act)?.skill?.id

@Test
fun `people reach the orders`() {
    assertEquals("order_lookup", understood("Wo ist mein Auftrag 2027003"))
    assertEquals("orders_due", understood("Welche Aufträge stehen heute an"))
    assertNotEquals("order_cancel", understood("Storniere den Auftrag nicht"))
}
```

- Several wordings per skill and language: questions, commands, a typo, a sentence with a date.
- One close neighbour each that must **not** reach the skill, and every writing skill with a
  negated sentence ("don't delete ...").
- A sentence that misses: `println(AssistantDiagnostics.trace(sentence, index))` shows the words,
  the scores and the decision. Fix it with a keyword (a noun the app uses), a `verbs` group,
  `impliedBy` or a few practice sentences of that kind - never by copying the sentence into the
  keywords. What the test asks must not stand in `trainingRes`, or it only measures memory.

## Checklist

- [ ] Host installed in `Application.onCreate()`, screen reachable, routes handed to navigation.
- [ ] Every skill: strings in every app language, nouns as keywords, `verbs` named, ten to fifteen
      practice sentences (`trainingRes`) per language.
- [ ] Writing skills `confirms`, removing skills `destroys`; nothing writes on a guess.
- [ ] A JVM test per skill with real sentences, a neighbour and a negation.
- [ ] Light and dark checked on a device, a sentence typed and spoken.