package com.javiersc.penpot.gradle.plugin.internal

internal fun themeFail(message: String): Nothing = penpotFail(message)

/** What a Penpot token becomes in Compose. */
internal enum class ThemeKind(val kotlinType: String, val slots: Int = 1) {
    Color("Color", slots = 2),
    Dp("Dp"),
    Sp("TextUnit", slots = 2),
    FontWeight("FontWeight"),
    FontFamily("FontFamily"),
    TextUnit("TextUnit", slots = 2),
    Float("Float"),
    TextStyle("TextStyle"),
    Shadow("Shadow"),
    /** A shadow of several layers, the theme's `ShadowLayers` class, as `SampleShadowLayers`. */
    ShadowLayers("ShadowLayers"),
    TextDecoration("TextDecoration");

    companion object {
        fun of(type: String): ThemeKind? =
            when (type) {
                "color" -> Color
                "spacing",
                "sizing",
                "dimension",
                "borderRadius",
                "borderWidth" -> Dp
                "fontSizes" -> Sp
                "fontWeights" -> FontWeight
                "fontFamilies" -> FontFamily
                "letterSpacing",
                "lineHeights" -> TextUnit
                "opacity",
                "number",
                "rotation" -> Float
                "typography" -> TextStyle
                "shadow" -> Shadow
                "textDecoration" -> TextDecoration
                else -> null
            }
    }
}

/** The most slots of the parameters of a constructor in the JVM, see [ThemeKind.slots]. */
internal const val MaxSlots: Int = 255

/** The slots of `this`, and of the parameter that Kotlin adds with inline classes. */
internal const val OwnSlots: Int = 2

/** The group of the colors, and the ones of the selected text. */
internal const val ColorGroup: String = "color"
internal const val SelectionColor: String = "selection"
internal const val SelectionHandleColor: String = "selectionHandle"

/** A token as a theme sees it: the token Penpot resolves for that theme, and where it goes. */
internal data class ThemeToken(
    val token: PenpotToken,
    val kind: ThemeKind,
    val group: String,
    /** Its folders and its name, as `month.april.frame`. */
    val property: String,
) {
    /** The [property] as one name, as `monthAprilFrame`, which the slots of Material 3 compare. */
    val flatName: String = token.name.substringAfter(".").toCamelName().removeSurrounding("`")
}

/**
 * How to read a theme instance or a token value: its [name] alone, or a call if it depends on the
 * themes of [groups], the indexes of their groups, or on the font families.
 */
internal abstract class ThemeValue(val name: String, scope: ThemeScope) {
    val groups: List<Int> = scope.groups.sorted()
    val fonts: Boolean = scope.fonts
    val isFunction: Boolean = fonts || groups.isNotEmpty()
}

/** The instance of a token class for some themes, with the [arguments] of its constructor. */
internal class ThemeInstance(name: String, scope: ThemeScope, val arguments: String) :
    ThemeValue(name, scope)

/** The instances of a token class: [relevant] are the indexes of the groups that change it. */
internal data class ThemeClassInstances(
    val relevant: List<Int>,
    val instances: Map<List<PenpotTheme>, ThemeInstance>,
    /** The class of the instances. */
    val type: String,
    /** The instances of the folders inside it, which its ones read. */
    val inside: List<ThemeClassInstances>,
)

internal typealias ThemeTokenFolder = PenpotTokenFolder<ThemeKind>

/** A top-level token value, which reads the ones of [references] in its [expression]. */
internal class ThemeDeclaration(
    name: String,
    scope: ThemeScope,
    val visibility: String,
    val kind: ThemeKind,
    val expression: String,
) : ThemeValue(name, scope) {
    val references: List<ThemeDeclaration> = scope.references.toList()
}

/**
 * Where an expression is written: the themes it already knows, by the index of their group, and
 * what it reads, which are the parameters of its function.
 */
internal class ThemeScope(val fixed: Map<Int, PenpotTheme> = emptyMap()) {
    val groups: MutableSet<Int> = mutableSetOf()
    var fonts: Boolean = false
    val references: MutableSet<ThemeDeclaration> = linkedSetOf()

    fun add(other: ThemeScope) {
        groups += other.groups
        fonts = fonts || other.fonts
        references += other.references
    }
}

/** The parameter with the font families of the token values that need them. */
internal const val FontsParameter: String = "fonts"
