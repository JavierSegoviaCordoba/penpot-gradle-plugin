package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The boards that are a state of another screen. It is still generated as a screen of its own. */
internal object PenpotStates {

    /**
     * A state of a [screen], as the screen that [PenpotOverlayKind.screen] names, by its [name].
     */
    class State(
        /** The screen that it is a state of, as the keys of the boards name it. */
        val screen: String,
        /** The screen, as the design writes it, as `Log in`. */
        val screenName: String,
        /** The short name of the state, as `Error`. */
        val name: String,
    )

    /** The state that the [board] of the screens file is, or null if it isn't one. */
    fun of(board: JsonObject): State? {
        val state: PenpotScreenFact.State = board.facts.state ?: return null
        val isOverlay: Boolean = PenpotOverlayKind.of(board.string("screen").orEmpty()) != null
        val key: String =
            if (isOverlay && state.screen.isNotEmpty())
                PenpotOverlayKind.overlay(PenpotOverlayKind.withoutKind(state.screen))
            else state.screen
        return State(screen = key, screenName = state.screen, name = state.name)
    }
}
