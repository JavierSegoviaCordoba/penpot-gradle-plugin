package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The modifier that tells the inspector where a piece of the design is drawn. */
internal object PenpotInspectedNodeCode {

    val Code: String =
        """
        |import androidx.compose.runtime.getValue
        |import androidx.compose.runtime.mutableStateOf
        |import androidx.compose.runtime.setValue
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.geometry.Rect
        |import androidx.compose.ui.input.key.KeyEvent
        |import androidx.compose.ui.input.key.KeyInputModifierNode
        |import androidx.compose.ui.layout.LayoutCoordinates
        |import androidx.compose.ui.layout.boundsInWindow
        |import androidx.compose.ui.layout.findRootCoordinates
        |import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
        |import androidx.compose.ui.node.GlobalPositionAwareModifierNode
        |import androidx.compose.ui.node.ModifierNodeElement
        |import androidx.compose.ui.node.TraversableNode
        |import androidx.compose.ui.node.currentValueOf
        |import androidx.compose.ui.node.traverseAncestors
        |
        |/** Tells the inspector that this layer, without the margins before it, is the root of [piece]. */
        |internal fun Modifier.penpotInspected(piece: PenpotInspectedPiece): Modifier =
        |    this then PenpotInspectedElement(piece)
        |
        |private data class PenpotInspectedElement(val piece: PenpotInspectedPiece) :
        |    ModifierNodeElement<PenpotInspectedNode>() {
        |    override fun create(): PenpotInspectedNode = PenpotInspectedNode(piece)
        |
        |    override fun update(node: PenpotInspectedNode) {
        |        node.piece = piece
        |    }
        |}
        |
        |/** A [piece] that is drawn. Out of `PenpotInspector` it does nothing. */
        |internal class PenpotInspectedNode(var piece: PenpotInspectedPiece) :
        |    Modifier.Node(),
        |    CompositionLocalConsumerModifierNode,
        |    GlobalPositionAwareModifierNode,
        |    KeyInputModifierNode,
        |    TraversableNode {
        |
        |    override val traverseKey: Any = PenpotInspectedPieces::class
        |
        |    /** The ones that are drawn later have a greater one. */
        |    var order: Int = 0
        |
        |    /** The root of its layer of the window. */
        |    var layer: LayoutCoordinates? by mutableStateOf(null)
        |        private set
        |
        |    /** What is seen of it, in the window, the last time that it was looked for. */
        |    var bounds: Rect by mutableStateOf(Rect.Zero)
        |        private set
        |
        |    private var inspector: PenpotInspectorState? = null
        |
        |    private var coordinates: LayoutCoordinates? = null
        |
        |    override fun onAttach() {
        |        inspector = currentValueOf(LocalPenpotInspector)
        |        inspector?.pieces?.add(this)
        |    }
        |
        |    override fun onDetach() {
        |        inspector?.forget(this)
        |        inspector = null
        |        coordinates = null
        |        layer = null
        |    }
        |
        |    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        |        val inspector: PenpotInspectorState = inspector ?: return
        |        this.coordinates = coordinates
        |        layer = coordinates.findRootCoordinates()
        |        if (inspector.mode == PenpotInspectorMode.Inspecting) locate()
        |    }
        |
        |    fun locate() {
        |        bounds = coordinates?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero
        |    }
        |
        |    /** The screen that it is in, or null out of the ones of the design. */
        |    fun screen(): PenpotInspectedNode? {
        |        var screen: PenpotInspectedNode? = null
        |        traverseAncestors { node ->
        |            if (node.piece is PenpotInspectedScreen) screen = node
        |            screen == null
        |        }
        |        return screen
        |    }
        |
        |    // A dialog has the keys of the window, so they don't arrive to the root of the app
        |    override fun onPreKeyEvent(event: KeyEvent): Boolean = inspector?.onKey(event) == true
        |
        |    override fun onKeyEvent(event: KeyEvent): Boolean = false
        |}
        |"""
            .trimMargin()
}
