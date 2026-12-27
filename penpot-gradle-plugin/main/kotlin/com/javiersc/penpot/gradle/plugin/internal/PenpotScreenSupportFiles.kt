package com.javiersc.penpot.gradle.plugin.internal

/** The file of the box that takes the place of a layer with a fault. */
internal fun PenpotScreensGenerator.faultFile(): String =
    PenpotFaultBox.file(FaultFunction, packageName, "internal", PenpotBaseText.function(prefix))

/** The file of `penpotScreenSideBorder`, which the screens and the items of the samples use. */
internal fun PenpotScreensGenerator.sideBorderFile(): String = buildString {
    appendLine("// Generated from the Penpot screens. Do not edit it.")
    appendLine()
    appendLine("package $packageName")
    appendLine()
    PenpotSideBorder.Imports.forEach { appendLine("import $it") }
    appendLine()
    append(PenpotSideBorder.modifier("penpotScreenSideBorder", "internal"))
}

/** The file of `PenpotScreenMinimumGap`, which the screens and the items of the samples use. */
internal fun PenpotScreensGenerator.minimumGapFile(): String =
    """
    |// Generated from the Penpot screens. Do not edit it.
    |
    |package $packageName
    |
    |import androidx.compose.foundation.layout.Arrangement
    |import androidx.compose.ui.unit.Dp
    |
    |/** Spreads the layers as [arrangement], with [spacing] as the minimum gap, as Penpot. */
    |internal data class PenpotScreenMinimumGap(
    |    val arrangement: Arrangement.HorizontalOrVertical,
    |    override val spacing: Dp,
    |) : Arrangement.HorizontalOrVertical by arrangement
    |"""
        .trimMargin()

/**
 * The file of `PenpotScreenBars`, which pins bars over the content of a screen, as a Scaffold does,
 * and gives their heights to the content as its padding.
 */
internal fun PenpotScreensGenerator.barsFile(): String =
    """
    |// Generated from the Penpot screens. Do not edit it.
    |
    |package $packageName
    |
    |import androidx.compose.foundation.layout.PaddingValues
    |import androidx.compose.foundation.layout.WindowInsets
    |import androidx.compose.foundation.layout.navigationBars
    |import androidx.compose.foundation.layout.statusBars
    |import androidx.compose.runtime.Composable
    |import androidx.compose.ui.Modifier
    |import androidx.compose.ui.layout.Placeable
    |import androidx.compose.ui.layout.SubcomposeLayout
    |import androidx.compose.ui.unit.Constraints
    |
    |/**
    | * A screen with bars pinned over its [content], as a Scaffold: [topBar] at the top, under the
    | * status bar if [belowStatusBar], and [bottomBar] at the bottom, over the navigation bar if
    | * [aboveNavigationBar]. The content fills the screen, and takes the heights of the bars as the
    | * padding that keeps its layers out from under them when it doesn't scroll.
    | */
    |@Composable
    |internal fun PenpotScreenBars(
    |    modifier: Modifier,
    |    topBar: @Composable () -> Unit,
    |    bottomBar: @Composable () -> Unit,
    |    belowStatusBar: Boolean,
    |    aboveNavigationBar: Boolean,
    |    content: @Composable (bars: PaddingValues) -> Unit,
    |) {
    |    val statusBars: WindowInsets = WindowInsets.statusBars
    |    val navigationBars: WindowInsets = WindowInsets.navigationBars
    |    SubcomposeLayout(modifier = modifier) { constraints ->
    |        val loose: Constraints = constraints.copy(minWidth = 0, minHeight = 0)
    |        val top: List<Placeable> = subcompose(PenpotScreenSlot.Top, topBar).map { it.measure(loose) }
    |        val bottom: List<Placeable> =
    |            subcompose(PenpotScreenSlot.Bottom, bottomBar).map { it.measure(loose) }
    |        val topInset: Int = if (belowStatusBar) statusBars.getTop(this) else 0
    |        val bottomInset: Int = if (aboveNavigationBar) navigationBars.getBottom(this) else 0
    |        val bars =
    |            PaddingValues(
    |                top = (top.maxOfOrNull { it.height } ?: 0).toDp(),
    |                bottom = (bottom.maxOfOrNull { it.height } ?: 0).toDp(),
    |            )
    |        val body: List<Placeable> =
    |            subcompose(PenpotScreenSlot.Content) { content(bars) }.map { it.measure(constraints) }
    |        val width: Int = body.maxOfOrNull { it.width } ?: constraints.minWidth
    |        val height: Int = body.maxOfOrNull { it.height } ?: constraints.minHeight
    |        layout(width = width, height = height) {
    |            body.forEach { it.place(x = 0, y = 0) }
    |            top.forEach { it.place(x = 0, y = topInset) }
    |            bottom.forEach { it.place(x = 0, y = height - bottomInset - it.height) }
    |        }
    |    }
    |}
    |
    |/** The slots of [PenpotScreenBars]. */
    |private enum class PenpotScreenSlot {
    |    Top,
    |    Bottom,
    |    Content,
    |}
    |"""
        .trimMargin()

/** The [board] of a sample, drawn at [scale]; [dialog] if it is the dialog of an overlay. */
internal fun PenpotScreensGenerator.boardCode(
    board: PenpotScreenBoard,
    scale: Double,
    dialog: Boolean,
): String {
    val (width: Int, height: Int) = board.pixels(scale)
    return "PenpotScreenBoard(width = $width, height = $height, scale = ${scale.toFloat()}f, " +
        "statusBar = ${board.statusBar}, navigationBar = ${board.navigationBar}, " +
        "reference = \"${PenpotScreenReferences.path(board.width, board.function)}\"" +
        (if (dialog) ", dialog = true" else "") +
        (board.focusedField?.let { ", focusedField = $it" }.orEmpty()) +
        (if (board.drawsCursor) ", drawsCursor = true" else "") +
        (board.glow?.let { ", glow = Color(0xFF${it.removePrefix("#").uppercase()})" }.orEmpty()) +
        ")"
}
