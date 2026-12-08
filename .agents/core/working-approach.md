# Agent Working Approach

## Analysis
- **Analyze Boundaries**: Inspect files and packages first; know whether a change touches the
  public host API.
- **Identify Patterns**: Respect the existing code style (indentation, naming, KDoc that explains
  why).

## Modification
- **Surgical Edits**: Change only the lines the task needs; never rewrite whole files.
- **Avoid Refactors**: Don't touch unrelated code.
- **API Stability**: Keep public APIs stable; deprecate with `ReplaceWith` before removing.
- **Neutrality**: No subject, text or icon of a specific app in the library.

## Verification
- **Build**: `./gradlew assembleDebug` passes.
- **Tests**: `./gradlew test` - the matcher is covered by JVM tests; add a test for every wording
  that was misunderstood.
- **Lint**: `./gradlew lint`, zero findings in both modules.
- **Device**: UI changes are checked on a phone (light and dark) with the sample app.