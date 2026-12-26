package com.javiersc.penpot.gradle.plugin.internal

/**
 * The boards that are a state of another screen, as `Log in · Error [wide] @state`: the screen is
 * the name without its last part, or the one that `@state: Log in` says, and the state is the rest
 * of the name. A state is still generated as a screen of its own.
 */
internal object PenpotStates {

    /**
     * A state of a [screen], as the screen that [PenpotOverlayKind.screen] names, by its [name].
     */
    class State(
        /** The screen that it is a state of, as the keys of the boards name it. */
        val screen: String,
        /** The screen, as it is written in a `@navigate`, as `Log in`. */
        val screenName: String,
        /** The short name of the state, as `Error`: what a `@state` on a click says. */
        val name: String,
    )

    /**
     * The state that the board named [board], with the [marks] after its width, is, or null if it
     * isn't a state. A state with no screen in its name, as `Error`, has an empty [State.screen].
     */
    fun of(board: String, marks: List<String>): State? {
        val own: PenpotMarks = PenpotMarks.ofScreen(marks)
        if (!own.isState) return null
        val isOverlay: Boolean = PenpotOverlayKind.of(board) != null
        val plain: String = PenpotOverlayKind.withoutKind(board)
        val written: String = own.state?.takeIf(String::isNotBlank)?.trim().orEmpty()
        val screen: String = written.ifEmpty { plain.substringBeforeLast(Separator, "") }
        val name: String =
            if (screen.isEmpty()) plain
            else plain.removePrefix("$screen$Separator").takeIf { it != plain } ?: plain
        val key: String =
            when {
                screen.isEmpty() -> ""
                isOverlay -> PenpotOverlayKind.overlay(PenpotOverlayKind.withoutKind(screen))
                else -> screen
            }
        return State(screen = key, screenName = screen, name = name)
    }

    /** What the parts of the name of a screen are separated with. */
    private const val Separator: String = " · "
}
