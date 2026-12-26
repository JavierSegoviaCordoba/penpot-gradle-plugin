package com.javiersc.penpot.gradle.plugin.internal

/**
 * Finds the space of the clicked layers of a flex [board], up to their neighbors and to the edges
 * of a board with a background.
 */
internal fun PenpotVariantWriter.markClickSpaces(board: PenpotShape) {
    if (board.layout != "flex") return
    fun distance(
        key: String,
        value: Double?,
        shape: PenpotShape = board,
    ): PenpotClickEffects.Distance =
        PenpotClickEffects.Distance(value ?: 0.0) {
            if (!shape.isSet(key, value ?: 0.0)) null
            else tokenReference(shape, shape.tokens[key], PenpotTokenKind.Dp, key)
        }
    fun margin(shape: PenpotShape): List<PenpotClickEffects.Distance> = MarginKeys.map {
        distance(it, shape.margin[it], shape)
    }
    val isVertical: Boolean = board.flexDirection.startsWith("column")
    val (gapKey: String, linesKey: String) =
        if (isVertical) "rowGap" to "columnGap" else "columnGap" to "rowGap"
    val flow: List<PenpotShape> = board.children.filterNot { it.isAbsolute }
    // What is left between the layers isn't known, unless one of them takes it all
    val isFilled: Boolean = flow.any {
        (if (isVertical) it.verticalSizing else it.horizontalSizing) == "fill"
    }
    val gap: PenpotClickEffects.Distance? =
        distance(gapKey, board.gap[gapKey]).takeIf {
            it.value > 0.0 || isFilled || !board.justifyContent.startsWith("space-")
        }
    flow.forEachIndexed { index, layer ->
        val main: PenpotComponent? = generator.componentsByName[layer.component]
        val kind: PenpotClickEffects.Kind =
            when {
                layer === visibilityLayer -> PenpotClickEffects.Kind.Circle
                main != null ->
                    if (generator.isClicked(main))
                        generator.clickLook(main, generator.variantOf(layer, main)).kind
                    else null
                layer.clicked != null -> generator.clickLook(counterparts(layer)).kind
                else -> null
            } ?: return@forEachIndexed
        fun neighbor(at: Int, side: Int): PenpotClickEffects.Neighbor? =
            flow.getOrNull(at)?.let {
                PenpotClickEffects.Neighbor(generator.hasClicks(it), margin(it)[side])
            }
        val spaces: List<Pair<String, String>> =
            PenpotClickEffects.spaces(
                PenpotClickEffects.Clicked(kind, layer.width, layer.height),
                PenpotClickEffects.Place(
                    isVertical = isVertical,
                    before = neighbor(index - 1, if (isVertical) 2 else 1),
                    after = neighbor(index + 1, if (isVertical) 0 else 3),
                    gap = gap,
                    lines =
                        distance(linesKey, board.gap[linesKey]).takeIf {
                            board.wrap == "wrap"
                        },
                    padding =
                        PaddingKeys.map { distance(it, board.padding[it]) }
                            .takeIf {
                                board.fills.isNotEmpty() || board.strokes.isNotEmpty()
                            },
                    margin = margin(layer),
                ),
            )
        if (spaces.isEmpty()) return@forEachIndexed
        if (spaces.any { it.second == "0.dp" }) writing.imports += PenpotComponentImports.Dp
        clickSpaces[layer] =
            Call(
                PenpotClickEffects.space(generator.themePrefix),
                spaces.map { (side, code) -> Arg(side, code) },
            )
    }
}
