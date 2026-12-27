package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks

/** The marks of the layers that the focus of the keyboard skips, which are said around them. */
internal class BlueprintFocusMarks(
    private val edits: BlueprintEdits,
    private val problems: BlueprintProblems,
) {

    /** The focus skips the layer with this [name], which is said around it. */
    fun skip(place: BlueprintPlace, name: String) {
        val mark = BlueprintMark(PenpotMarks.NotFocusable, name)
        val main: String? = place.main
        when {
            place.kind == BlueprintPlace.Kind.Nested ->
                place.copy?.layer?.let { edits.name(it).add(mark) }
            main != null -> edits.annotationOfAll(place.layer.file, main).add(mark)
            else ->
                problems.fault(
                    place,
                    "`keyboard.tabSkips` is of a whole copy of a screen, and the code only skips " +
                        "the layers of a component: say it in the layer of the component",
                )
        }
    }
}
