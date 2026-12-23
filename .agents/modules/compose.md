# Jetpack Compose Guidelines (:compose)

For API usage and setup examples, see: [compose/README.md](../../compose/README.md)

## State & Flow
- `AssistantViewModel` holds plain data (`UiText`, strings, booleans) and no `Context`; the index
  is built in the screen (`AssistantHost.buildIndex`) on `Dispatchers.IO` and handed in once.
- Favor stateless composables; lift state into the ViewModel.
- **Nothing that reads a sentence or touches the disk runs on the main thread.** Text is read on
  `Dispatchers.Default` - what a line says to the conversation in `AssistantLine`, what it asks for
  in `AssistantViewModel.understand` - and the stores are used through `AssistantStorage.start` only,
  one after the other. The host is asked on the main thread, except `buildIndex`, `clock` and the
  text of a flow (`prefill`, `parse`). `AssistantMainThreadTest` watches all of it.

## Patterns
- **Previews**: `internal`/`private`, rendered with `AssistantTheme` and `AssistantPreviewIcons`
  (keys `preview_*`), never with icons or texts of a real app.
- **Text fields**: every field carries `noAutofill()` and `tabMovesFocus()`
  (`AssistantNoAutofillSourceTest` checks `noAutofill()`).
- **Sizes**: a field, card or button is never wider than one column
  (`AssistantStyle.columnWidth`); buttons have `AssistantStyle.buttonHeight` as a floor, so they
  grow with the system font.
- **Insets**: the screen is edge-to-edge; landscape takes the horizontal insets on top of the
  margin.

## Resources
- The library's strings are only what the library says itself (`AssistantNeutralityTest`).
  A text only a host uses belongs to the host.
- Keep `values`, `values-en`, `values-pl` and `values-cs` in step.