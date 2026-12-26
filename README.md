# AssistantKit

[![](https://jitpack.io/v/michael-winkler/AssistantKit.svg)](https://jitpack.io/#michael-winkler/AssistantKit)
[![Last commit](https://img.shields.io/github/last-commit/michael-winkler/AssistantKit?style=flat)](https://github.com/michael-winkler/AssistantKit/commits)
![GitHub all releases](https://img.shields.io/github/downloads/michael-winkler/AssistantKit/total)
[![API](https://img.shields.io/badge/API-29%2B-orange.svg?style=flat)](https://android-arsenal.com/api?level=29)
[![License Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg?style=true)](http://www.apache.org/licenses/LICENSE-2.0)

An **offline, on-device assistant** for Android apps built with **Jetpack Compose** and **Material 3**.
Drop in one screen and your app gets a chat that understands what people type or say, opens the
right screen, runs actions and walks through multi-step forms. Your app only brings its skills.

> **No server, no internet, no data leaving the device.** AssistantKit matches input against the
> catalogue your app declares — fast, predictable and private. A small neural network that comes
> with the library knows how people put things. It writes no answers, so it makes none up.

---

## 📸 Screenshots

### English

<p align="center">
  <img src="images/screenshot_welcome_en.png" height="500px"> &nbsp;&nbsp;
  <img src="images/screenshot_flow_en.png" height="500px"> &nbsp;&nbsp;
  <img src="images/screenshot_summary_en.png" height="500px">
</p>
<p align="center">
  <i>Welcome with suggestions and all functions · a multi-step flow that reuses what was already said · the summary before anything is saved</i>
</p>
<p align="center">
  <img src="images/screenshot_result_en.png" height="500px"> &nbsp;&nbsp;
  <img src="images/screenshot_dark_en.png" height="500px">
</p>
<p align="center">
  <i>The result with a way into the app · dark theme</i>
</p>

### Deutsch

<p align="center">
  <img src="images/screenshot_welcome.png" height="500px"> &nbsp;&nbsp;
  <img src="images/screenshot_flow.png" height="500px"> &nbsp;&nbsp;
  <img src="images/screenshot_summary.png" height="500px">
</p>
<p align="center">
  <i>The same scenes with the app in German - the assistant follows the app's language (German, English, Polish, Czech)</i>
</p>
<p align="center">
  <img src="images/screenshot_result.png" height="500px"> &nbsp;&nbsp;
  <img src="images/screenshot_dark.png" height="500px">
</p>

---

## ✨ Features

- 💬 **A complete assistant screen** — welcome, suggestions, a searchable list of all functions,
  conversation, history and help sheet, in one composable: `AssistantScreen()`.
- ⌨️ **Offers what may be meant while you type** — what was asked before, the names of your skills and
  their example sentences stand above the field, and one tap asks. A question with many answers
  offers those that fit.
- 🧠 **Robust on-device matching** — typos, inflections, sound-alikes, negations ("nicht") and
  follow-ups ("und danach?") are understood on the phone itself.
- 🧩 **Understands what nobody taught it** — "Bin ich am Freitag frei" looks into the calendar, "I have
  to be up at five" sets an alarm, "Oma wird im Mai achtzig" is a birthday to keep. "Don't stop the
  timer" and "Should I stop it?" stop nothing.
- 🔁 **Follows the conversation** — "Lösch sie", "und Butter", "nein, Lisa", "lieber halb acht": what
  was said a moment ago is put back in, and your app gets the full request.
- ➕ **Two requests in one sentence** — "Wie viele Notizen habe ich und was ist mein nächster
  Termin?" gets both answers, one after the other; what writes is asked about before it is done.
- 🗨️ **Understands how people talk** — "Dienstag, nein, Mittwoch" is Wednesday, "Die Milch ist alle"
  goes on the list, "Schreib Lisa, dass ich später komme" sends "Ich komme später", and "ich bin
  gleich im Kino, mach das Handy leise" is about the phone.
- 🧭 **Three kinds of skills** — *open* a screen, *run* an action, or start a *flow* that asks for
  what is missing, step by step.
- ✏️ **Change your mind at any time** — asked for the day, "morgen um neun, Zahnarzt" answers the next
  questions as well; "eine Stunde später", "ja, aber am Freitag" or "nein, als Erinnerung" change what
  stands there, and "zeig mir erst den Kalender" or "Welcher Tag ist heute?" is answered before the
  question comes again.
- 🧮 **What a phone knows by itself** — "Wie spät ist es in New York", "How many days until Easter",
  "In welcher Woche ist Pfingsten", "What time will it be in an hour and a half", "Was sind 49 Euro plus
  19 Prozent", "Split 90 pounds between 4 people", "What's 70 Fahrenheit in Celsius" and "Wirf eine
  Münze" are answered without your app, unless it has a skill for that.
- 🙋 **Speaks for itself** — "Was kannst du?", "Are you listening all the time?", "Was weißt du über
  mich?" or "Vergiss alles" get an honest answer and the button that leads there; "Das hab ich nicht
  gemeint" and "Lass uns von vorn anfangen" are simply done.
- 💬 **Takes a kind word and a rude one** — "Danke!", "Gut gemacht", "Du Idiot", "Mir geht's nicht gut",
  "Erzähl einen Witz", 👍 or 😂 get a friendly answer instead of "not understood", and "Du Idiot, stell
  den Wecker" sets the alarm. Whoever writes that they do not want to live any more is shown the crisis
  line of their country. In German so far.
- 📅 **Dates and times in plain words** — "morgen um 9", "Fr 14 Uhr", "am letzten Freitag im Monat", "fünf nach
  halb acht", "in anderthalb Stunden", "vom 21.12. bis 02.01.", "jeden zweiten Montag" are read into values and pre-fill
  the flow - and so is the text: "Erinnere mich morgen um 8 an den Zahnarzt" is asked nothing more,
  and "Elternabend Dienstag um sieben" says all of it without an order.
- ✅ **Safe by design** — writing actions are confirmed, destructive ones always asked about, and
  nothing is carried out on a guess.
- ↩️ **Takes it back** — "Mach das rückgängig", "ach nee, doch nicht" right after, or a tap on the
  button under the answer: what your app can undo, the assistant undoes.
- 🎙️ **Speech input** — dictate in-app: the words appear while you speak, a pause ends nothing, and
  the text lands in the field to be read and corrected - or is sent right away. No foreign dialog
  on top; the microphone only appears where a recognizer exists.
- 🎓 **Learns from your answers** — what you choose when it asks back, and a "Ja" to a guess, is
  remembered on the device, so the same sentence is not asked about again. "Not what you meant?"
  under an answer puts it right for good. The menu shows everything that was learnt, and each
  sentence can be forgotten there; clearing the history clears it all.
- 🕗 **Knows what you usually ask** — whoever asks "Was steht heute an?" every morning finds just that
  on the welcome screen every morning, one tap away. It is told from the history on the device and gone
  with it.
- 🗂️ **History** — every conversation is kept on the device while it goes on, with what the answers
  showed. It is found by any word that was said in it and can be continued at any time.
- ⚡ **Quick** — a sentence is read in milliseconds and never on the main thread; what the model learns
  from your catalogue is learnt once and kept in the app's cache until the catalogue or the app
  changes.
- 🎨 **Looks like your app** — colors come from your `MaterialTheme`, measures (button height,
  column width) from your design through `AssistantStyle`.
- 📱 **Phones, tablets and foldables** — one centered column, two columns on wide windows,
  keyboard navigation and full edge-to-edge support.
- 🌍 **Localized** in **German, English, Polish and Czech**.

## 🧠 What it knows

No server and nothing to download - the knowledge lives in the library, counted on every test run
against a neutral reference catalogue of 81 skills in 23 areas (notes, reminders, calendar, tasks,
contacts, messages, documents, settings and more), about 33,000 training sentences and a corpus of
real sentences.

Concepts: **44 families, 447 words** in four languages - "appointment", "meeting" and "Termin"
stand for one another.

| Language | Verb words | Keywords (expanded) | Model parameters |
|---|---|---|---|
| German | 160 | 4034 | 1617504 |
| English | 94 | 2028 | 1617504 |
| Polish | 153 | 2335 | 1617504 |
| Czech | 130 | 2078 | 1617504 |
| **All four** | **537** | **10475** | **6470016** |

- **Verb words** - the words of the action groups (create, show, open, search, cancel, ...) the
  library reads a sentence with; your keywords only name the subject.
- **Keywords (expanded)** - what the reference catalogue's keywords grow to once subjects and verb
  groups are combined.
- **Model parameters** - **6,470,016 in all**, four languages of 1,617,504 each. They are the weights
  of the on-device intent model: six small networks over word, character and word-pair pieces
  with one gated layer, trained from other seeds when the assistant is opened for the first time, and
  averaged. What they learnt stays in the app's cache (6.5 MB per language). Its size is fixed; your own catalogue and its `trainingRes` sentences are what it learns from. Each
  sentence's place in training hangs on the sentence itself, so a sentence more does not reshuffle
  what the others taught.
- **Meaning vectors** - 264,833 word pieces of the Latin-script languages with a 256-wide vector
  each (67,797,248 numbers, kept as 32 one-byte codes per piece in 12 MB). They know words your
  catalogue never wrote: when neither the rules nor the model understood a sentence, the skills
  nearest in meaning are offered, and acted on only when one stands far clear and writes nothing;
  a sentence nearer to your `outOfScopeExamples` than to any skill is left alone.
  They never change, and nothing is sent anywhere. Distilled from
  [potion-multilingual-128M](https://huggingface.co/minishlab/potion-multilingual-128M) (MIT).
- **What people mean** - a small neural network that comes with the library (a transformer of eight
  layers with weights of half a byte each, 9.2 MB) knows how people put things: "same again for the
  potatoes" after a timer, "I've got the day off tomorrow" after an alarm. It finds out by itself
  what each of your skills is for, and has a say only where your own words leave it open. It learns
  nothing from your users. [What it was made from](compose/src/main/resources/com/nmd/assistantkit/assistant-knowledge.LICENSE).
- **One decision** - once your skills are taught (six `trainingRes` sentences each on average), the
  rules, the networks and the meaning vectors no longer take turns: every skill, and "none of
  these", is scored from all of them at once, the way a language model picks a tool. Clear enough,
  it acts; shared between two, it asks; mostly "none", it leaves the sentence alone. On 32,810
  training sentences held back from the model it acts rightly on 94 % and wrongly on 4 %.
- **Corpus** - 1,179 of 1,181 everyday sentences and conversations reach the meant skill, or are
  rightly left alone; no category may ever drop.

---

## 📦 Module

### 🚀 [AssistantKit Compose](./compose/README.md)
*For Jetpack Compose projects.*
- Built 100% with Compose and Material 3 (expressive).
- **Min SDK: 29**
- No network layer, no image loader, no navigation library pulled in.
- **[Read the documentation →](./compose/README.md)**

---

## 🛠 Installation

### 1) Add JitPack repository
Add it to your `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

### 2) Add the dependency
Replace `LATEST_VERSION` with [![](https://jitpack.io/v/michael-winkler/AssistantKit.svg)](https://jitpack.io/#michael-winkler/AssistantKit)

```kotlin
dependencies {
    implementation("com.github.michael-winkler:AssistantKit:LATEST_VERSION")
}
```

### 3) Register your app and show the screen

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Assistant.install(MyAssistantHost)
    }
}

@Composable
fun AssistantRoute(navController: NavController) {
    AssistantScreen(
        onBack = { navController.popBackStack() },
        onOpenRoute = { route -> navController.navigate(route) }
    )
}
```

See the **[Compose documentation](./compose/README.md)** for writing a host, skills and flows.

### 4) R8 / ProGuard: nothing to do

The library ships its own consumer rules inside the AAR. Your release build shrinks and obfuscates
it without a single line in your `proguard-rules.pro`; the sample app proves that in every release.

---

## 🤖 Skill for AI coding agents

Let your coding agent do the integration. [`skills/assistantkit/SKILL.md`](./skills/assistantkit/SKILL.md)
teaches an agent such as Claude Code how to wire AssistantKit into an app, write skills with the
right keywords and word groups, build flows, and prove the matching with JVM tests. Add it to your
project once:

```bash
# Claude Code
mkdir -p .claude/skills/assistantkit
curl -fsSL https://raw.githubusercontent.com/michael-winkler/AssistantKit/main/skills/assistantkit/SKILL.md   -o .claude/skills/assistantkit/SKILL.md

# Other agents that read .agents/skills
mkdir -p .agents/skills/assistantkit
curl -fsSL https://raw.githubusercontent.com/michael-winkler/AssistantKit/main/skills/assistantkit/SKILL.md   -o .agents/skills/assistantkit/SKILL.md
```

Then tell it in your own words what you want. Two examples:

**Build the assistant in**

> *Add AssistantKit to the app and give it a skill that tells me how many orders are due today,
> in German and English, with a test.*

**Teach it something it did not understand** - you said a sentence to the assistant in your app and
it answered wrongly or not at all. Give the agent that sentence and say what should have happened:

> *I asked the assistant "Wo ist mein Auftrag 2027003" and it did not understand me. It should show
> me that order. Teach it to understand questions like this one, and add a test.*

The agent changes your app, not the library. For something new it follows the skill: the catalogue
entry, the strings in every language, the job, and a test with the sentences people say, a close
neighbour and a negation. For a sentence that was not understood it finds out what was missing and
adds it: a keyword, a word group or a few practice sentences.

---

## 📱 Sample App
The `:app` module is a small notes app that hands its abilities to the assistant: counting notes,
creating a note, a three-step reminder flow and a destructive action with confirmation.
You can download the latest sample APK from the releases page:
**[Download latest Sample App](https://github.com/michael-winkler/AssistantKit/releases)**

---

## 📄 License
```text
Copyright Michael Winkler

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

   http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

---
If you like this library, feel free to **star** it! ⭐