# AssistantKit Compose

An offline assistant screen for **Jetpack Compose**: conversation, intent matching, multi-step
flows, speech input and history. The library brings the frame and the logic; your app brings what
it can do through one interface, `AssistantHost`.

---

## 📸 Screenshots

<p align="center">
  <img src="../images/screenshot_welcome.png" height="500px"> &nbsp;&nbsp;
  <img src="../images/screenshot_summary.png" height="500px"> &nbsp;&nbsp;
  <img src="../images/screenshot_dark.png" height="500px">
</p>

---

## Installation (JitPack)

### 1) Add JitPack repository

In your **root** `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

### 2) Add the dependency

Replace `LATEST_VERSION`
with [![](https://jitpack.io/v/michael-winkler/AssistantKit.svg)](https://jitpack.io/#michael-winkler/AssistantKit)

```kotlin
dependencies {
    implementation("com.github.michael-winkler:AssistantKit:LATEST_VERSION")
}
```

---

## Requirements

- **Min SDK:** 29
- **Kotlin:** 2.x with the Compose compiler plugin
- **Jetpack Compose:** 1.13+, **Material3:** 1.5+ (expressive theme)
- **Permissions:** `RECORD_AUDIO` is declared by the library and only asked for when the
  microphone is tapped. Refusing it removes the microphone, nothing else.
- **Localization:** German (default), English, Polish and Czech. Your skill texts should exist
  in the same languages.

---

## How it fits together

```
Your app                                   AssistantKit
─────────────────────────────              ──────────────────────────────────
Application.onCreate()                     Assistant.install(host)
  └─ AssistantHost ───────────────────────▶ catalog, index, jobs, flows, style
       ├─ catalog   (skills: open/run/flow)
       ├─ buildIndex(resources)            AssistantScreen(onBack, onOpenRoute)
       ├─ runJob(job, query)                 ├─ matching   (on device)
       ├─ flowFor(job)                       ├─ conversation, history, speech
       └─ style     (your design measures)   └─ hands routes back to your navigation
```

The library never looks inside a route or a module key: it hands them back to you untouched.

---

## Minimal Setup

### 1) Describe your skills

Every skill has a title, a description and a comma-separated list of keywords as string
resources. Write keywords in lowercase; umlauts may be spelled out (`ae`, `oe`, `ue`).

```xml
<string name="notes">Notes</string>
<string name="notes_desc">Shows all your notes.</string>
<string name="notes_keys">notes,note,notebook,my notes</string>
<string name="note_count_title">Count notes</string>
<string name="note_count_desc">Tells you how many notes you have.</string>
<string name="note_count_keys">how many notes,number of notes,count notes</string>
```

```kotlin
enum class Job { NOTE_COUNT, NOTE_CREATE }

val commands = assistantCatalog<Route, Nothing> {
    feature(
        id = "notes",
        titleRes = R.string.notes,
        descriptionRes = R.string.notes_desc,
        keywordsRes = R.string.notes_keys,
        icon = AssistantIcon("NOTES", Icons.AutoMirrored.Outlined.StickyNote2),
        route = Route.Notes,
        requiresBackend = false
    ) {
        // Runs straight away.
        action(
            id = "note_count",
            titleRes = R.string.note_count_title,
            descriptionRes = R.string.note_count_desc,
            keywordsRes = R.string.note_count_keys,
            execution = AssistantExecution.Run(Job.NOTE_COUNT),
            isStarter = true
        )
        // Asks for what is missing, then runs.
        action(
            id = "note_create",
            /* ... */
            execution = AssistantExecution.Flow(Job.NOTE_CREATE) { NoteCreateFlow() },
            verbs = setOf(AssistantWordGroup.CREATE)
        )
    }
}
```

- `feature(...)` is a screen of your app and answers to "open …".
- `action(...)` with `Run(job, confirms = true)` asks before it writes; `destroys = true` is
  always asked about.
- `isStarter = true` puts a skill into the suggestions of the welcome pane.
- `verbs` names the word groups an action answers to beside its subject (`CREATE`, `SHOW`,
  `CANCEL`, `SEARCH`, `CHANGE`, ...); the library knows their words in de/en/pl/cs. A search action with
  `SEARCH` also answers "Where is my note about ...".
- `impliedBy = setOf(AssistantSemanticCategory.DATE)` says a day beside the bare subject means this
  action; a day with a verb of creating and no subject is asked back among these actions.
  `NUMBER` marks the lookup of one item by a reference of five digits and more.
- `trainingRes` (on `feature` and `action`) names a string of more sentences people say for the
  skill, separated by `|`. **They help more than anything else you can write**: of 240 sentences
  nobody had written down, the sample app understands 53 % without them, 68 % with seven for each
  skill and 78 % with fourteen. Give ten to fifteen for every skill, screens included, in every
  language the app ships, as different from each other as people are - an order, a question, one that
  only says why, one without a verb.

### 2) Implement the host

```kotlin
object MyAssistantHost : AssistantHost {

