package com.nmd.assistantkit.ui

import android.icu.util.TimeZone
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantDetailGroup
import com.nmd.assistantkit.core.AssistantDetailRow
import com.nmd.assistantkit.text.UiText
import java.time.ZoneId

/**
 * Whom somebody can call who does not want to live any more.
 *
 * **Where the telephone is, not what it speaks.** A number answers only in its own country, and the language of the app
 * says little about that: a Polish worker in Germany reads Polish. The time zone does, and needs no permission.
 *
 * **What is not known is not guessed.** Without a helpline for a country only the emergency number stands there. It is
 * `112` by default: every mobile telephone takes that one for an emergency call, whatever the number of the country is.
 */
internal object AssistantHelpline {

    /** The numbers for [zone], each one tapped to call it. */
    fun of(zone: ZoneId): AssistantDetail {
        val country = runCatching { TimeZone.getRegion(zone.id) }.getOrNull()
        val listens = LISTENING[country]?.let { row(R.string.assistant_need_helpline, it) }
        val emergency = row(R.string.assistant_need_emergency, EMERGENCY[country] ?: ANYWHERE)
        return AssistantDetail(
            title = UiText.StringResource(R.string.assistant_need_title), groups = listOf(AssistantDetailGroup(rows = listOfNotNull(listens, emergency)))
        )
    }

    private fun row(name: Int, number: String) = AssistantDetailRow(
        label = UiText.StringResource(name), value = UiText.DynamicString(number), link = "tel:" + number.filterNot(Char::isWhitespace)
    )

    private const val ANYWHERE = "112"
    private val EMERGENCY = mapOf("US" to "911", "CA" to "911", "GB" to "999", "AU" to "000", "NZ" to "111")

    /** The national lines for people in a crisis: answered by day and by night, and by a person. */
    private val LISTENING = mapOf(
        "DE" to "0800 1110111", "AT" to "142", "CH" to "143", "PL" to "800 70 2222", "CZ" to "116 123", "GB" to "116 123", "IE" to "116 123",
        "US" to "988", "CA" to "988", "AU" to "13 11 14", "NZ" to "1737"
    )
}
