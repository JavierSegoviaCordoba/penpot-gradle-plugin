package com.javiersc.penpot.gradle.plugin.internal

/** If this component is a field to choose from: nothing is written in it. */
internal val PenpotVariantWriter.isChoice: Boolean
    get() = writing.marks.textField == PenpotTextField.Choice

/**
 * The modifier of the box of a field to choose from, or of its [isText] text, which opens its list
 * as a click on the last layer of the field with a click, its arrow; null with a problem.
 */
internal fun PenpotVariantWriter.choiceArea(isText: Boolean): Call? {
    val arrow: PenpotShape? = layers(variant.root).lastOrNull { it.clicked != null }
    if (arrow == null) {
        textFieldProblem(
            "nothing in it opens its list: give the layer at its end, as its arrow, a click to it"
        )
        return null
    }
    writing.helpers += choiceArea(generator.themePrefix)
    writing.imports += ChoiceAreaImports
    return Call(
        "choiceArea",
        listOf(
            Arg("isText", "$isText"),
            Arg("enabled", "enabled"),
            // The parameter of the click of that layer, which the layer declares
            Arg("onOpen", "on ${arrow.name} click".toCamelName()),
        ),
    )
}
