package com.nmd.assistantKitSample

/**
 * The "backend" of the demo: a few notes and reminders in memory. A real app calls its API here;
 * the assistant does not care where the answer comes from.
 */
object SampleStore {

    val notes = mutableListOf("Milch kaufen", "Ideen für das Wochenende", "Paket abholen")

    val reminders = mutableListOf<String>()
}