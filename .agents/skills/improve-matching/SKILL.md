---
name: improve-matching
description: >-
  Make the assistant's core understand more: take sentences it got wrong into the corpus, improve
  the matcher in general, prove the gain with the corpus figures and keep it with the floor. Use
  when the user says the assistant "versteht X nicht", "soll klüger werden", "improve matching",
  "add to the corpus", reports a wrong answer from a host app, or asks to raise the hit rate.
---

# Improve matching (AssistantKit)

Every app on AssistantKit gets smarter with the same release. The way there is always the same:
**a sentence that went wrong becomes a measured case, the fix is general, the figure goes up and
stays up.** Nothing of a user ever leaves a device for this - the cases are written by us, from
what we see in testing and what the maintainer reports from the host apps.

## Where things are

| What | Where |
|---|---|
| Neutral catalogue (notes, reminders, calendar, tasks, contacts, settings; de/en/pl/cs) | `compose/src/test/java/com/nmd/assistantkit/corpus/CorpusCatalog.kt` |
| Sentences and what they mean, per category | `compose/src/test/java/com/nmd/assistantkit/corpus/CorpusCases.kt` |
| Measurement, report and floor check | `compose/src/test/java/com/nmd/assistantkit/corpus/AssistantCorpusTest.kt` |
| Floor per category | `compose/src/test/resources/corpus-floor.properties` |
| Report with every miss | `compose/build/reports/assistant-corpus.md` |
| How a sentence becomes an answer | `.agents/features/matching.md` |

## Steps

### 1. Measure first
```bash
./gradlew :compose:testDebugUnitTest --tests "com.nmd.assistantkit.corpus.*"
```
Read `compose/build/reports/assistant-corpus.md`: the table and the misses. Note the total - it
is the figure the change is judged by.

### 2. Take the finding in as a case
- A sentence from a host app is **translated into the neutral catalogue**: "Wen rufe ich bei
  IT-Problemen an?" in a company app becomes a contacts sentence here. Never a company's subject,
  name or term in the corpus (`AssistantNeutralityTest` covers `src/main`; keep the tests neutral
  too).
- Put it into the category it shows (phrasing, time, spoken, typo, open, noise, a language). A
  kind of sentence that fits none gets a new category **with** a floor entry.
- Add two or three variants of the same pattern, not just the one sentence - a fix for one wording
  that misses its neighbours is a keyword in disguise.
- Run step 1 again: the new cases miss. That is the starting point.

### 3. Fix in general
In this order of preference:
1. **A rule of the matcher** (`core/AssistantEngine`, `AssistantSemantics`, `AssistantEntity`,
   `AssistantPeriod`, ...) when the sentence shows a pattern of the language: a question shape, a
   negation that is none ("vergiss nicht"), a date that should not pull to the door of a feature.
2. **A word group** (`AssistantWordGroup` in `core/AssistantVocabulary.kt`) when a verb is
   missing - in all four languages.
3. **The library's strings** (stop words, negations, greetings, out-of-scope examples in
   `src/main/res/values*/strings.xml`) - all four languages, same count.

Never: a keyword in `CorpusCatalog` for a corpus sentence. The catalogue stands for what a host
writes, and a host does not write its users' sentences.

Every rule change also gets its own focused test in `compose/src/test/.../core` that names the
case it was written for (see `AssistantEngineMatchTest` for the style).

### 4. Prove and keep
- Run the whole suite: `./gradlew :compose:testDebugUnitTest`. Rule tests and corpus must both be
  green; a floor that drops means the fix took from another kind of sentence - rework it, never
  lower the floor.
- Raise every floor the report marks with "raise the floor to N" to that N in
  `corpus-floor.properties`, in the same change.
- Lint: `./gradlew :compose:lintRelease`.

### 5. Commit and ship
- Commit per the **commit** skill: `fix(compose): ...` or `feat(compose): ...` for the matcher,
  `test(compose): ...` for cases alone. The body names the before and after figure
  ("corpus 124 -> 131 of 148").
- The improvement reaches the apps with the next release (skill **release**); the changelog
  states it under Bug Fixes & Improvements with the figure.
- In a host app the new version is then raised as that app's own dependency update.

## Checklist
- [ ] Measured before, figure noted.
- [ ] Finding taken in neutrally, with variants, in the right category.
- [ ] Fix is a rule, a word group or a library string - not a catalogue keyword.
- [ ] Focused test for the rule, corpus green, floors raised.
- [ ] Before and after figure in the commit body.