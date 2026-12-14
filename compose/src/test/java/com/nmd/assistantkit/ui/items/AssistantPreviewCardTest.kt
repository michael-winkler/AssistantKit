package com.nmd.assistantkit.ui.items

import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantDetailGroup
import com.nmd.assistantkit.core.AssistantDetailRow
import com.nmd.assistantkit.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which rows an answer shows of what it found. */
class AssistantPreviewCardTest {

    @Test
    fun `the first rows are taken across the groups in order`() {
        val detail = detail(listOf("a", "b"), listOf("c", "d", "e"))

        assertEquals(listOf("a", "b", "c"), previewRows(detail).map { (it.label as UiText.DynamicString).value })
        assertEquals(5, rowCount(detail))
    }

    @Test
    fun `fewer rows than the card holds are all shown`() {
        val detail = detail(listOf("a"), emptyList())

        assertEquals(1, previewRows(detail).size)
        assertEquals(1, rowCount(detail))
    }

    private fun detail(vararg groups: List<String>) = AssistantDetail(
        title = UiText.DynamicString("t"),
        groups = groups.map { labels ->
            AssistantDetailGroup(
                rows = labels.map { AssistantDetailRow(label = UiText.DynamicString(it), value = UiText.DynamicString("")) }
            )
        }
    )
}