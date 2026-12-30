package com.javiersc.penpot.gradle.plugin.internal

/** A composable, and the components whose generated code it [uses], as the enum of a cell. */
internal data class Generated(
    val functionName: String,
    val content: String,
    val api: PenpotComponentApi,
    val uses: Set<String>,
    val hasIcon: Boolean,
    /** It uses the effects of [PenpotClickEffects]. */
    val hasClick: Boolean,
    val sharedFiles: Set<PenpotSharedFile>,
    val official: PenpotOfficialComponent?,
)

/**
 * A Kotlin argument, positional when [name] is null. Its value is a [call] when the variants can
 * share a part of it, as `type.body.copy(color = …)` with a color for each variant.
 */
internal data class Arg(
    val name: String?,
    val value: String = "",
    val call: Call? = null,
    /** Its [value] is a lambda without parameters, as `{ Modifier }`. */
    val isLambda: Boolean = false,
)

/** The value of the design of a parameter, as `{ Modifier }`, which can be a lambda. */
internal data class ParamDefault(val code: String, val isLambda: Boolean = false)

/**
 * A call in the generated code: a layout with its [children], a text, an image, a slot... The
 * [modifiers] are calls too, chained on `Modifier` (or on the `modifier` parameter at the root).
 */
internal data class Call(
    val function: String,
    val arguments: List<Arg> = emptyList(),
    val modifiers: List<Call> = emptyList(),
    val children: List<Call>? = null,
    /** The parameters of the lambda of the [children], as `index`. */
    val lambda: List<String> = emptyList(),
    /** Each argument is in its own line, for a call inside another one. */
    val isBlock: Boolean = false,
)

internal enum class ParamKind {
    Variant,
    Value,
    Click,
    Slot,
    /**
     * A layer that a copy of the component hides, after `modifier`: what it shows, or null, the
     * default, without it; or if it is drawn, when nothing else says what it shows.
     */
    OptionalLayer,
    /**
     * How a click or a text field behaves, as `enabled`, after `modifier`, with the default of
     * Compose as [Param.default].
     */
    Behavior,
    /**
     * A style, after `modifier`, with the design's value as [Param.default]: of the root, the
     * weights of the `fr` columns of a grid, or the fraction of a progress track.
     */
    Style,
    /**
     * A layer marked as a slot, as `value()`, after the style, with the design's content as
     * [Param.default].
     */
    OptionalSlot,
}

/**
 * A parameter of the composable; [list] is the list it belongs to, for its type parameter, and
 * [default] its default value, as the design's style for a [ParamKind.Style]. The [content] says
 * what it is to the rest of the generator, and the [doc] to people.
 */
internal data class Param(
    val name: String,
    val type: String,
    val kind: ParamKind,
    val content: PenpotParameterContent,
    val doc: String,
    val list: String? = null,
    val default: String? = null,
    /** The [default] of a style that all the variants share, null if it changes with them. */
    val sharedDefault: PenpotCode? = null,
)

/**
 * A variant property whose values have different parameters, as `purpose=events|status`: a sealed
 * interface, with a class for each value that holds what only its variants have.
 */
internal class SealedProperty(
    val property: String,
    /** The sealed interface, as `CalendarDayPurpose`. */
    val type: String,
    val values: List<SealedValue>,
) {
    /** The value of the variant at [index] of the component. */
    fun valueAt(index: Int): SealedValue = values.first { index in it.indices }
}

/** A value of a [SealedProperty], as `status`, and the variants that have it. */
internal class SealedValue(
    val value: String,
    /** Its class, as `CalendarDayPurpose.Status`. */
    val type: String,
    /** The indexes of its variants among the ones of the component. */
    val indices: List<Int>,
    val variants: List<PenpotVariant>,
    /** The other variant properties that change among its variants, the ones of the `when`. */
    val properties: List<String>,
    /** The ones of [properties] that only change in some values: fields of its class. */
    val nested: List<String>,
    /** The enum of each one of [properties], as `CalendarDayState`. */
    val enums: Map<String, String>,
    /** The parameters of the layers that only some values have, which its class holds. */
    val params: Set<String>,
) {
    /** It holds nothing, so it is a `data object`. */
    val isObject: Boolean
        get() = nested.isEmpty() && params.isEmpty()
}

/**
 * A style parameter of a component's root, and the Penpot style group a copy overrides it with, or
 * the color of the layer named [layer], which a copy overrides.
 */
internal data class StyleParam(
    val name: String,
    val type: String,
    val group: String?,
    val layer: String? = null,
) {
    /** What it gives to the component: the style of its [layer], if it is of one. */
    val content: PenpotParameterContent =
        when {
            layer == null -> PenpotParameterContent.Other
            type == "Color" -> PenpotParameterContent.LayerStyle(layer, PenpotLayerStyle.Color)
            else -> PenpotParameterContent.LayerStyle(layer, PenpotLayerStyle.Padding)
        }
}

internal fun Call.sameShape(other: Call): Boolean =
    function == other.function &&
        arguments.map { it.name } == other.arguments.map { it.name } &&
        modifiers.size == other.modifiers.size &&
        modifiers.zip(other.modifiers).all { (a, b) -> a.sameShape(b) } &&
        (children == null) == (other.children == null) &&
        children.orEmpty().size == other.children.orEmpty().size &&
        children.orEmpty().zip(other.children.orEmpty()).all { (a, b) -> a.sameShape(b) }

internal fun Arg.text(): String = call?.inline() ?: value

internal fun Arg.inline(): String = if (name == null) text() else "$name = ${text()}"

internal fun Call.inline(): String =
    if (!isBlock) "$function(${arguments.joinToString { it.inline() }})"
    else
        buildString {
            appendLine()
            appendLine("    $function(")
            arguments.forEach { appendLine("        ${it.inline()},") }
            appendLine("    )")
        }
