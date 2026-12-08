# Matching & Conversation

## From input to answer
1. **Normalize** (`AssistantEngine.normalize`): lowercase, umlauts spelled out, punctuation off.
2. **Index** (`AssistantIndexBuilder`): the host's skills with their keywords, subject words and
   verb groups (`AssistantWordGroup`), plus optional help entries.
3. **Score**: exact keyword, inflection, typo and sound-alike (`AssistantPhonetics`) matches,
   weighted by how much a word separates one skill from the others (`AssistantWeights`).
4. **Semantics** (`AssistantSemantics`): negation scope, questions vs. instructions, two requests
   in one sentence.
5. **Decide**: a clear winner is answered; close candidates are offered as chips; writing skills
   are never carried out on a guess (`AssistantRisk`).

## Context
- `AssistantContext` keeps one turn: follow-ups ("und danach?", "den zweiten") refer to the last
  answer; a word with a subject of its own starts a new question.
- Flows (`AssistantFlow`) collect slots; `prefill` takes what the first sentence already said.

## Tests
- Every wording that went wrong gets a JVM test in `compose/src/test`.
- `AssistantFixture` is the test host's catalogue; extend it rather than building ad-hoc ones.
- The corpus (`compose/src/test/.../corpus`) measures how much natural speech the core understands
  against a neutral catalogue in four languages; `corpus-floor.properties` keeps every figure from
  dropping. Skill `improve-matching` is the way to raise it.