package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** [node] has a click, in a copy inside it too. */
internal fun PenpotScreenWriter.hasClicks(node: JsonObject): Boolean {
    val component: String? = node.child("copy")?.string("component")
    return if (component != null) generator.apis[component]?.hasClicks == true
    else node.objects("children").any(::hasClicks)
}

/** The variant of the [copy] of [api] isn't clicked. */
internal fun PenpotScreenWriter.isUnclicked(api: PenpotComponentApi, copy: JsonObject): Boolean {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return api.unclicked.any { variant ->
        variant.keys == properties.keys &&
            variant.all { (name, value) -> properties.string(name) == value }
    }
}

/** What the effects of a click on the variant of the [copy] of [api] cover. */
internal fun PenpotScreenWriter.clickLook(
    api: PenpotComponentApi,
    copy: JsonObject,
): PenpotClickEffects.Look? {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return api.clickLooks.entries
        .firstOrNull { (variant) ->
            variant.keys == properties.keys &&
                variant.all { (name, value) -> properties.string(name) == value }
        }
        ?.value ?: api.clickLooks.values.firstOrNull()
}

/** The [clickLook] of the copy [node], if its component is clicked whole. */
internal fun PenpotScreenWriter.clickedLook(node: JsonObject): PenpotClickEffects.Look? {
    val copy: JsonObject = node.child("copy") ?: return null
    val api: PenpotComponentApi =
        generator.apis[copy.string("component")]?.takeIf { it.isClicked } ?: return null
    return clickLook(api, copy).takeIf { !isUnclicked(api, copy) }
}

/** The clicked copies of [board] that are only an icon. */
internal fun PenpotScreenWriter.circles(board: JsonObject): List<PenpotClickEffects.Clicked> =
    board.objects("children").mapNotNull { copy ->
        val kind: PenpotClickEffects.Kind? = clickedLook(copy)?.kind
        val width: Double? = copy.double("width")
        val height: Double? = copy.double("height")
        if (kind != PenpotClickEffects.Kind.Circle || width == null || height == null) null
        else PenpotClickEffects.Clicked(kind, width, height)
    }

/**
 * Finds the space of the clicked [copies] of a [board], up to their neighbors and to the edges of a
 * board with a background.
 */
internal fun PenpotScreenWriter.markClickSpaces(board: JsonObject, copies: List<JsonObject>) {
    val isVertical: Boolean = board.string("layoutFlexDir")?.startsWith("column") == true
    val gaps: JsonObject? = board.child("layoutGap")
    val padding: JsonObject? = board.child("layoutPadding")
    fun distance(key: String, value: Double?): PenpotClickEffects.Distance =
        PenpotClickEffects.Distance(value ?: 0.0) {
            spacing(board, key, value, "its distance `$key`")
        }
    fun margin(node: JsonObject): List<PenpotClickEffects.Distance> {
        val margin: JsonObject? = node.child("layoutItemMargin")
        return listOf("m1", "m2", "m3", "m4").map { key ->
            val value: Double? = margin?.double(key)
            PenpotClickEffects.Distance(value ?: 0.0) {
                spacing(node, key, value, "its margin `$key`")
            }
        }
    }
    val (gapKey: String, linesKey: String) =
        if (isVertical) "rowGap" to "columnGap" else "columnGap" to "rowGap"
    // What is left between the layers isn't known, unless one of them takes it all
    val isFilled: Boolean = copies.any {
        it.string(if (isVertical) "layoutItemVSizing" else "layoutItemHSizing") == "fill"
    }
    val gap: PenpotClickEffects.Distance? =
        distance(gapKey, gaps?.double(gapKey)).takeIf {
            it.value > 0.0 ||
                isFilled ||
                board.string("layoutJustifyContent")?.startsWith("space-") != true
        }
    copies.forEachIndexed { index, copy ->
        // The circle of an icon in a row can be over the next layer, which would cut it
        val isOver: Boolean =
            copy.child("copy") == null &&
                index < copies.lastIndex &&
                gap != null &&
                circles(copy).any { circle ->
                    val size: Double? = copy.double(if (isVertical) "height" else "width")
                    val own: Double =
                        if (isVertical) circle.height + circle.y * 2
                        else circle.width + circle.x * 2
                    size != null && (own - size) / 2 > gap.value
                }
        if (isOver) {
            imports += "androidx.compose.ui.zIndex"
            clickSpaces[copy] = "zIndex(1f)"
        }
        val kind: PenpotClickEffects.Kind = clickedLook(copy)?.kind ?: return@forEachIndexed
        fun neighbor(at: Int, side: Int): PenpotClickEffects.Neighbor? =
            copies.getOrNull(at)?.let {
                PenpotClickEffects.Neighbor(hasClicks(it), margin(it)[side])
            }
        val clicked =
            PenpotClickEffects.Clicked(
                kind = kind,
                width = copy.double("width") ?: return@forEachIndexed,
                height = copy.double("height") ?: return@forEachIndexed,
            )
        // In the middle of a board that is larger, there is more free than its padding
        val vertical: PenpotClickEffects.Distance? =
            centeredSpace(board, copy, isVertical = true, needed = clicked.y)
        val horizontal: PenpotClickEffects.Distance? =
            centeredSpace(board, copy, isVertical = false, needed = clicked.x)
        val spaces: List<Pair<String, PenpotCode>> =
            PenpotClickEffects.spaces(
                clicked,
                PenpotClickEffects.Place(
                    isVertical = isVertical,
                    before = neighbor(index - 1, if (isVertical) 2 else 1),
                    after = neighbor(index + 1, if (isVertical) 0 else 3),
                    gap = gap,
                    lines =
                        distance(linesKey, gaps?.double(linesKey)).takeIf {
                            board.string("layoutWrapType") == "wrap"
                        },
                    padding =
                        listOf("p1", "p2", "p3", "p4")
                            .mapIndexed { side, key ->
                                (if (side % 2 == 0) vertical else horizontal)
                                    ?: distance(key, padding?.double(key))
                            }
                            .takeIf { isSeen(board) },
                    margin = margin(copy),
                ),
            )
        if (spaces.isEmpty()) return@forEachIndexed
        spaces.forEach { (_, space) -> imports += space.imports }
        val prefix: String = generator.theme.removeSuffix("Theme")
        clickSpaces[copy] =
            PenpotClickEffects.space(prefix) +
                spaces.joinToString(prefix = "(", postfix = ")") { (side, code) ->
                    "$side = ${code.code}"
                }
    }
}
