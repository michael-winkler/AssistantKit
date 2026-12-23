---
name: host-integration
description: >-
  Integrate AssistantKit into an Android app, or add skills and flows to a host (the sample app
  included). Use this when the user asks to "add a skill", "add an action to the assistant",
  "write a flow", "integrate AssistantKit into <app>", "den Assistenten in die App einbauen" or
  "eine neue Fähigkeit hinzufügen".
---

# Host integration (AssistantKit)

Everything app-specific lives in the **host app**. The library is only touched when the host
needs something the library cannot do yet - and then the fix is generic, never shaped after one
app (`AssistantNeutralityTest`).

## Wiring an app (once)

1. Dependency: `implementation("com.github.michael-winkler:AssistantKit:<version>")`
   (JitPack repository in `settings.gradle.kts`). For a local test before a release:
   `./gradlew :compose:publishToMavenLocal` here and `mavenLocal()` plus
   `com.nmd.assistantkit:compose:<version>` in the app.
2. A host object implementing `AssistantHost` (catalogue, `buildIndex`, `runJob`, `flowFor`).
3. `Assistant.install(host)` in `Application.onCreate()`.
4. `AssistantScreen(onBack, onOpenRoute)` inside the app's own `MaterialTheme`, `onOpenRoute`
   wired to the app's navigation.
5. `style = AssistantStyle(...)` with the app's button height and column width.
6. `icons` lists every icon of the app's skills and answer details (the history restores them by
   key; keys must stay stable across releases).

## Adding a skill

1. Strings in **every** language the app ships: title, description, keywords
   (comma-separated, lowercase, umlauts may be `ae/oe/ue`), optionally an example sentence.
2. Catalogue entry: `feature(...)` for a screen, `action(...)` with
   - `Run(job)` - reads something; `Run(job, confirms = true)` - writes; `destroys = true` -
     takes something away (always asked about);
   - `Flow(job) { MyFlow() }` - asks for missing values.
   Give the verbs it answers to (`AssistantWordGroup`) when the keywords alone are nouns.
3. The job: a constant in the app's job enum, handled in `runJob` or by the flow's `submit`.
4. A JVM test with the sentences people really say, checking they reach the skill and that close
   neighbours do not.

## Writing a flow

- `prepare()` - intro and first step, or `Failed` when the backend says no.
- `prefill(text)` - take what the first sentence already says (`AssistantDates`,
  `AssistantTimes`, `AssistantDurations`, and `AssistantContents` for the free text: "an den
  Zahnarzt" -> "Zahnarzt"; `keepsDates = true` where the flow has no slot for day and time).
- `parse(step, input)` - one value per slot, `null` when it is not one (the assistant asks again).
- `next(values)` - the next missing step, `null` when complete.
- `summary(values)` - rows with their `slot`, so each can be edited.
- `submit(values)` - the write; return a result with a `route` to offer "Open".

## Verify

- `./gradlew assembleDebug test lint` in the host and, if touched, here.
- On a device: light and dark, the sentence typed and spoken, the flow corrected once via a
  summary row.