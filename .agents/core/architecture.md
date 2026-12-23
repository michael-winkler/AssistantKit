# Architecture & Boundaries

## Module Structure
- **`:compose`**: the library (`com.nmd.assistantkit`). Published as
  `com.github.michael-winkler:AssistantKit` via JitPack.
- **`:app`**: the sample host (`com.nmd.assistantKitSample`, applicationId `com.nmd.assistantKit`).
  It only demonstrates the public API; no library logic lives there.

## Packages (`:compose`)
- **`core`**: everything without Compose UI - catalogue DSL (`AssistantCommand`), skills, the host
  seam (`AssistantHost`, `Assistant`), the matcher (`AssistantEngine`, `AssistantSemantics`,
  `AssistantPhonetics`, ...), dates and entities, context and dialogue, history, lesson and usage
  stores.
- **`flow`**: `AssistantFlow` and its steps - the multi-step operations a host implements.
- **`text`**: `UiText`, so ViewModels and jobs hold texts without a `Context`.
- **`ui`**: the screen, ViewModel, theme roles, `AssistantStyle`, sheets and components.
- **`ui/items`**: the parts of the conversation (messages, input bar, welcome, function list,
  hero, sheets).

## The Host Seam
- `Assistant.install(host)` once in `Application.onCreate()`; `Assistant.host()` everywhere else.
- Previews and unit tests run **without** a host: everything that asks the host must have a
  fallback (`Assistant.isInstalled`).
- Routes and module keys are `Any` and handed back untouched - the library never inspects them.
- Icons are `AssistantIcon(key, vector)`. The history stores the key; `Assistant.icon(key)` finds
  it again among the library's own and `AssistantHost.icons`.

## What Is Kept
- Conversations and lessons live in a Room database of the library's own (`AssistantDatabase`,
  file `assistantkit.db`), on the device only. A change to its tables raises the version, comes with
  a migration and commits the new file under `compose/schemas/` - a history is never dropped.
- Texts are stored as they were read, never as resource ids: those mean something else in the next
  build.

## Visibility
- Public: what a host needs (see AGENTS.md rule 5). Everything else `internal` or `private`.
- Previews are `internal` or `private`.