package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A token alone in a board, or some of them in a sheet, as its screenshot test draws it. */
internal data class PenpotTokenBoard(
    val state: PenpotTestState,
    /** The board as the JSON of the screens has it, which the generator reads. */
    val root: JsonObject,
    /** The same board for `penpot-cli picture --boards`, as it is in no file of Penpot. */
    val picture: JsonObject,
)

/**
 * The boards of the tokens: each typography, shadow, radius and border alone, and the colors in
 * sheets. The rest of what they show is of the tokens of the design too, chosen by their values and
 * not by their names, which are of each design.
 */
internal class PenpotTestTokens(
    private val themes: PenpotThemes,
    /** The color token of the background of the theme. */
    private val background: String?,
) {

    private val colors: List<String> = themes.tokensOfType("color")

    fun boards(): List<PenpotTokenBoard> {
        val background: String =
            background
                ?: penpotFail(
                    "`testing { tokens() }` needs the color token of the background of the " +
                        "theme, as `background(\"color.background\")`"
                )
        // The color that is read best over the background in every theme
        val ink: String =
            colors.filterNot(themes::canBeTranslucent).maxByOrNull {
                themes.contrast(it, background) ?: 0.0
            } ?: background
        val box: Map<String, String> = mapOf("fill" to background)
        val filled: Map<String, String> = mapOf("fill" to ink)
        fun radius(token: String): Map<String, String> = Corners.associateWith { token }
        val soft: Map<String, String> = nearest("borderRadius", SoftRadius)?.let(::radius).orEmpty()
        return themes.tokensOfType("typography").map { typography(it, ink, background) } +
            themes.tokensOfType("shadow").map {
                val tokens: Map<String, String> = box + soft + ("shadow" to it)
                shape("Shadow", it, tokens, background, shadow = true)
            } +
            themes.tokensOfType("borderRadius").map {
                shape("Radius", it, filled + radius(it), background)
            } +
            themes.tokensOfType("borderWidth").map {
                val tokens: Map<String, String> =
                    box + soft + mapOf("strokeWidth" to it, "strokeColor" to ink)
                shape("Border", it, tokens, background, stroke = themes.numberOf(it))
            } +
            sheets(ink, background)
    }

    private fun typography(token: String, ink: String, background: String): PenpotTokenBoard {
        val size: Double = themes.fontSize(token) ?: SheetFont
        val line: Double = max(1.0, themes.lineHeight(token)?.takeIf { it < MaxMultiplier } ?: 1.5)
        val lines: Int = ceil(size * LetterWidth * Lorem.length / TextWidth).toInt() + 1
        val tokens: Map<String, String> = mapOf("fill" to ink, "typography" to token)
        return board(
            state = state("Typography", token),
            width = TextWidth,
            height = ceil(lines * size * line).toInt(),
            background = background,
            children = listOf(text("words", Lorem, tokens, TextWidth)),
            shapes = listOf(textShape(0, 0, TextWidth, Lorem, tokens)),
        )
    }

    private fun shape(
        group: String,
        token: String,
        tokens: Map<String, String>,
        background: String,
        shadow: Boolean = false,
        stroke: Double? = null,
    ): PenpotTokenBoard {
        val more: Map<String, JsonElement> = buildMap {
            if (shadow) put("shadows", JsonPrimitive(1))
            if (stroke != null) put("strokes", JsonPrimitive(1))
        }
        return board(
            state = state(group, token),
            width = BoxSize,
            height = BoxSize,
            background = background,
            children = listOf(frame("box", BoxSize, BoxSize, tokens, more = more)),
            shapes = listOf(boxShape(0, 0, BoxSize, BoxSize, tokens, stroke)),
        )
    }

    /** The colors in sheets, each one with its name, and the ones of a text over their color. */
    private fun sheets(ink: String, background: String): List<PenpotTokenBoard> {
        val font: String =
            themes.tokensOfType("typography").minByOrNull {
                abs((themes.fontSize(it) ?: 0.0) - SheetFont)
            } ?: return emptyList()
        val space: String? = nearest("spacing", SheetSpace)
        val gap: Int = space?.let(themes::numberOf)?.toInt() ?: 0
        return colors.chunked(SheetColors).mapIndexed { sheet, some ->
            val rows: List<List<String>> = some.chunked(SheetColumns)
            val columns: Int = SheetColumns * 2
            val width: Int = columns * CellWidth + (columns - 1) * gap
            val height: Int = rows.size * BoxSize + (rows.size - 1) * gap
            val shapes: MutableList<JsonObject> = mutableListOf()
            val children: List<JsonObject> = rows.mapIndexed { r, row ->
                val top: Int = r * (BoxSize + gap)
                val cells: List<JsonObject> =
                    (0 until SheetColumns).flatMap { c ->
                        val left: Int = c * 2 * (CellWidth + gap)
                        val cell = Cell("$r-$c", left, top, gap, space)
                        color(cell, row.getOrNull(c), ink, background, font, shapes)
                    }
                val between: Map<String, String> = space?.let { mapOf("columnGap" to it) }.orEmpty()
                frame("row $r", width, BoxSize, between, gap = gap, children = cells)
            }
            val between: Map<String, String> = space?.let { mapOf("rowGap" to it) }.orEmpty()
            val first: Int = sheet * SheetColors + 1
            board(
                state =
                    PenpotTestState(
                        component = "Color / color",
                        properties = emptyMap(),
                        screen = "Token color sheet ${sheet + 1}",
                        title = "$first to ${first + some.size - 1}",
                    ),
                width = width,
                height = height,
                background = background,
                children =
                    listOf(
                        frame(
                            name = "rows",
                            width = width,
                            height = height,
                            tokens = between,
                            direction = "column",
                            gap = gap,
                            children = children,
                        )
                    ),
                shapes = shapes,
            )
        }
    }

    /** The place of a color in its sheet. */
    private class Cell(
        val name: String,
        val left: Int,
        val top: Int,
        val gap: Int,
        /** The token of [gap]. */
        val space: String?,
    )

    /**
     * The color [token] and its name, null for the hole of the last row, whose layers are empty.
     */
    private fun color(
        cell: Cell,
        token: String?,
        ink: String,
        background: String,
        font: String,
        shapes: MutableList<JsonObject>,
    ): List<JsonObject> {
        if (token == null) {
            return listOf("no color", "no name").map {
                frame("$it ${cell.name}", CellWidth, BoxSize, emptyMap())
            }
        }
        val under: String? = underOf(token, background)
        val fill: Map<String, String> = mapOf("fill" to (under ?: token))
        val name: String = if (under == null) token else "$token over $under"
        val named: Map<String, String> = mapOf("fill" to ink, "typography" to font)
        shapes += boxShape(cell.left, cell.top, CellWidth, BoxSize, fill)
        val box: JsonObject =
            if (under == null) frame("color ${cell.name}", CellWidth, BoxSize, fill)
            else {
                val words: Map<String, String> = mapOf("fill" to token, "typography" to font)
                val inner: Int = CellWidth - cell.gap
                shapes += textShape(cell.left + cell.gap, cell.top + cell.gap, inner, Word, words)
                val sides: Map<String, String> =
                    cell.space?.let { mapOf("p1" to it, "p4" to it) }.orEmpty()
                frame(
                    name = "color ${cell.name}",
                    width = CellWidth,
                    height = BoxSize,
                    tokens = fill + sides,
                    padding = cell.gap,
                    children = listOf(text("word", Word, words, inner)),
                )
            }
        shapes += textShape(cell.left + CellWidth + cell.gap, cell.top, CellWidth, name, named)
        return listOf(box, text("name", name, named, CellWidth))
    }

    /**
     * The color that the text color [token] goes over, as `color.primary` for `color.on-primary`,
     * or the [background] for the one of no color; null if it isn't the color of a text.
     */
    private fun underOf(token: String, background: String): String? {
        val name: String = token.substringAfterLast(".")
        if (!name.startsWith("on-")) return null
        val group: String = token.removeSuffix(name)
        val words: List<String> = name.removePrefix("on-").split("-")
        return (words.size downTo 1).firstNotNullOfOrNull { count ->
            (group + words.take(count).joinToString("-")).takeIf { it in colors }
        } ?: background
    }

    private fun nearest(type: String, value: Double): String? =
        themes.tokensOfType(type).minByOrNull {
            abs((themes.numberOf(it) ?: Double.MAX_VALUE) - value)
        }

    /** The state of [token], as `lg` of `Typography / type.heading` for `type.heading.lg`. */
    private fun state(group: String, token: String): PenpotTestState =
        PenpotTestState(
            component = "$group / ${token.substringBeforeLast(".")}",
            properties = emptyMap(),
            screen = "Token $token",
            title = token.substringAfterLast("."),
        )

    private fun board(
        state: PenpotTestState,
        width: Int,
        height: Int,
        background: String,
        children: List<JsonObject>,
        shapes: List<JsonObject>,
    ): PenpotTokenBoard =
        PenpotTokenBoard(
            state = state,
            root =
                JsonObject(
                    frame(
                        name = "${state.screen} [wide]",
                        width = width,
                        height = height,
                        tokens = emptyMap(),
                        direction = "column",
                        children = children,
                    ) +
                        mapOf(
                            "layoutItemHSizing" to JsonPrimitive("fix"),
                            "layoutItemVSizing" to JsonPrimitive("fix"),
                            PenpotTestStates.StateKey to JsonPrimitive(true),
                        )
                ),
            picture =
                JsonObject(
                    mapOf(
                        "width" to JsonPrimitive(width + 2 * PenpotTestCode.Margin),
                        "height" to JsonPrimitive(height + 2 * PenpotTestCode.Margin),
                        "back" to JsonPrimitive(background),
                        "shapes" to JsonArray(shapes),
                    )
                ),
        )

    // region The board of the generator

    /** A board that fills its place. */
    private fun frame(
        name: String,
        width: Int,
        height: Int,
        tokens: Map<String, String>,
        direction: String = "row",
        gap: Int = 0,
        padding: Int = 0,
        children: List<JsonObject> = emptyList(),
        more: Map<String, JsonElement> = emptyMap(),
    ): JsonObject {
        val isRow: Boolean = direction == "row"
        val layer: Map<String, JsonElement> =
            mapOf(
                "name" to JsonPrimitive(name),
                "type" to JsonPrimitive("frame"),
                "width" to JsonPrimitive(width),
                "height" to JsonPrimitive(height),
                "fills" to if ("fill" in tokens) JsonPrimitive(1) else JsonNull,
                "appliedTokens" to JsonObject(tokens.mapValues { JsonPrimitive(it.value) }),
                "layout" to JsonPrimitive("flex"),
                "layoutFlexDir" to JsonPrimitive(direction),
                "layoutAlignItems" to JsonPrimitive("start"),
                "layoutJustifyContent" to JsonPrimitive("start"),
                "layoutWrapType" to JsonPrimitive("nowrap"),
                "layoutGap" to
                    JsonObject(
                        mapOf(
                            "columnGap" to JsonPrimitive(if (isRow) gap else 0),
                            "rowGap" to JsonPrimitive(if (isRow) 0 else gap),
                        )
                    ),
                "layoutPadding" to
                    JsonObject(
                        listOf("p1", "p2", "p3", "p4").associateWith {
                            JsonPrimitive(if (it == "p1" || it == "p4") padding else 0)
                        }
                    ),
                "layoutItemHSizing" to JsonPrimitive("fill"),
                "layoutItemVSizing" to JsonPrimitive("fill"),
                "showContent" to JsonPrimitive(true),
                "children" to JsonArray(children),
            )
        return JsonObject(layer.filterValues { it != JsonNull } + more)
    }

    private fun text(
        name: String,
        words: String,
        tokens: Map<String, String>,
        width: Int,
    ): JsonObject =
        JsonObject(
            mapOf(
                "name" to JsonPrimitive(name),
                "type" to JsonPrimitive("text"),
                "text" to JsonPrimitive(words),
                PenpotFacts.Key to
                    PenpotFacts(PenpotFact.Text(PenpotTextChoice(isString = true)))
                        .json()
                        .let(::requireNotNull),
                "appliedTokens" to JsonObject(tokens.mapValues { JsonPrimitive(it.value) }),
                "growType" to JsonPrimitive("auto-height"),
                "width" to JsonPrimitive(width),
                "height" to JsonPrimitive(TextHeight),
                "layoutItemHSizing" to JsonPrimitive("fill"),
                "textAlign" to JsonPrimitive("left"),
            )
        )

    // endregion

    // region The board of Penpot, whose layers have their place in it

    private fun boxShape(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        tokens: Map<String, String>,
        stroke: Double? = null,
    ): JsonObject =
        JsonObject(
            buildMap {
                putAll(place("frame", x, y, width, height, tokens))
                // The color of a token needs a fill to be in
                put("fills", JsonArray(listOf(JsonPrimitive("#ffffff"))))
                if (stroke != null) put("strokes", JsonArray(listOf(JsonPrimitive(stroke))))
            }
        )

    private fun textShape(
        x: Int,
        y: Int,
        width: Int,
        words: String,
        tokens: Map<String, String>,
    ): JsonObject =
        JsonObject(
            place("text", x, y, width, TextHeight, tokens) + ("text" to JsonPrimitive(words))
        )

    private fun place(
        type: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        tokens: Map<String, String>,
    ): Map<String, JsonElement> =
        mapOf(
            "type" to JsonPrimitive(type),
            "x" to JsonPrimitive(x + PenpotTestCode.Margin),
            "y" to JsonPrimitive(y + PenpotTestCode.Margin),
            "width" to JsonPrimitive(width),
            "height" to JsonPrimitive(height),
            "tokens" to
                JsonObject(
                    tokens.entries.associate { (attribute, token) ->
                        attribute.replace(Capital) { "-${it.value.lowercase()}" } to
                            JsonPrimitive(token)
                    }
                ),
        )

    // endregion

    companion object {

        /** The screens of the [boards], as [PenpotTestStates.screens] of the components. */
        fun screens(boards: Collection<PenpotTokenBoard>): String =
            PenpotScreensExtractor.whole(
                screens = boards.map { PenpotTestStates.screen(it.state, it.root) },
                ignored = emptyList(),
                images = emptyMap(),
                mains = emptyMap(),
            )

        private val Capital: Regex = Regex("[A-Z]")

        private val Corners: List<String> = listOf("r1", "r2", "r3", "r4")

        private const val Lorem: String =
            "Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor " +
                "0123456789 incididunt."

        private const val Word: String = "Lorem"

        private const val BoxSize: Int = 64

        private const val TextWidth: Int = 384

        /** Its text says the real one. */
        private const val TextHeight: Int = 16

        /** The width of a letter, of its size, so the lines of a text fit in its board. */
        private const val LetterWidth: Double = 0.62

        /** A line height over it is in pixels. */
        private const val MaxMultiplier: Double = 4.0

        private const val SoftRadius: Double = 12.0

        private const val SheetColors: Int = 20

        private const val SheetColumns: Int = 2

        private const val CellWidth: Int = 240

        private const val SheetSpace: Double = 16.0

        private const val SheetFont: Double = 13.0
    }
}
