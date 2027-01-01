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
                PenpotClickEffects.Neighbor(
                    hasClicks = generator.hasClicks(it),
                    margin = margin(it)[side],
                    // Not the number of a stepper, which is only as wide as its text
                    isField =
                        (it === valueLayer || it === placeholderLayer) &&
                            it.horizontalSizing == "fill",
                )
            }
        // In the middle of a board that is larger, there is more free than its padding
        val (vertical: PenpotClickEffects.Distance?, horizontal: PenpotClickEffects.Distance?) =
            listOf(true, false).map { centeredSpace(board, layer, isVertical = it) }
        val spaces: List<Pair<String, PenpotCode>> =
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
                        PaddingKeys.mapIndexed { side, key ->
                                (if (side % 2 == 0) vertical else horizontal)
                                    ?: distance(key, board.padding[key])
                            }
                            .takeIf {
                                board.fills.isNotEmpty() || board.strokes.isNotEmpty()
                            },
                    margin = margin(layer),
                ),
            )
        if (spaces.isEmpty()) return@forEachIndexed
        spaces.forEach { (_, space) -> writing.imports += space.imports }
        clickSpaces[layer] =
            Call(
                PenpotClickEffects.space(generator.themePrefix),
                spaces.map { (side, code) -> Arg(side, code.code) },
            )
    }
}
