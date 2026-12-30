package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The pieces of the design that the app draws now. */
internal object PenpotInspectedPiecesCode {

    val Code: String =
        """
        |import androidx.compose.runtime.mutableStateSetOf
        |import androidx.compose.runtime.snapshots.SnapshotStateSet
        |import androidx.compose.ui.geometry.Offset
        |import androidx.compose.ui.layout.LayoutCoordinates
        |
        |/** The pieces that are drawn now, which [penpotInspected] tells. */
        |internal class PenpotInspectedPieces {
        |
        |    private val nodes: SnapshotStateSet<PenpotInspectedNode> = mutableStateSetOf()
        |
        |    private var lastOrder: Int = 0
        |
        |    fun add(node: PenpotInspectedNode) {
        |        node.order = ++lastOrder
        |        nodes += node
        |    }
        |
        |    fun remove(node: PenpotInspectedNode) {
        |        nodes -= node
        |    }
        |
        |    /** The screen that a person sees: the overlay that opened last, or the last screen. */
        |    val screen: PenpotInspectedNode?
        |        get() =
        |            nodes
        |                .filter { it.piece is PenpotInspectedScreen }
        |                .maxWithOrNull(
        |                    compareBy<PenpotInspectedNode> {
        |                            (it.piece as? PenpotInspectedScreen)?.isOverlay == true
        |                        }
        |                        .thenBy { it.order }
        |                )
        |
        |    /** The root of the layer of the window that opened last, as the one of a dialog. */
        |    val layer: LayoutCoordinates?
        |        get() =
        |            nodes
        |                .filter { it.layer != null }
        |                .groupBy { it.layer }
        |                .maxByOrNull { (_, inLayer) -> inLayer.minOf { it.order } }
        |                ?.key
        |
        |    /** How many different components [screen] draws. */
        |    fun componentsOf(screen: PenpotInspectedNode): Int =
        |        nodes
        |            .filter { it.piece is PenpotInspectedComponent && it.screen() === screen }
        |            .distinctBy { it.piece }
        |            .size
        |
        |    /**
        |     * The smallest component that has [position], of the window, inside. What a dialog covers isn't
        |     * under the pointer.
        |     */
        |    fun componentAt(position: Offset): PenpotInspectedNode? {
        |        nodes.forEach(PenpotInspectedNode::locate)
        |        val top: LayoutCoordinates? = layer
        |        val (over: List<PenpotInspectedNode>, under: List<PenpotInspectedNode>) =
        |            nodes.filter { position in it.bounds }.partition { it.layer === top }
        |        return over
        |            .ifEmpty { under }
        |            .filter { it.piece is PenpotInspectedComponent }
        |            .minWithOrNull(
        |                // Of two as large as each other, the one inside
        |                compareBy<PenpotInspectedNode> { it.bounds.width * it.bounds.height }
        |                    .thenByDescending { it.order }
        |            )
        |    }
        |}
        |"""
            .trimMargin()
}
