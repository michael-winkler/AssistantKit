---
name: train
description: >-
  Train AssistantKit's on-device intent model on the neutral reference catalogue: write training
  sentences in four languages, cross-validate them, read the report and raise the floors. Use for
  "trainieren", "train the model", "mehr Parameter", "more training sentences", or when the
  learned model abstains or reads a sentence wrong.
---

# Train the intent model

The intent model (`AssistantIntentModel`) ranks skills with `AssistantSubwordModel`: hashed word,
character 3-5-gram and word-pair pieces, one gated layer, trained deterministically when the index
is built. Its parameter count is fixed by its size; what improves it are **new** words and
phrasings, not copies - the held-out figures show it. A host trains it with `trainingRes`; this skill trains it on the reference
catalogue (`CorpusCatalog`), whose figures the README shows.

## The tool

| Part | Where |
|---|---|
| Training sentences | `compose/src/test/resources/training/<language>.txt` |
| Reader (`## skill`, `#` comment, `{a\|b}` alternatives) | `corpus/CorpusTraining.kt` |
| Trainer (5-fold cross-validation, leak check, floors) | `corpus/AssistantTrainingTest.kt` |
| Floors | `compose/src/test/resources/training-floor.properties` |
| Report | `compose/build/reports/assistant-training.md` |

Run it on its own (one Gradle run at a time, `--stop` afterwards):

```bash
./gradlew :compose:testDebugUnitTest --tests "*AssistantTrainingTest*" -q; ./gradlew --stop
```

## The loop

1. **Write sentences** under `## <skill id>` for a skill, in every language: how people really ask -
   questions, commands, spoken fillers, short and long, formal and casual, with and without the
   subject word. Use `{a|b}` for interchangeable words, `{a|}` for an optional one. Generic only:
   no app, company, product or person; the subjects of the reference catalogue.
2. **Never copy a corpus sentence.** `CorpusCases` measures understanding; the trainer fails on a
   copy. Write new sentences; do not open the corpus to paraphrase it line by line.
3. **Run the trainer**, read the report:
   - *Held-out hits* - read right without having seen the line. The number that shows learning.
   - *Abstained* - the model declined; acceptable, it only means no suggestion.
   - *Wrong* - read as another skill. Each is listed: add sentences that tell the two skills
     apart, or fix a sentence that belongs to the other skill.
4. **Run the whole suite** - the corpus (`AssistantCorpusTest`) must hold every floor; the scope
   model learns from the same sentences, so noise must stay noise.
5. **Raise the floors** in `training-floor.properties` (and `corpus-floor.properties` when the
   corpus gained), update the README's "What it knows" table from the corpus report, and commit
   (`test(compose): train ...`).

## Rules

- Writing and deleting skills are decided by rules, never by the learned model alone.
- Parameters are not a goal by themselves: a sentence that adds no new word or phrasing adds no
  knowledge. Prefer breadth - many different ways of saying it - over volume.