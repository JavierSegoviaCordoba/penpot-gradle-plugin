package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** A layer with [values] without a token: see [PenpotRawValues]. */
internal class PenpotRawLayer(
    val id: String,
    /** The names of the layers down to it, empty for the board. */
    val layer: List<String>,
    val values: JsonObject,
)

/** What is wrong with a [property] of a layer, whose value has no token. */
internal data class PenpotRawValueFault(val property: String, val message: String)

/**
 * A property of a layer, with the name that `penpot-cli` gives to it, as `color`, `line-color`,
 * `gap`, `padding`, `margin` or `corners`. It is the same fault if both find it.
 */
internal data class PenpotLayerProperty(val layerId: String, val property: String)
