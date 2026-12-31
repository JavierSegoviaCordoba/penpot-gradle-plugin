package com.javiersc.penpot.gradle.plugin.internal

/**
 * What a clicked layer that has no words is for who can't see it, as `Previous day` for an arrow:
 * the design says it, and else it is the name of the layer.
 */
internal object PenpotAccessibleNames {

    /** The modifier of the generated components that says it. */
    const val Function: String = "accessibleName"

    val Helper: String =
        """
        |/** What the layer is for who can't see it, if it has no words that say it. */
        |private fun Modifier.accessibleName(name: String?): Modifier =
        |    if (name == null) this else semantics { contentDescription = name }
        |"""
            .trimMargin()

    val Imports: List<String> =
        listOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.semantics.contentDescription",
            "androidx.compose.ui.semantics.semantics",
        )

    /** The names that only say what a thing looks like, or that it is clicked. */
    private val Meaningless: Set<String> =
        setOf("button", "click", "icon", "icon button", "round button", "root", "slot", "action")

    /** The parameter of a clicked [layer] of a component, or of the whole component. */
    fun parameter(layer: String?): String =
        if (layer == null) "contentDescription" else "$layer content description"

    fun doc(layer: String?): String =
        "what ${if (layer == null) "it" else "`${layer.trim()}`"} is for who can't see it, or null " +
            "if its words say it."

    /** If one of the [texts] that a copy shows says what it is. */
    fun sayIt(texts: List<String>): Boolean = texts.any { it.any(Char::isLetter) }

    /** What the design says of the layers inside the [roots] of a component, by their name. */
    fun of(roots: List<PenpotShape>): Map<String, String> = buildMap {
        fun visit(layer: PenpotShape) {
            // The name of a copy says what the copy is, but the one of an icon is of its click
            if (layer.component == null || layer.componentKind == PenpotComponentKind.Icon) {
                layer.facts.accessibleName?.let {
                    putIfAbsent(layer.name.trim(), it)
                }
            }
            // The layers of a copy are of its component
            if (layer.component == null) layer.children.forEach(::visit)
        }
        roots.flatMap { it.children }.forEach(::visit)
    }

    /**
     * What the [name] of a layer says, as `Previous day` for `previous-day`, or null if it says
     * nothing, as `icon-button` or the name of its [component].
     */
    fun ofLayer(name: String, component: String?): String? {
        fun String.said(): String =
            substringAfterLast(" / ").words().joinToString(" ") { it.lowercase() }
        val said: String = name.said()
        val isMeaningless: Boolean =
            said in Meaningless || said == component?.said() || said.none(Char::isLetter)
        return if (isMeaningless) null else said.replaceFirstChar(Char::uppercaseChar)
    }

    /**
     * What a click that goes somewhere says, by its [action] in the prototype: the last part of the
     * name of its [screen], as `Record payment` for `Payments · Record payment (dialog)`, `Back` or
     * `Close`. Null if it goes nowhere.
     */
    fun ofLink(action: String?, screen: String?): String? =
        when (action) {
            "navigate",
            "open-overlay",
            "toggle-overlay" ->
                screen
                    ?.let(PenpotOverlayKind::withoutKind)
                    ?.split(ScreenSeparator)
                    ?.last()
                    ?.trim()
                    ?.takeIf { it.any(Char::isLetter) }
            "back" -> "Back"
            "close-overlay" -> "Close"
            else -> null
        }

    /** What separates the parts of the name of a screen, as in `Payments · Record payment`. */
    private val ScreenSeparator: Regex = Regex("""\s[·•\-–—/›>|]\s""")
}
