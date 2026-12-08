# Styling

## Theme roles
- `background`: the page (conversation, function list, sheets).
- `surface`: what lies on it - cards, the input bar, the summary.
- `surfaceVariant`: fields, answer bubbles, round buttons.
- `primary` / `onPrimary`: the accent and what is written on it (also the glyphs on the
  brand gradient).
- Keep the three surfaces distinct; white on white makes cards and the input field disappear.

## Host measures
- `AssistantStyle`: `buttonHeight`, `columnWidth`, `columnGap`, `brandLight`, `brandPale`,
  `controlBorderLight/Dark`. Read through `assistantStyle` (falls back to `AssistantStyle.Default`
  without a host).

## Fallback theme
- `AssistantTheme` is for previews and hosts without a theme: neutral greys, indigo accent
  (`AssistantFallbackBrand`), a light accent with dark writing in the dark theme.

## Contrast
- Text at least 4.5:1, controls and their frames at least 3:1, in both themes.