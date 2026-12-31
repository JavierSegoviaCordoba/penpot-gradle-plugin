package com.javiersc.penpot.gradle.plugin.internal

/**
 * An optional board whose only parameter is a text, as the count of a badge, says nothing without
 * it: by default it is drawn if the text isn't empty. So a screen that has the badge of the design
 * leaves it out with an empty count. [before] are the parameters that were there before [shape].
 */
internal fun PenpotVariantWriter.checkSaid(shape: PenpotShape, before: Int) {
    // In a component with variants, the text may be only of some of them
    if (writing.component.variants.size > 1 || shape.isHidden) return
    val added: List<Param> = params.drop(before)
    val flag: Param = added.firstOrNull() ?: return
    val said: Param = added.drop(1).singleOrNull() ?: return
    val isFlag: Boolean =
        flag.kind == ParamKind.OptionalLayer &&
            flag.content == PenpotParameterContent.Shown(shape.name.trim())
    val isText: Boolean =
        said.kind == ParamKind.Value &&
            said.type == "String" &&
            said.content is PenpotParameterContent.Text
    if (!isFlag || !isText) return
    params[before] =
        flag.copy(
            doc = "if `${shape.name.trim()}` is drawn, by default if `${said.name}` isn't empty.",
            default = "${said.name}.isNotEmpty()",
        )
}
