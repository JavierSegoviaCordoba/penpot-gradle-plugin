package com.javiersc.penpot.gradle.plugin.internal.rules

import kotlinx.serialization.json.JsonObject

/** The links that the layers of a board have, once it is drawn. */
internal class PenpotBoardLinksSubject(
    /** The board, as `Home [wide]`. */
    val board: String,
    val root: JsonObject,
    /** The layers whose link a click of a copy took. */
    val consumed: Set<JsonObject>,
)
