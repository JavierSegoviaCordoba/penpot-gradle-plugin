package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * A text that a copy of [component] draws on several [lines], as a long label that wraps, in the
 * variant of [properties], by the name of its [layer] in the component. The copy is in [place], as
 * `Home [narrow]`.
 */
internal data class PenpotWrappedText(
    val component: String,
    val properties: Map<String, String>,
    val layer: String,
    val lines: Int,
    val place: String,
)

/** The lines that Penpot draws of a text, which its file doesn't say, and its height does. */
internal object PenpotTextLines {

    /** The key of the JSON with the lines of a text of several ones. */
    const val Key: String = "lines"

    /** The key of the JSON of the components with a text that is a value: see [isValue]. */
    const val ValueKey: String = "value"

    /** The line height of a text without one, as Penpot draws it. */
    const val DefaultLineHeight: Double = 1.2

    /**
     * The lines of the Penpot text [shape]: its height by the one of its lines, its font size by
     * its line height, or null if it is one line. Of a text of several sizes, the line is the one
     * of the largest. A text that fills the height of its board doesn't say its lines.
     */
    fun of(shape: JsonObject): Int? {
        val content: JsonObject = shape.child("content") ?: return null
        if (shape.string("layoutItemVSizing") == "fill") return null
        val height: Double = shape.double("height") ?: return null
        val line: Double = lineHeights(content).maxOrNull()?.takeIf { it > 0.0 } ?: return null
        return (height / line).roundToInt().takeIf { it > 1 }
    }

    /** The height of a line of each span of text, whose style can be in its paragraph. */
    private fun lineHeights(
        node: JsonObject,
        fontSize: Double? = null,
        lineHeight: Double? = null,
    ): List<Double> {
        val ownSize: Double? = node.double("fontSize") ?: fontSize
        val ownHeight: Double? = node.double("lineHeight") ?: lineHeight
        val text: String? = node.string("text")
        return when {
            text == null -> node.objects("children").flatMap { lineHeights(it, ownSize, ownHeight) }
            text.isEmpty() || ownSize == null -> emptyList()
            else -> listOf(ownSize * (ownHeight ?: DefaultLineHeight))
        }
    }

    /**
     * The texts of several lines of the copies of the screens, from the JSON of
     * [PenpotScreensExtractor]. A text of a copy inside another copy is one of the inner component.
     */
    fun ofScreens(screensJson: String): List<PenpotWrappedText> {
        val root: JsonObject = Json.parseToJsonElement(screensJson) as JsonObject
        return root.objects("screens").flatMap { screen ->
            val place = "${screen.string("screen")} [${screen.string("width")}]"
            fun texts(layer: JsonObject, copy: JsonObject?): List<PenpotWrappedText> {
                if (layer.flag("hidden") == true) return emptyList()
                val owner: JsonObject? = layer.child("copy") ?: copy
                val lines: Int? = layer.double(Key)?.toInt()
                val own: PenpotWrappedText? =
                    if (owner == null || lines == null) null
                    else wrapped(owner, layer.string("name").orEmpty(), lines, place)
                return listOfNotNull(own) + layer.objects("children").flatMap { texts(it, owner) }
            }
            screen.child("root")?.let { texts(it, copy = null) }.orEmpty()
        }
    }

    /** The texts of several lines of a copy inside a main, which is in [place]. */
    fun ofCopy(texts: List<JsonObject>, place: String): List<PenpotWrappedText> =
        texts.map { text ->
            wrapped(
                copy = text,
                layer = text.string("name").orEmpty(),
                lines = text.double(Key)?.toInt() ?: 1,
                place = place,
            )
        }

    private fun wrapped(copy: JsonObject, layer: String, lines: Int, place: String) =
        PenpotWrappedText(
            component = copy.string("component").orEmpty(),
            properties =
                copy.child("properties").orEmpty().keys.associateWith { key ->
                    copy.child("properties")?.string(key).orEmpty()
                },
            layer = PenpotTextMarks(layer).name.trim(),
            lines = lines,
            place = place,
        )

    /**
     * The components whose copies in the screens say the most lines of a text in their names, as
     * `card @lines: title = 2`: those texts are parameters of their components.
     */
    fun limitedInScreens(screensJson: String): List<PenpotLimitedText> {
        val root: JsonObject = Json.parseToJsonElement(screensJson) as JsonObject
        fun limited(layer: JsonObject): List<PenpotLimitedText> {
            val component: String? = layer.child("copy")?.string("component")
            return limited(component, layer.strings("marks")) +
                layer.objects("children").flatMap(::limited)
        }
        return root.objects("screens").mapNotNull { it.child("root") }.flatMap(::limited)
    }

    /** The texts of [component] whose lines the [marks] in the name of a copy of it say. */
    fun limited(component: String?, marks: List<String>): List<PenpotLimitedText> =
        if (component == null || marks.isEmpty()) emptyList()
        else PenpotMarks.ofCopy(marks).maxLines.map { PenpotLimitedText(component, it.layer) }

    /**
     * If a text is a value, as `1.290 €`, `18 / 30` or `+12 %`, and not a label: it has no fewer
     * digits than letters. A row that is too narrow keeps it whole, and its label gives way.
     */
    fun isValue(text: String): Boolean {
        val digits: Int = text.count(Char::isDigit)
        return digits > 0 && digits >= text.count(Char::isLetter)
    }

    /**
     * If the layers of a row with texts are equals, as the chips of the days of a week: three or
     * more copies of the same one of these [components]. None of them is the label of the others,
     * so none gives way.
     */
    fun areEquals(components: List<String?>): Boolean =
        components.size >= MinimumEquals &&
            components.first() != null &&
            components.distinct().size == 1

    private const val MinimumEquals: Int = 3
}

/**
 * The text [layer] of [component], or its only text if it is null, whose most lines a copy says, as
 * `card @lines: title = 2`.
 */
internal data class PenpotLimitedText(val component: String, val layer: String?)
