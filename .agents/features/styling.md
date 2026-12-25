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

## Each thing once
- Nothing stands in an answer twice. `AssistantOnce` compares the words of the sentence with those of
  the value, the rows and the question, and each is drawn where it is seen best. The sentence stays
  whole in the message all the same: it is read out, copied, kept and searched.
- A value whose lines are all there is to say sets `AssistantHighlight.isComplete`; then only the value
  is drawn.
- A running operation has one card. The next summary takes the place of the one before and marks what
  is another value now (`AssistantSummaryRow.isChanged`); what was sent stands under the answer to it.
- Things to choose from are chips with a `description`: name and line in one row, not points over
  buttons of the same names.
- Before adding an element, look for its words in the sentence, the header, the question and the
  buttons around it.

## Contrast
- Text at least 4.5:1, controls and their frames at least 3:1, in both themes.