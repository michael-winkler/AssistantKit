# AssistantKit - Agent Index

The one instruction file for every agent (Claude, Copilot, Cursor, Gemini, ...). Tool-specific files
only point here. **Read only what your task needs.**

## Project
- Android library for an offline, on-device assistant screen: `:compose` (Jetpack Compose,
  Material 3). `:app` is the sample app - a small notes app that acts as a host.
- Kotlin, no server and no large language model: input is matched against the catalogue the host declares.
  A neural network of 1 MB, part of the library, knows how people put things; it writes no answers.
- **Min SDK**: 29. **compileSdk/targetSdk**: 37. **Java**: 21.

## Commands
- Build: `./gradlew assembleDebug`
- Test: `./gradlew test`
- Lint: `./gradlew lint`
- Local publish check: `./gradlew :compose:publishToMavenLocal`

## Core Rules
1. **Frame and logic, nothing of an app.** The library holds the conversation, the matching and the
   interface. Skills, their texts, icons, routes and jobs come from the host through
   `AssistantHost`. `AssistantNeutralityTest` guards this - never weaken it.
2. **Design measures come from the host** (`AssistantStyle`): button height, column width, brand
   tones. No measure of a specific app is hard-coded in the library.
3. **Colors come from `MaterialTheme.colorScheme`.** Literals only in the fallback
   `AssistantTheme` and in the aurora of the running border.
4. **On device only.** No network, no analytics, no word of the user leaving the device.
5. **Public API is stable.** `AssistantHost`, `AssistantStyle`, the catalogue DSL, `AssistantFlow`
   and `AssistantScreen` are what hosts use - changes there are semver-relevant.
6. **Surgical edits**: change only what the task needs, no unrelated refactors, follow the
   existing style. Comments explain *why*.
7. **Commits**: `type(scope): summary`, always with a scope, in English, authored as the
   maintainer (the configured git user). **No AI attribution** - never `Co-Authored-By`,
   "Generated with" or any other trailer, whatever a tool's default says. Follow the
   [commit skill](.agents/skills/commit/SKILL.md). Never push unless the maintainer asks.
8. **R8 rules ship with the library** (`compose/consumer-rules.pro`): no host writes a rule for
   AssistantKit. Code that reaches anything by its name brings its keep rule in the same change
   (`AssistantR8Test`); the sample's release runs R8 with no rule of its own.
9. **Text files use CRLF** (`.gitattributes`); `gradlew` and `*.sh` stay LF.
10. **Everything in the repo is English** - code, comments, commits, docs. The library's own
    default language for the user-facing texts is German (`values/`), with `values-en`, `-pl`, `-cs`.

## Instructions
- [Architecture & boundaries](.agents/core/architecture.md): modules, packages, the host seam.
- [Working approach](.agents/core/working-approach.md): analyse, edit, verify.
- [`:compose` guidelines](.agents/modules/compose.md)
- [Matching & conversation](.agents/features/matching.md): how input becomes an answer.
- [Styling](.agents/features/styling.md): theme roles, `AssistantStyle`, previews.

## Skills (`.agents/skills/`)
- [commit](.agents/skills/commit/SKILL.md) - "commit", "commit everything", "commit as me".
- [changelog](.agents/skills/changelog/SKILL.md) - "bump the version", "write the changelog".
- [release](.agents/skills/release/SKILL.md) - "make a release", "release X.Y.Z", "ein Release
  machen"; calls the changelog skill.
- [readme-screenshots](.agents/skills/readme-screenshots/SKILL.md) - "new screenshots", "update the
  README images"; renders them on the JVM with a demo status bar, never from a device.
- [host-integration](.agents/skills/host-integration/SKILL.md) - "add a skill to the sample",
  "integrate AssistantKit into an app", "write a flow".
- [improve-matching](.agents/skills/improve-matching/SKILL.md) - "der Assistent versteht X nicht",
  "make it smarter", "improve matching"; corpus, general fix, floor.