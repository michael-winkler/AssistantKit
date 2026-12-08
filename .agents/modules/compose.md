# Jetpack Compose Guidelines (:compose)

For API usage and setup examples, see: [compose/README.md](../../compose/README.md)

## State & Flow
- `AssistantViewModel` holds plain data (`UiText`, strings, booleans) and no `Context`; the index
  is built in the screen (`AssistantHost.buildIndex`) on `Dispatchers.IO` and handed in once.
- Favor stateless composables; lift state into the ViewModel.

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