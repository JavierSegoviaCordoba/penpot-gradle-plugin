package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarkSets
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenReferences
import com.javiersc.penpot.gradle.plugin.internal.string

/**
 * The lines with `@` that said what a layer was before Penpot Blueprint, as `title @lines: 2`, in
 * the names of the layers and in the annotations of the components. Nothing reads them, so one that
 * is still in a design is an error that says which part of Blueprint takes its place.
 */
internal class BlueprintOldMarks(customMarks: Set<String>) {

    private class Found(val key: String, val written: String, val where: String)

    private val names: Map<String, String> =
        Parts +
            customMarks.associateWith { if (it in PenpotScreenReferences.BarMarks) Bar else Custom }

    private val start: Regex =
        Regex(
            """(?:^|\s)@(${names.keys.sortedByDescending(String::length).joinToString("|")})""" +
                """(?=\s*(?::|$|@|\s@))[^@\n]*""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
        )

    /** One error for each kind of mark of [file], with the first place that has it. */
    fun errors(
        file: BlueprintFile,
        places: List<BlueprintPlace>,
        reader: BlueprintReader,
    ): List<String> {
        val inNames: List<Found> =
            places
                .filter(BlueprintPlace::isGenerated)
                .filter { hasOwnName(it.layer, reader) }
                .flatMap { place -> found(place.layer.name, "the name of `${place.path}`") }
        val inAnnotations: List<Found> =
            file.components.flatMap { (id, component) ->
                component.string("annotation").orEmpty().lines().map(String::trim).flatMap { line ->
                    if (!line.startsWith(PenpotMarks.Sign)) emptyList()
                    else found(line, "the annotation of `${file.fullName(id)}`")
                }
            }
        return (inNames + inAnnotations)
            .groupBy { it.key }
            .map { (key, all) ->
                val first: Found = all.first()
                val more: String =
                    if (all.size == 1) "" else ", and ${all.size - 1} more of its kind"
                "`${first.written}` is in ${first.where} of the Penpot file `${file.name}`$more: " +
                    "the marks with `@` are not read. Say it in Penpot Blueprint with " +
                    "${names.getValue(key)}, and take the mark out"
            }
    }

    /** Penpot names a text after what it says, and a copy after its component. */
    private fun hasOwnName(layer: BlueprintLayer, reader: BlueprintReader): Boolean =
        !(layer.isText && layer.name == layer.words) && reader.origin(layer)?.name != layer.name

    private fun found(text: String, where: String): List<Found> =
        start
            .findAll(text)
            .map { Found(it.groupValues[1].lowercase(), it.value.trim(), where) }
            .toList()

    companion object {
        private const val Custom: String = "`custom`"

        private const val Bar: String = "`systemBar`"

        private const val Text: String = "`text`"

        /** The part of Blueprint that says the same as each mark. */
        private val Parts: Map<String, String> =
            mapOf(
                PenpotMarks.Codegen to Custom,
                PenpotMarks.Clickable to "`click`",
                PenpotMarks.NotClickable to "`click` taken away in that copy",
                PenpotMarks.TextField to "`field`",
                PenpotMarks.Enter to "`keyboard.enter`",
                PenpotMarks.Focus to "`keyboard.startsHere`",
                PenpotMarks.NotFocusable to "`keyboard.tabSkips` in that layer",
                PenpotMarks.SelectOnFocus to "`field.selectAll`",
                PenpotMarks.Key to "`keyboard.arrowsStep` or `keyboard.keys`",
                PenpotMarks.Focused to "`field.focusedVariant` and `field.duration`",
                PenpotMarks.Error to "`field.error` and `field.errorVariant`",
                PenpotMarks.Material to "`native`",
                PenpotMarks.ShadowFromImage to "`effects.glow` as `shadow`",
                PenpotMarks.Glow to "`effects.glow`",
                PenpotMarks.PictureHover to "`effects.hover`",
                PenpotMarks.Scroll to "`scroll`",
                PenpotMarks.Lines to "`room`",
                PenpotMarks.Shrink to "`room.tooLong` as `shrink`",
                PenpotMarks.Calendar to "`calendar`",
                PenpotMarks.Scaled to "`responsive`",
                PenpotMarks.Collapse to "`room.tooLong` as `icon`",
                PenpotMarks.Spin to "`effects.spins`",
                PenpotMarks.Navigation to "`navigation`",
                PenpotMarks.UnderConstruction to
                    "`screen.underConstruction`, or with `notice` in the component that is the notice",
                PenpotMarks.Title to "`screen.title`",
                PenpotMarks.Navigate to "a `click` to that screen",
                PenpotMarks.State to "`screen.state`, or with a `click` to the board of that state",
                PenpotMarks.External to "a `click` that leaves the app",
                PenpotMarks.Missing to "a `click` to a screen that isn't drawn yet",
                PenpotMarks.Action to "a `click` that does something in the app",
                PenpotMarks.Entry to "`screen.outside`",
                PenpotMarks.AccessibleName to "`accessibleName`",
                PenpotMarks.Data to Text,
                PenpotMarks.Text to Text,
                PenpotMarks.Plural to Text,
            )

        init {
            check(Parts.keys == PenpotMarkSets.Keys.toSet()) { "Every mark says its part" }
        }
    }
}

private val Unread: Regex = Regex("""(^|\s)@(?=[a-zA-Z])""")

/** The name of a layer or an annotation without the `@` that would be read as a mark. */
internal fun String.plain(): String = replace(Unread, "$1")
