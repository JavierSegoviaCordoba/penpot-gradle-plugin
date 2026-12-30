package com.javiersc.penpot.gradle.plugin.internal

/**
 * What a parameter of a generated component gives to it, as who creates the parameter says it: the
 * screens know with it what a copy has for the parameter. Its documentation is only written.
 */
internal sealed interface PenpotParameterContent {

    /** The layer or the property of the component that it gives, null if it is none. */
    val layer: String?

    /** The value of a variant [property]. */
    data class Variant(val property: String) : PenpotParameterContent {
        override val layer: String = property
    }

    data class Text(override val layer: String) : PenpotParameterContent

    data class FieldText(override val layer: String) : PenpotParameterContent

    /** The example of a field, which it only draws while it is empty. */
    data class Placeholder(override val layer: String) : PenpotParameterContent

    /** The words of the value of a field in the style of [part]: see [PenpotStyledValues]. */
    data class StyledTexts(override val layer: String, val part: String) : PenpotParameterContent

    /** The copy of a component, whose lambda has the parameters that it [takes], as `shape`. */
    data class Slot(override val layer: String, val takes: List<String>) : PenpotParameterContent {

        /** A lambda for it that does nothing, as `{ _, _ -> }`. */
        val emptyLambda: String =
            if (takes.size < 2) "{}"
            else takes.joinToString(prefix = "{ ", postfix = " -> }") { "_" }
    }

    /** A layer marked as a slot, whose content is the one of the design by default. */
    data class DesignedSlot(override val layer: String) : PenpotParameterContent

    /** How each cell of a code is drawn, a copy of [component], with what its lambda [takes]. */
    data class Cell(val component: String, val takes: List<String>) : PenpotParameterContent {
        override val layer: String = component
    }

    data class Icon(override val layer: String) : PenpotParameterContent

    data class Image(override val layer: String) : PenpotParameterContent

    /** If a layer is drawn. */
    data class Shown(override val layer: String) : PenpotParameterContent

    /** The state of the scroll of a row, which its copies can show at its end. */
    data class Scroll(override val layer: String) : PenpotParameterContent

    data class ListItems(override val layer: String) : PenpotParameterContent

    /** How each item of a list is drawn. */
    data class ListItem(override val layer: String) : PenpotParameterContent

    /** The modifier of each item of a list, whose copies give them other widths. */
    data class ItemModifier(override val layer: String) : PenpotParameterContent

    /** A [style] of a layer that its copies change for another token. */
    data class LayerStyle(override val layer: String, val style: PenpotLayerStyle) :
        PenpotParameterContent

    /**
     * The fraction of a progress track that its [fill] fills, as the design draws it. The track is
     * the whole component without a [layer].
     */
    data class Fraction(override val layer: String?, val fill: String) : PenpotParameterContent

    /** The most lines of a text, which a copy says with `@lines`. */
    data class MaxLines(override val layer: String) : PenpotParameterContent

    /** The message of the error of a field, which the variant of `@error` has. */
    data class Error(override val layer: String) : PenpotParameterContent

    /** What a clicked layer without words is for who can't see it, or the whole component. */
    data class AccessibleName(override val layer: String?) : PenpotParameterContent

    /** What a click on the layer [clicked] calls: it draws nothing, so it isn't its [layer]. */
    data class LayerClick(val clicked: String) : PenpotParameterContent {
        override val layer: String? = null
    }

    /** What another interaction calls, as a click on the whole component. */
    data object Callback : PenpotParameterContent {
        override val layer: String? = null
    }

    /** The characters of a code, whose design has them in its cells. */
    data object Code : PenpotParameterContent {
        override val layer: String? = null
    }

    /** If a password is shown, which its design says with bullets or with its text. */
    data object PasswordShown : PenpotParameterContent {
        override val layer: String? = null
    }

    /** What no layer of a copy gives, as `enabled` or the style of the root. */
    data object Other : PenpotParameterContent {
        override val layer: String? = null
    }
}
