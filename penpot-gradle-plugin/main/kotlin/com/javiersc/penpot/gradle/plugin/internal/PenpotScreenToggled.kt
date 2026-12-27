package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** A checkbox or a switch of the screen, whose [toggle] is a parameter, [isOn]. */
internal class ScreenToggled(
    private val writer: PenpotScreenWriter,
    val toggle: PenpotComponentToggle,
    val isOn: String,
    /** The design draws it on. */
    val isDrawnOn: Boolean,
    private val other: JsonObject,
) {
    /**
     * The [slot] of the [copy] in the other variant, null if both draw the same or if the copy has
     * something else there.
     */
    fun otherSlot(slot: JsonObject, copy: JsonObject, name: String): JsonObject? {
        fun drawing(node: JsonObject?): Pair<String?, JsonObject?>? =
            node?.child("copy")?.let { it.string("component") to it.child("properties") }
        val main: JsonObject? = writer.mainOf(copy)?.let { findLayer(it, name) }
        val changed: JsonObject = findLayer(other, name) ?: return null
        if (drawing(main) != drawing(slot) || drawing(changed) == drawing(slot)) return null
        return changed.takeIf { drawing(it) != null }
    }
}