    override val catalog = object : AssistantCatalogSource {
        override val skills = commands.map { it.skill }
        override val starters = skills.filter { it.isStarter }
        override fun byId(id: String) = skills.firstOrNull { it.id == id }
        override fun byJob(job: String) = skills.firstOrNull { it.job == job }
        override fun byModule(module: Any) = skills.filter { it.module == module }
    }

    override fun buildIndex(resources: Resources) =
        AssistantIndexBuilder.build(resources = resources, commands = commands)

    override suspend fun runJob(job: String, query: String) = when (job) {
        Job.NOTE_COUNT.name -> AssistantJobResult(
            success = true,
            text = UiText.DynamicString("You have ${repository.count()} notes."),
            route = Route.Notes          // offers "Open" afterwards
        )
        else -> AssistantJobResult(false, UiText.DynamicString("Not available."))
    }

    override fun flowFor(job: String) =
        commands.firstOrNull { it.skill.job == job }?.createFlow?.invoke()
}
```

Optional hooks with sensible defaults:

| Member | Purpose |
|---|---|
| `style` | Button height, column width, column gap and brand tones (`AssistantStyle`). |
| `icons` | Every icon the history may need to restore. Defaults to the catalog's icons. |
| `appIconRes` | Your mark, shown for a moment when the assistant opens. Defaults to the launcher icon. |
| `userFirstName()` | Greets by name. |
| `confirmationFor(job)` | A specific question before a confirmed job ("Start or stop?"). |
| `isRestricted()` | A demo state: skills with `requiresBackend` are hidden. |
| `isModuleReleased(module)` / `isSkillAvailable(skill)` | Hide skills the signed-in person may not use. |
| `locationOf(skill)` | "Where do I find this?" — the path in your own menus. |
| `clock` | The clock "today" and "now" are counted by. Defaults to the device's zone; a host whose data lives in one zone sets it, e.g. `Clock.system(ZoneId.of("Europe/Berlin"))`. |
| `answerUnmatched(query)` | Your own answer to a sentence no skill was reached with — a bare article name in a warehouse, say. Return `null` when the lookup found nothing, so a foreign question is still declined. |
| `preview(skill)` | The first rows of a screen, shown under the offer to open it ("My notes" answers with the first notes, each one tappable). Loaded after the offer stands, so a slow backend delays nothing; `null` for none. |

A job's `AssistantDetail` is shown in the answer itself: its first three rows stand on a card in
the bubble, each one opening its `route`, and "Show all" opens the whole of it in a sheet. A row
with a `link` instead of a route hands it to the system — `tel:` to the dialler, `mailto:` to the
mail app, `geo:` to the map.

### 3) Register it and show the screen

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Assistant.install(MyAssistantHost)
    }
}

@Composable
fun AssistantRoute(onBack: () -> Unit, navigate: (Route) -> Unit) {
    MyAppTheme {                       // your MaterialTheme - the assistant takes its colors
        AssistantScreen(
            onBack = onBack,
            onOpenRoute = { route -> navigate(route as Route) }
        )
    }
}
```

A host with a help catalogue of its own passes `onOpenHelpCatalog` and lists a skill with the id
`ID_HELP_CATALOG`; without them the assistant offers no "Alle Hilfethemen" (the same for a contact
skill with `ID_CONTACT`).

Without a theme of your own, wrap it in `AssistantTheme { ... }` - the library's fallback theme.

---

## Multi-step flows

A flow asks for one value at a time, shows a summary and only then submits.

