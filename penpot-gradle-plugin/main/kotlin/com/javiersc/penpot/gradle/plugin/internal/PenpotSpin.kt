package com.javiersc.penpot.gradle.plugin.internal

/** What turns forever, as the ring of something that is loading, from its mark `@spin`. */
internal object PenpotSpin {

    /** The modifier of a layer that turns. */
    const val Modifier: String = "spin()"

    /**
     * The helper of the generated files that turns a layer. It stops with the animations of the
     * system, and in the tests, which wait for the others to end. Its classes have the name of the
     * [function] of the file, as private classes of a package can't share a name.
     */
    fun helper(function: String): String =
        Spin.replace("SpinElement", "${function}SpinElement")
            .replace("SpinNode", "${function}SpinNode")

    private val Spin: String =
        """
        |/** Turns the layer around its center, unless the system has no animations, as `@spin` says. */
        |private fun Modifier.spin(): Modifier = this then SpinElement
        |
        |private data object SpinElement : ModifierNodeElement<SpinNode>() {
        |    override fun create(): SpinNode = SpinNode()
        |
        |    override fun update(node: SpinNode) = Unit
        |}
        |
        |private class SpinNode : Modifier.Node(), DrawModifierNode {
        |
        |    private var degrees: Float by mutableFloatStateOf(0f)
        |
        |    override fun onAttach() {
        |        coroutineScope.launch {
        |            val scale: Float = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        |            if (scale == 0f) return@launch
        |            val turn: Float = SpinMillis * scale
        |            val start: Long = withInfiniteAnimationFrameMillis { it }
        |            while (true) {
        |                withInfiniteAnimationFrameMillis { degrees = (it - start) % turn / turn * 360f }
        |            }
        |        }
        |    }
        |
        |    override fun ContentDrawScope.draw() {
        |        rotate(degrees) { this@draw.drawContent() }
        |    }
        |}
        |
        |/** How long a turn takes. */
        |private const val SpinMillis: Int = 1_000
        |"""
            .trimMargin()

    val SpinImports: Set<String> =
        setOf(
            "androidx.compose.animation.core.withInfiniteAnimationFrameMillis",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.mutableFloatStateOf",
            "androidx.compose.runtime.setValue",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.MotionDurationScale",
            "androidx.compose.ui.graphics.drawscope.ContentDrawScope",
            "androidx.compose.ui.graphics.drawscope.rotate",
            "androidx.compose.ui.node.DrawModifierNode",
            "androidx.compose.ui.node.ModifierNodeElement",
            "kotlinx.coroutines.launch",
        )
}
