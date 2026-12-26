package com.javiersc.penpot.gradle.plugin.internal.rules

import kotlinx.serialization.json.JsonObject

/** A board of a screen, or of an overlay, which isn't under construction. */
internal class PenpotBoardSubject(
    val name: String,
    val board: JsonObject,
    /** The layer is a copy of a component that is clicked. */
    val isClicked: (JsonObject) -> Boolean,
)
