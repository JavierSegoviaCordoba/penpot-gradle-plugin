package com.javiersc.penpot.gradle.plugin.internal

/** The end of the name of a board whose layers are the items of a list, as `trips[]`. */
internal const val ListMark: String = "[]"

/** The layer of a text field with what its user writes. */
internal const val FieldValue: String = "value"

/** The layer of a text field with what it shows while it is empty. */
internal const val FieldPlaceholder: String = "placeholder"

/** The variant values of a selected, checked or active component. */
internal val SelectedValues: Set<String> =
    setOf("selected", "active", "checked", "on", "true", "yes")

/** Variant values that are interaction states, which Compose handles. */
internal val InteractionStates: Set<String> =
    setOf("hover", "hovered", "pressed", "focus", "focused")

/** The corners of a layer, as Penpot names their radius. */
internal val RadiusKeys: List<String> = listOf("r1", "r2", "r3", "r4")

/** A size of the design as it is written, as `12` or `12.5`. */
internal fun Double.designNumber(): String =
    if (this % 1.0 == 0.0) toLong().toString()
    else
        toBigDecimal()
            .setScale(2, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
