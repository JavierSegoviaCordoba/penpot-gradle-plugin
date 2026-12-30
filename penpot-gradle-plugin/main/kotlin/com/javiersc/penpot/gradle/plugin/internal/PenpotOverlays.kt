package com.javiersc.penpot.gradle.plugin.internal

/**
 * The kind of an overlay, a board that opens over a screen, which its name says with a suffix, as
 * `Share (dialog)`: a dialog where the screens are wide, a sheet from the bottom where they are
 * narrow, a drawer from the start side where they are narrow, which the wide screens have inline, a
 * panel, as high as the window at its end side where the screens are wide and as big as the window
 * where they are narrow, or a menu, next to the layer that opens it.
 */
internal enum class PenpotOverlayKind(
    /** The suffix of the name of its boards, as `dialog` for `Share (dialog)`. */
    val suffix: String,
    /** The widths that its boards can have. */
    val widths: Set<String>,
) {
    Dialog(suffix = "dialog", widths = setOf("wide")),
    Sheet(suffix = "sheet", widths = setOf("narrow")),
    Drawer(suffix = "drawer", widths = setOf("narrow")),
    Panel(suffix = "panel", widths = setOf("narrow", "wide")),
    Menu(suffix = "menu", widths = setOf("narrow", "wide"));

    /** If its board of [width] is at a side of the window, and not as wide as it. */
    fun isAtSide(width: String): Boolean = this == Panel && width == "wide"

    companion object {
        private val Suffix: Regex =
            Regex("""^(.*?)\s*\((${entries.joinToString("|") { it.suffix }})\)$""")

        /** The name of an overlay without its kind, and its kind, or null for a screen. */
        fun of(name: String): Pair<String, PenpotOverlayKind>? {
            val match: MatchResult = Suffix.find(name.trim()) ?: return null
            val kind: PenpotOverlayKind = entries.first { it.suffix == match.groupValues[2] }
            return match.groupValues[1] to kind
        }

        /**
         * The screen that a board of [name] draws: itself, or for an overlay its name without its
         * kind and with `(overlay)`, so `Share (dialog)` and `Share (sheet)` are one overlay.
         */
        fun screen(name: String): String =
            of(name)?.let { (base: String, _) -> overlay(base) } ?: name

        /** The overlay [name], without its kind, as [screen] gives it. */
        fun overlay(name: String): String = "$name ($OverlaySuffix)"

        /** The name of the screen [screen], as [screen] gives it, as a person says it. */
        fun title(screen: String): String = screen.removeSuffix(" ($OverlaySuffix)")

        /** The name of a board without its kind, if it is an overlay. */
        fun withoutKind(name: String): String = of(name)?.first ?: name

        /** What to do with a link to [screen], as [screen] gives it, whose boards have no width. */
        fun unnamed(screen: String): String {
            if (!isOverlay(screen)) {
                return "the board `$screen`, which isn't a screen: name it as `$screen [narrow]` or `[wide]`, or link a screen"
            }
            val name: String = screen.removeSuffix(" ($OverlaySuffix)")
            return "the overlay `$name`, whose boards have no suffix of a width: name them as `$name (dialog) [wide]` and `$name (sheet) [narrow]`, or link a screen"
        }

        /** If [screen], as [screen] gives it, is an overlay. */
        fun isOverlay(screen: String): Boolean = screen.endsWith(" ($OverlaySuffix)")

        /**
         * The composable of the screen [screen], as [screen] gives it: `SettingsScreen` for
         * `Settings`, and `ShareOverlay` for the overlay `Share`.
         */
        fun function(screen: String): String =
            if (isOverlay(screen))
                "${screen.removeSuffix(" ($OverlaySuffix)").toPascalName()}Overlay"
            else "${screen.toPascalName()}Screen"

        /**
         * The name of the board of [width] of the screen [screen], as [screen] gives it: the
         * screen, or for an overlay the one of its kind at that width, as `Share (sheet)`; the
         * drawer and the panel are the ones of [kinds] that the overlay has.
         */
        fun boardName(screen: String, width: String, kinds: Set<PenpotOverlayKind>): String {
            if (!isOverlay(screen)) return screen
            val kind: PenpotOverlayKind =
                kinds.firstOrNull { width in it.widths } ?: entries.first { width in it.widths }
            return "${screen.removeSuffix(" ($OverlaySuffix)")} (${kind.suffix})"
        }

        private const val OverlaySuffix: String = "overlay"
    }
}
