package com.javiersc.penpot.gradle.plugin.internal

/** What the picture of [shape] does under the pointer, or null if nothing. */
internal fun PenpotVariantWriter.pictureHover(shape: PenpotShape): Call? {
    val hover: List<PenpotPictureHover> =
        when {
            shape === variant.root -> writing.marks.pictureHover
            shape.component != null -> PenpotMarks.ofCopy(shape.copyMarks).pictureHover
            else -> PenpotMarks.ofLayer(shape.layerMarks).pictureHover
        }
    if (hover.isEmpty()) return null
    return Call(
        function = PenpotHoverAreas.picture(generator.themePrefix),
        arguments =
            listOf(
                Arg("shines", "${PenpotPictureHover.Shine in hover}"),
                Arg("zooms", "${PenpotPictureHover.Zoom in hover}"),
            ),
    )
}

/** The [root] of a component with a `hover` variant, which its pictures react in all of. */
internal fun PenpotVariantWriter.hoverArea(root: Call): Call {
    if (hoverState == null) return root
    val source: String =
        "clickSource".takeIf { it in clickSources } ?: "hoverSource".also { clickSources[it] = "" }
    val area =
        Call(
            function = PenpotHoverAreas.area(generator.themePrefix),
            arguments = listOf(Arg(null, source)),
        )
    // Before the modifiers of a picture, which look for it
    return root.copy(modifiers = listOf(area) + root.modifiers)
}
