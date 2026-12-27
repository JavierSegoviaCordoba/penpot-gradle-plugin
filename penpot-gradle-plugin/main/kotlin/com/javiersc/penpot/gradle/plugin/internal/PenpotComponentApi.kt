package com.javiersc.penpot.gradle.plugin.internal

/**
 * How the composable of a generated component is called: its parameters, as the generator declares
 * them, and the enum of each variant property. The screens call the components with it.
 */
internal data class PenpotComponentApi(
    /** The Penpot name of the component, as `Inputs / tag`. */
    val penpotName: String,
    val function: String,
    /**
     * The marks of the annotation of its main, which the marks in the name of a copy say over, as
     * `@text-field: multiline`.
     */
    val marks: PenpotMarks = PenpotMarks(null),
    /**
     * The most lines of the texts of each variant that the marks in their names say, by layer, as
     * `title`.
     */
    val lines: Map<Map<String, String>, Map<String, Int>> = emptyMap(),
    /** What its clicked layers are for who can't see them, by layer, as `minus`: see [marks]. */
    val accessibleNames: Map<String, String> = emptyMap(),
    /** The type parameters of its lists, as `T`. */
    val typeParameters: List<String>,
    val parameters: List<PenpotComponentParameter>,
    /** The composable of the icons, as `SampleIcon`. */
    val iconFunction: String,
    /**
     * The icons that the caller draws in the items of a list, by the item parameter and by layer,
     * with the arguments that the design gives them, as `tint`, null if it has no token. An item
     * that is an icon itself is the layer `""`.
     */
    val itemIcons: Map<String, Map<String, Map<String, String?>>>,
    /**
     * The arguments that the design gives the copies that are the items of a list, which the caller
     * draws, by the item parameter and by component, as `contentColor` of a link in a footer. Only
     * the ones that every copy of that component has with the same value.
     */
    val itemCopies: Map<String, Map<String, Map<String, PenpotItemArgument>>> = emptyMap(),
    /**
     * The colors that the slots of a variant don't give, as only the copies of others override
     * them, by its properties and by slot: its lambda takes them as `Color.Unspecified`.
     */
    val unspecified: Map<Map<String, String>, Map<String, Set<String>>> = emptyMap(),
    /** The enum of each variant property, by property name; the sealed ones are in [sealed]. */
    val variants: Map<String, PenpotComponentVariant>,
    /**
     * The sealed interface of each variant property whose values have different parameters, by
     * property name: its parameter in [parameters] takes the class of the value of the copy.
     */
    val sealed: Map<String, PenpotComponentSealed> = emptyMap(),
    /** It is clicked whole, so its copies have the effects of its click. */
    val isClicked: Boolean = false,
    /** What the effects of a click on it cover, or on a copy of it, by the properties. */
    val clickLooks: Map<Map<String, String>, PenpotClickEffects.Look> = emptyMap(),
    /** The variants that aren't clicked, by their properties, as the ones of a disabled row. */
    val unclicked: Set<Map<String, String>> = emptySet(),
    /** The variants of a checkbox or a switch that say if it is on. */
    val toggle: PenpotComponentToggle? = null,
    /** It is clicked, or a layer inside it. */
    val hasClicks: Boolean = false,
    /** A layer of it fills its width, which is its caller's: a copy that hugs it says its own. */
    val fillsWidth: Boolean = false,
    /** The composables of a component marked with `@calendar`, which take dates. */
    val calendar: PenpotCalendarApi? = null,
    /** The variants that a copy can have and the composable doesn't, as the ones of `@error`. */
    val states: PenpotComponentStates? = null,
)

/**
 * The [code] of an argument that the design gives a copy drawn by the caller, as `listOf(Shadow(…,
 * offset = DpOffset(…)))`, and the [imports] that it needs.
 */
internal data class PenpotItemArgument(val code: String, val imports: Set<String> = emptySet())

/** The variant [property] of a checkbox or a switch, with its values if it is [on] and [off]. */
internal data class PenpotComponentToggle(val property: String, val on: String, val off: String)

/** The enum of a variant property, and its entry for each value of Penpot. */
internal data class PenpotComponentVariant(val enum: String, val entries: Map<String, String>)

/**
 * A variant property whose values have different parameters, as `purpose`: a sealed interface, as
 * `CalendarDayPurpose`, with the class of each value of Penpot.
 */
internal data class PenpotComponentSealed(
    val type: String,
    val values: Map<String, PenpotComponentSealedValue>,
)

/**
 * The class of a value of a sealed variant property, as `CalendarDayPurpose.Status`, a `data
 * object` without [parameters], and the enum of each variant property that it holds.
 */
internal data class PenpotComponentSealedValue(
    val type: String,
    val parameters: List<PenpotComponentParameter>,
    val variants: Map<String, PenpotComponentVariant>,
) {
    val isObject: Boolean
        get() = parameters.isEmpty()
}

