package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The sample of the screen [function], drawn with [widths]: [body] calls it, and [actions] is the
 * class of the clicks that its links run, null if none goes anywhere.
 */
internal class ScreenSample(
    val function: String,
    val widths: List<String>,
    val body: String,
    val actions: String?,
    /** The boards of its widths, as their references are drawn. */
    val boards: Map<String, PenpotScreenBoard>,
    /** The kind of each board of an overlay, by width, empty for a screen. */
    val kinds: Map<String, PenpotOverlayKind>,
    /** The imports of the screen, which the items of the lists of [body] need too. */
    val imports: Set<String>,
    /** If a click of it goes to another screen, or back. */
    val hasLinks: Boolean,
    /** The screens that it opens at a level under its own one: see [PenpotScreenParts]. */
    val details: Set<String>,
) {
    val isOverlay: Boolean = kinds.isNotEmpty()

    /** What its declarations start with, as `homeScreen`. */
    val variable: String = function.replaceFirstChar(Char::lowercaseChar)

    /** If the board of [width] is only a part of its window: a dialog, a menu or a panel. */
    fun isPartOfWindow(width: String): Boolean {
        val kind: PenpotOverlayKind = kinds[width] ?: return false
        return kind == PenpotOverlayKind.Dialog ||
            kind == PenpotOverlayKind.Menu ||
            kind.isAtSide(width)
    }
}

/** A link of the sample of the screen [from], in the boards of [widths]. */
internal data class ScreenGraphLink(
    val from: String,
    val text: String?,
    val to: String?,
    val widths: List<String>,
)

/**
 * What [PenpotScreenWriter.link] read of a click: if it says something or has a link, and the one
 * that it is.
 */
internal class ScreenClickInfo(val saysSomething: Boolean, val answer: PenpotClickAnswer?)

/** A parameter of a screen: a text, a value or a callback of a layer of a board. */
internal class ScreenLeaf(
    /** The names of the copies down to the layer, as `auth-log-in`, `passkey`. */
    val path: List<String>,
    /** The name of the parameter in its component, as `label` or `onClick`, or of the text. */
    val local: String,
    val type: String,
    /** The value of the design, for the samples, null if the design doesn't give it. */
    val sample: String?,
    /** The imports of [type]. */
    val imports: Set<String> = emptySet(),
    /** What it is, for the documentation of the screen, if it isn't a text nor a value. */
    val doc: String? = null,
    /** Its name says its layer always, as `monthState`, and not only between other ones. */
    val saysLayer: Boolean = false,
    /**
     * The layer of the component that is clicked, as `back`, or the list of a board whose items
     * are, null for the whole copy.
     */
    val clicked: String? = null,
    /** The app doesn't have to give it: null is what the design draws. */
    val isOptional: Boolean = false,
) {
    val key: String = (path + local).joinToString("/")

    /** The names of the copies down to the layer that is clicked, as `top-bar › back`. */
    val layers: List<String> = path + listOfNotNull(clicked)

    fun withSample(sample: String): ScreenLeaf =
        ScreenLeaf(path, local, type, sample, imports, doc, saysLayer, clicked)

    /** The one of a whole number, whose example is [sample]. */
    fun asNumber(sample: String): ScreenLeaf =
        ScreenLeaf(path, local, "Int", sample, doc = doc, saysLayer = saysLayer, clicked = clicked)

    fun withDoc(doc: String): ScreenLeaf =
        ScreenLeaf(path, local, type, sample, imports, doc, saysLayer, clicked)

    val isCallback: Boolean = local.startsWith("on") && local.getOrNull(2)?.isUpperCase() == true

    /** The name with the last [count] names of the path. */
    fun name(count: Int): String {
        val names: List<String> = path.takeLast(count)
        return if (isCallback) {
            "on" + names.joinToString("") { it.toPascalName() } + local.removePrefix("on")
        } else {
            (names + local).filter(String::isNotEmpty).joinToString(" ").toParameterName()
        }
    }
}

/** What a click of a copy does, as its design says. */
internal class ScreenClickAction(
    /** The names of the layers from the board down to the copy of the board clicked. */
    val layers: List<String>,
    /** The texts and the icons of what is clicked, by parameter, and where it links. */
    val texts: Map<String, String>,
    val icons: Map<String, String>,
    val link: PenpotClickLink?,
) {
    override fun toString(): String {
        val does: List<String> =
            texts.values.map { "says `$it`" } +
                icons.values.map { "draws `${it.substringAfterLast(".")}`" } +
                listOfNotNull(link?.let { "goes ${if (it.screen == null) "" else "to "}$it" })
        return "`${layers.takeLast(2).joinToString(" › ")}` ${does.joinToString(", ")}"
    }
}

/** Where a link is written, from the one that wins to the last one. */
internal enum class ScreenLinkOrigin {
    Prototype,
    Name,
    Main;

    companion object {
        fun of(link: JsonObject): ScreenLinkOrigin =
            when {
                PenpotScreenLinks.destination(link) == null -> Prototype
                link.flag(PenpotScreenLinks.OfMainKey) == true -> Main
                else -> Name
            }
    }
}
