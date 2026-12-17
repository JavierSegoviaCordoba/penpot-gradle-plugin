package com.javiersc.penpot.gradle.plugin.internal

/**
 * The order in which Penpot paints the layers of a board, from the bottom to the top, given in the
 * order of its file, whose last one is the first of the layers panel.
 *
 * Without a layout it is the order of the file. In a flex layout the z-index is first, then the
 * order of the file inverted, so the last layer of the flow is on top, as in CSS; except with a
 * reverse direction, which isn't inverted. A grid has no reverse direction.
 *
 * That is what Penpot's renderers do, in its commit `4f155baee3`:
 * - SVG, the one of the exports: `sort-layout-children-z-index` in
 *   `common/src/app/common/types/shape/layout.cljc`, called by `frame-shape` in
 *   `frontend/src/app/main/ui/shapes/frame.cljs` for any layout.
 * - WebAssembly: `sort_z_index` in `render-wasm/src/render.rs`. It doesn't invert a grid, so the
 *   layers of a grid with the same z-index are in another order: see [isPaintOrderAmbiguous].
 */
internal fun <T> List<T>.inPaintOrder(
    layout: String?,
    direction: String?,
    zIndex: (T) -> Double,
): List<T> {
    if (layout != "flex" && layout != "grid") return this
    val isReverse: Boolean = layout == "flex" && direction.orEmpty().endsWith("-reverse")
    // The sort is stable, so the order of the file decides between the ones with the same z-index
    return (if (isReverse) this else reversed()).sortedBy(zIndex)
}

/**
 * If Penpot's renderers paint [layer] in another order among its [siblings]: it is in a grid, over
 * or under them as its position is absolute, and one of them has its z-index.
 */
internal fun <T> isPaintOrderAmbiguous(
    layout: String?,
    layer: T,
    siblings: List<T>,
    zIndex: (T) -> Double,
): Boolean = layout == "grid" && siblings.any { it !== layer && zIndex(it) == zIndex(layer) }
