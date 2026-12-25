package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantOnce
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantHeadingColor
import com.nmd.assistantkit.ui.assistantSheetBackgroundColor
import com.nmd.assistantkit.ui.assistantStatusNegativeColor
import com.nmd.assistantkit.ui.assistantStatusPositiveColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantTone

/**
 * The sentence of an answer.
 *
 * @param within where in it the value stands that the answer is about. It takes the colour a value set apart has: read
 * between two jobs the value is what is wanted, and the rest of the sentence can wait.
 */
@Composable
internal fun AssistantSentence(text: String, tone: AssistantTone, within: IntRange? = null) {
    val mark = SpanStyle(color = assistantHeadingColor)
    androidx.compose.material3.Text(
        text = buildAnnotatedString {
            append(text)
            if (within != null && tone != AssistantTone.ERROR) addStyle(mark, within.first, within.last + 1)
        },
        color = when (tone) {
            AssistantTone.SUCCESS -> assistantStatusPositiveColor
            AssistantTone.ERROR -> assistantStatusNegativeColor
            AssistantTone.NEUTRAL, AssistantTone.ANSWER -> MaterialTheme.colorScheme.onSurface
        },
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = if (tone == AssistantTone.NEUTRAL) FontWeight.Normal else FontWeight.Bold
    )
}

/**
 * The one value an answer is about, and what of the sentence and of its own lines is not said by it.
 *
 * **Why the value is set apart.** "Der nächste Feiertag ist der Tag der Deutschen Einheit" carries one fact - a date -
 * inside a clause. Read on a building site between two jobs, the date is what is wanted; the words around it can wait.
 *
 * **Why it stands in the bubble and not on a card.** The bubble is the answer, and the answer is this value. A card in
 * it was a box in a box, and the sentence over the card said the same once more.
 *
 * **Two shapes.** A short value with a caption is a leaf of a calendar, month over day: that is read as a date before it
 * is read at all. Anything else is written large - "391", "08:54", "≈ 8,05 Kilometer" - and so is a value that is all
 * there is to say: a leaf in an empty bubble looks as if something were missing beside it.
 */
@Composable
internal fun AssistantValue(sentence: String, value: AssistantOnce.Value, drawn: AssistantOnce.Drawn, tone: AssistantTone) {
    // Only where the sentence is not drawn: what is drawn is read out as it stands.
    val spoken = if (drawn.sentence) Modifier else Modifier.clearAndSetSemantics { contentDescription = drawn.spoken }
    val color = if (tone == AssistantTone.ERROR) assistantStatusNegativeColor else assistantHeadingColor

    val isAlone = !drawn.sentence && !drawn.title && !drawn.subtitle

    if (drawn.lead && !isAlone && value.caption.isNotEmpty() && value.lead.length <= LEAF_CHARACTERS) {
        Row(modifier = spoken, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AssistantLeaf(lead = value.lead, caption = value.caption, color = color)
            Column(modifier = Modifier.weight(1f, fill = false)) {
                if (drawn.sentence) AssistantSentence(sentence, tone)
                AssistantValueLines(value, drawn)
            }
        }
        return
    }

    Column(modifier = spoken) {
        if (drawn.sentence) AssistantSentence(sentence, tone, drawn.within)
        if (drawn.lead) {
            if (value.caption.isNotEmpty() && !isAlone) {
                Text(text = value.caption, color = color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
            }
            AssistantLargeValue(text = value.lead, unit = if (isAlone) value.caption else "", color = color)
        }
        AssistantValueLines(value, drawn)
    }
}

/**
 * The value as large as what it is.
 *
 * On one line, and smaller where that is not enough: "≈ 12.345,68 Quadratkilometer" fits a small phone too. Only what is
 * no value any more but a few words - one of two things that were chosen between - may take a second line.
 *
 * @param unit what is counted, in small letters behind the number: "42 JAHRE".
 */
@Composable
private fun AssistantLargeValue(text: String, unit: String, color: Color) {
    val isWords = text.length > ONE_LINE
    androidx.compose.material3.Text(
        text = buildAnnotatedString {
            append(text)
            if (unit.isNotEmpty()) withStyle(SpanStyle(fontSize = UNIT_SIZE)) { append(" $unit") }
        },
        color = color,
        fontSize = 20.sp,
        lineHeight = if (isWords) 26.sp else 38.sp,
        fontWeight = FontWeight.Bold,
        maxLines = if (isWords) WORD_LINES else 1,
        softWrap = isWords,
        autoSize = if (isWords) null else TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 30.sp, stepSize = 2.sp)
    )
}

/** What the value is, and the quiet line under it. Beside a sentence both are quiet: the sentence comes first. */
@Composable
private fun AssistantValueLines(value: AssistantOnce.Value, drawn: AssistantOnce.Drawn) {
    if (drawn.title) {
        Text(
            text = value.title,
            color = if (drawn.sentence) assistantTextSecondaryColor else MaterialTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = if (drawn.sentence) FontWeight.Normal else FontWeight.Medium
        )
    }
    if (drawn.subtitle) {
        Text(text = value.subtitle, color = assistantTextSecondaryColor, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/**
 * The calendar leaf: month over day, square whatever the month.
 *
 * Padding alone made it as wide as its widest line, so "OKT. 3" came out a squat rectangle and "3" alone would have come
 * out a narrow one - the same block in two shapes depending on the month.
 */
@Composable
private fun AssistantLeaf(lead: String, caption: String, color: Color) {
    Column(
        modifier = Modifier
            .size(LEAF_SIZE)
            .clip(LEAF_SHAPE)
            // The white of a card on the grey of the bubble, and the hairline of one.
            .background(assistantSheetBackgroundColor)
            .border(1.dp, assistantBorderColor, LEAF_SHAPE),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // One line, shrunk to fit: the leaf is square, and a caption longer than a month otherwise broke in the middle
        // of the word.
        Text(
            text = caption,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 4.dp),
            autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 10.sp, stepSize = 2.sp)
        )
        Text(
            text = lead,
            color = color,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** The edge of the leaf - square, whatever stands on it. */
private val LEAF_SIZE = 58.dp
private val LEAF_SHAPE = RoundedCornerShape(12.dp)

/** What still fits the leaf: a day of the month, at most a short number. */
private const val LEAF_CHARACTERS = 3

/** Of the number before it. */
private val UNIT_SIZE = 0.5.em

/** Longer than this is a phrase and not a value. */
private const val ONE_LINE = 32
private const val WORD_LINES = 3

@AssistantItemPreviews
@Composable
private fun AssistantValuePreview() {
    @Composable
    fun Shown(sentence: String, question: String, value: AssistantOnce.Value) =
        AssistantValue(sentence, value, AssistantOnce.of(sentence, question, value), AssistantTone.ANSWER)

    AssistantTheme {
        Column(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Shown("17 × 23 = 391", "17 mal 23", AssistantOnce.Value("391", "", "", "", isComplete = true))
            Shown("42 Jahre alt.", "Wie alt?", AssistantOnce.Value("42", "JAHRE", "", "", isComplete = true))
            Shown("Du hast noch 12 Tage.", "Wie viele Tage habe ich noch?", AssistantOnce.Value("12", "TAGE", "Bis Freitag, 8. Januar", "", isComplete = false))
            Shown(
                "Das Treffen findet im großen Saal statt.", "Wann ist das Treffen?",
                AssistantOnce.Value("3", "OKT", "Treffen", "Samstag", isComplete = false)
            )
        }
    }
}
