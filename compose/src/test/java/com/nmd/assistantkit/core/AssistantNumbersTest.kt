package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Numbers in words, as a recogniser writes them down. */
class AssistantNumbersTest {

    @Test
    fun aNumberIsReadInEveryLanguage() {
        listOf(
            "eins" to 1, "zwölf" to 12, "siebzehn" to 17, "fünfundvierzig" to 45, "einunddreißig" to 31, "neunundneunzig" to 99,
            "one" to 1, "fifteen" to 15, "forty five" to 45, "twenty-one" to 21,
            "dwie" to 2, "piętnaście" to 15, "trzydzieści pięć" to 35,
            "dvě" to 2, "patnáct" to 15, "dvacet pět" to 25, "pětadvacet" to 25,
            "7" to 7, "120" to 120
        ).forEach { (said, number) -> assertEquals(said, number, AssistantNumbers.of(said)) }
    }

    @Test
    fun whatOnlyLooksLikeOneIsNone() = listOf("einsam", "achtung", "five and ten", "ten ten", "zwanzig eins zwei", "")
        .forEach { assertNull(it, AssistantNumbers.of(it)) }
}