```kotlin
class ReminderCreateFlow : AssistantFlow {
    override val job = Job.REMINDER_CREATE.name
    override val stepCount = 3

    override suspend fun prepare() = AssistantFlowStart.Ready(
        intro = UiText.DynamicString("Sure, let's create a reminder."),
        step = step("date")
    )

    // "Remind me tomorrow at 9 to call mom" fills all three before the first question.
    override fun prefill(text: String) = buildMap {
        AssistantDates.day(text)?.let { put("date", it.toString()) }
        AssistantTimes.times(text).firstOrNull()?.let { put("time", it) }
        // The free text without the words that only ask for it: "Call mom".
        AssistantContents.text(text)?.let { put("text", it) }
    }

    override fun parse(step: AssistantStep, input: String) = when (step.slot) {
        "date" -> AssistantDates.day(input)?.toString()
        "time" -> AssistantTimes.time(input)
        else -> input.trim().ifBlank { null }
    }

    override fun next(values: Map<String, String>) =
        listOf("date", "time", "text").firstOrNull { it !in values }?.let(::step)

    override fun summary(values: Map<String, String>) = values.map { (slot, value) ->
        AssistantSummaryRow(UiText.DynamicString(slot), UiText.DynamicString(value), slot)
    }

    override suspend fun submit(values: Map<String, String>): AssistantJobResult { /* save */ }

    private fun step(slot: String) = when (slot) {
        "date" -> AssistantStep(slot, UiText.DynamicString("On which day?"), AssistantSlotKind.DATE)
        "time" -> AssistantStep(slot, UiText.DynamicString("At what time?"), AssistantSlotKind.TIME)
        else -> AssistantStep(slot, UiText.DynamicString("What about?"), AssistantSlotKind.TEXT)
    }
}
```

Slot kinds: `DATE` and `TIME` (with pickers), `CHOICE` (chips, optionally `searchable` in a
sheet), `TEXT` and `NUMBER`. Every row of the summary can be edited before saving.

**Taking it back.** Bring an `undo` with the result - of a flow or of a job that writes - and the
answer offers it: as a button, for "undo that" at any time, and for "actually, never mind" right after.

```kotlin
override suspend fun submit(values: Map<String, String>): AssistantJobResult {
    val id = repository.add(values)
    return AssistantJobResult(
        success = true,
        text = UiText.DynamicString("Reminder saved."),
        route = Route.Reminders,
        undo = {
            repository.remove(id)
            AssistantJobResult(success = true, text = UiText.DynamicString("The reminder is gone again."))
        }
    )
}
```

Without one the assistant says that it cannot take it back, and offers to open the entry.

**What comes back.** "Every other Monday at eight" names a day as well, and a flow that only asks
`AssistantDates` writes down one Monday. `AssistantRepeats` reads how often:

```kotlin
val repeat = AssistantRepeats.of(text)               // repeat?.rule == "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO"
val day = AssistantRepeats.first(text)               // the first of them
val rest = AssistantRepeats.without(text)            // what is left for the time and the text
```

Where it ends ("until Friday", "for two weeks") and which days are left out ("except Sundays") is part of
the rule. For something that comes once, `AssistantDates.day(text, ahead = true)` reads "on January 5th",
said in December, as the coming one.

Put what was said (`repeat.said`) into a slot of its own and a row into the summary. The flow need not
ask for it - `next` never returns that step - but it can be changed there once `stepFor(slot, values)`
returns the step for it, a `CHOICE`. With the words as its value the day and the repetition stay
together: "no, on Tuesday" makes "every Monday" every Tuesday. Make the step `optional` and "just once"
takes the repetition away - the value is empty then.

---

## Match your design

```kotlin
override val style = AssistantStyle(
    buttonHeight = 56.dp,     // your buttons
    columnWidth = 600.dp,     // one column of your pages on a tablet
    brandLight = Color(0xFF6C8CFF),
    brandPale = Color(0xFFB7C6FF)
)
```

Colors are read from your `MaterialTheme.colorScheme`: `background` for the page, `surface` for
cards, bubbles and the input bar, `surfaceVariant` for fields and round buttons, `primary` for the
accent. Keep these three surfaces apart and the assistant looks like one more screen of your app.

---

## What is kept on the device

Every conversation, and what the assistant learnt from the person's choices, is kept in a database of
the library's own, `assistantkit.db`. The library has no network code; the person deletes both in the
history, and sees in the menu what was learnt and forgets single sentences there. If your app takes
part in Android's backup, the database is part of it. Where that is not wanted, exclude it in your
backup rules:

```xml
<exclude domain="database" path="assistantkit.db" />
```

---

## R8 / ProGuard

Nothing to add in your app. The rules the library needs travel inside the AAR
(`consumer-rules.pro`), and R8 picks them up on its own. Today they keep nothing, because the
library reaches no class, member or resource by its name - `AssistantR8Test` holds it to that - and
Room, which keeps its database, brings a rule of its own along. The
sample app builds its release with R8 and resource shrinking and no rule of its own.

---

## Sample

The `:app` module of this repository is a complete host: see `SampleAssistantHost.kt` and
`SampleFlows.kt`.