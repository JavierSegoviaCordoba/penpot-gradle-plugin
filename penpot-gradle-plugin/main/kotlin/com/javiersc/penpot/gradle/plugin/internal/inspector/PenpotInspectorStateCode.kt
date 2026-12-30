package com.javiersc.penpot.gradle.plugin.internal.inspector

/** What the inspector is doing, and the keys that change it. */
internal object PenpotInspectorStateCode {

    val Code: String =
        """
        |import androidx.compose.runtime.ProvidableCompositionLocal
        |import androidx.compose.runtime.Stable
        |import androidx.compose.runtime.getValue
        |import androidx.compose.runtime.mutableStateOf
        |import androidx.compose.runtime.setValue
        |import androidx.compose.runtime.staticCompositionLocalOf
        |import androidx.compose.ui.geometry.Offset
        |import androidx.compose.ui.input.key.Key
        |import androidx.compose.ui.input.key.KeyEvent
        |import androidx.compose.ui.input.key.KeyEventType
        |import androidx.compose.ui.input.key.isAltPressed
        |import androidx.compose.ui.input.key.key
        |import androidx.compose.ui.input.key.type
        |
        |/** The inspector over the pieces of an app, null out of `PenpotInspector`. */
        |internal val LocalPenpotInspector: ProvidableCompositionLocal<PenpotInspectorState?> =
        |    staticCompositionLocalOf {
        |        null
        |    }
        |
        |internal enum class PenpotInspectorMode {
        |    /** Only its button. */
        |    Closed,
        |
        |    /** The menu with the screen, and the app is used as always. */
        |    Menu,
        |
        |    /** The clicks choose a component, and the app doesn't have them. */
        |    Inspecting,
        |}
        |
        |/** What the inspector shows. */
        |@Stable
        |internal class PenpotInspectorState {
        |
        |    val pieces: PenpotInspectedPieces = PenpotInspectedPieces()
        |
        |    var mode: PenpotInspectorMode by mutableStateOf(PenpotInspectorMode.Closed)
        |        private set
        |
        |    /** The component under the pointer. */
        |    var pointed: PenpotInspectedNode? by mutableStateOf(null)
        |        private set
        |
        |    /** The component that was clicked. */
        |    var chosen: PenpotInspectedNode? by mutableStateOf(null)
        |        private set
        |
        |    /** The issue that is being written. */
        |    var issue: PenpotIssue? by mutableStateOf(null)
        |        private set
        |
        |    /** The issue is open, or the clicks are of the inspector: it has the whole window. */
        |    val isOverApp: Boolean
        |        get() = mode == PenpotInspectorMode.Inspecting || issue != null
        |
        |    fun toggle() {
        |        val next: PenpotInspectorMode =
        |            if (mode == PenpotInspectorMode.Closed) PenpotInspectorMode.Menu
        |            else PenpotInspectorMode.Closed
        |        show(next)
        |    }
        |
        |    fun inspect() {
        |        show(PenpotInspectorMode.Inspecting)
        |    }
        |
        |    /** Closes the issue, or everything if there is none. */
        |    fun back() {
        |        if (issue != null) issue = null else show(PenpotInspectorMode.Closed)
        |    }
        |
        |    fun point(position: Offset?) {
        |        pointed = position?.let(pieces::componentAt)
        |    }
        |
        |    fun choose(position: Offset) {
        |        chosen = pieces.componentAt(position)
        |    }
        |
        |    /** [node] isn't drawn any more. */
        |    fun forget(node: PenpotInspectedNode) {
        |        pieces.remove(node)
        |        if (pointed === node) pointed = null
        |        if (chosen === node) chosen = null
        |    }
        |
        |    /** Starts the issue of the chosen component, or of the screen without one. */
        |    fun writeIssue() {
        |        issue =
        |            PenpotIssue(
        |                component = chosen?.piece as? PenpotInspectedComponent,
        |                screen = pieces.screen?.piece as? PenpotInspectedScreen,
        |            )
        |    }
        |
        |    /** Alt+I opens and closes it, and Escape closes what is open. */
        |    fun onKey(event: KeyEvent): Boolean {
        |        val isToggle: Boolean = event.key == Key.I && event.isAltPressed
        |        val isBack: Boolean = event.key == Key.Escape && mode != PenpotInspectorMode.Closed
        |        if (event.type == KeyEventType.KeyDown) {
        |            if (isToggle) toggle() else if (isBack) back()
        |        }
        |        return isToggle || isBack
        |    }
        |
        |    private fun show(next: PenpotInspectorMode) {
        |        mode = next
        |        pointed = null
        |        chosen = null
        |        issue = null
        |    }
        |}
        |"""
            .trimMargin()
}