internal data class PenpotComponentParameter(
    val name: String,
    val type: String,
    val kind: Kind,
    /** What it is, as the documentation of the composable says, as "the text of `title`.". */
    val doc: String,
    val hasDefault: Boolean,
    /** The imports of [type], as `androidx.compose.ui.graphics.painter.Painter`. */
    val imports: Set<String> = emptySet(),
    /** Its default value, as `false`, or null without one. */
    val default: String? = null,
) {

    /** What the parameter gives to the composable, from its [kind] and its documentation. */
    val content: Content = Content.of(kind, doc, type)

    /** The layer or property of the component that it is, as `title` for "the text of `title`". */
    val layer: String? = content.regex?.find(doc)?.groupValues?.getOrNull(1)

    /** The style of its [layer] that it changes. */
    val layerStyle: PenpotLayerStyle? =
        if (content == Content.LayerStyle) PenpotLayerStyle.ofDoc(doc) else null

    /** Its name as the caller writes it, in backticks if it is a word of Kotlin, as `when`. */
    val argument: String = name.escapedKeyword()

    val isNullable: Boolean = type.trim().endsWith("?")

    /**
     * The parameters of a composable lambda, as `shape` of `@Composable (shape: Shape) -> Unit`,
     * also of an optional one, as `(@Composable (shape: Shape) -> Unit)?`.
     */
    val lambdaParameters: List<String> =
        if (!type.removePrefix("(").startsWith("@Composable")) emptyList()
        else
            type.substringAfter("@Composable (").substringBefore(") ->").split(",").mapNotNull {
                it.substringBefore(":").trim().takeIf(String::isNotEmpty)
            }

    /** A lambda for it that does nothing, as `{ _, _ -> }`. */
    val emptyLambda: String =
        if (lambdaParameters.size < 2) "{}"
        else lambdaParameters.joinToString(prefix = "{ ", postfix = " -> }") { "_" }

    /** The kinds of the generator: required ones, before `modifier`, and optional ones after it. */
    enum class Kind {
        Variant,
        Value,
        Click,
        Slot,
        OptionalLayer,
        Behavior,
        Style,
        OptionalSlot,
    }

    enum class Content(val regex: Regex?) {
        Variant(Regex("""^the `([^`]+)` variant""")),
        FieldText(Regex("""^the text of the field `([^`]+)`""")),
        /** The example of a field, which it only draws while it is empty. */
        Placeholder(Regex("""^the text of `([^`]+)`, shown while the field is empty""")),
        Text(Regex("""^the text of `([^`]+)`""")),
        Slot(Regex("""^the content of `([^`]+)`, a copy of""")),
        Icon(Regex("""^the icon of `([^`]+)`""")),
        Image(Regex("""^the image of `([^`]+)`""")),
        Shown(Regex("""^if `([^`]+)` is drawn""")),
        Cell(Regex("""^a cell, a copy of `([^`]+)`""")),
        /** The state of the scroll of a row, which its copies can show at its end. */
        Scroll(Regex("""^the scroll of (?:the )?`([^`]+)`""")),
        List(Regex("""^(?:the items of|an item of) the `([^`]+)` list""")),
        /** The modifier of each item of a list, whose copies give them other widths. */
        ItemModifier(Regex("""^the modifier of each item of the `([^`]+)` list""")),
        /** The words of the value of a field in another style: see [PenpotStyledValues]. */
        StyledTexts(Regex("""^the words of `([^`]+)` in the style of""")),
        /** A style of a layer that its copies change for another token: see [layerStyle]. */
        LayerStyle(
            Regex(
                """^the [a-z ]+ of `([^`]+)`, (?:or null for the one of the design|the design's by default)"""
            )
        ),
        /** The fraction of a progress track that its fill fills, as the design draws it. */
        Fraction(Regex("""^the fraction of (?:the track|`([^`]+)`) that `[^`]+` fills""")),
        /** The most lines of a text, which a copy says with `@lines`. */
        MaxLines(Regex("""^the most lines of `([^`]+)`""")),
        /** The characters of a code, whose design has them in its cells. */
        Code(Regex("""^the characters of the code""")),
        /** The message of the error of a field, which the variant of `@error` has. */
        Error(Regex("""^the message of the error that `([^`]+)` shows""")),
        /** If a password is shown, which its design says with bullets or with its text. */
        PasswordShown(Regex("""^if the text of the password is shown""")),
        /** What a clicked layer without words is for who can't see it, or the whole component. */
        AccessibleName(Regex("""^what (?:it|`([^`]+)`) is for who can't see it""")),
        Callback(null),
        Other(null);

        companion object {
            fun of(kind: Kind, doc: String, type: String): Content =
                entries.firstOrNull { it.regex?.containsMatchIn(doc) == true }
                    ?: when {
                        kind == Kind.Click -> Callback
                        "->" in type && !type.startsWith("@Composable") -> Callback
                        else -> Other
                    }
        }
    }
}

/** The parameter of a composable with its click. */
internal const val ClickCallback: String = "onClick"

internal val PenpotComponentApi.hasClick: Boolean
    get() = parameters.any { it.name == ClickCallback }
