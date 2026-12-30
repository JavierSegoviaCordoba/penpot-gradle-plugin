package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The value of a text field with some of its words in another style, as a name in green: a board
 * named `value`, in Penpot, with a text for each word or for each run of words. The field edits one
 * text, so the board is that text, in the style of most of its words, with the other words as its
 * [Parts], each one with the name of its layer.
 */
internal object PenpotStyledValues {

    /** The key of the words in another style, with a `name`, their `text` and their style. */
    const val Parts: String = "parts"

    /** The key of the names of the words in the style of the text. */
    const val Plain: String = "plain"

    /** The documentation of the parameter of the words with a style of their own. */
    fun doc(part: String): String = "the words of `$Value` in the style of `$part`."

    /** The name of the words that the [doc] of a parameter says. */
    val PartDoc: Regex = Regex("""^the words of `[^`]+` in the style of `([^`]+)`""")

    /** The name of the text that a field edits. */
    private const val Value: String = "value"

    /**
     * The layer [root] of a text field, a main or a copy, with its value as one text. [typography]
     * gives the typography token of a style: see [PenpotStrongWords].
     */
    fun joined(root: JsonObject, typography: (JsonObject) -> String? = { null }): JsonObject {
        val children: List<JsonObject> = root.objects("children")
        val joined: List<JsonObject> = children.map { child ->
            when {
                child.child("copy") != null || child.string("component") != null -> child
                isValue(child) -> text(child)
                isNamedValue(child) && PenpotStrongWords.isIn(child) ->
                    PenpotStrongWords.split(child, typography)
                else -> joined(child, typography)
            }
        }
        return root.withChildren(children, joined)
    }

    /** The screens of [root] with the values of the copies of the text fields as one text. */
    fun inScreens(root: JsonObject): JsonObject {
        val screens: List<JsonObject> =
            root.objects("screens").map { screen ->
                val board: JsonObject = screen.child("root") ?: return@map screen
                val changed: JsonObject = inCopies(board)
                if (changed === board) screen else JsonObject(screen + ("root" to changed))
            }
        val mains: Map<String, JsonElement> =
            root.child("components").orEmpty().mapValues { (_, variants) ->
                JsonArray((variants as JsonArray).map { inCopies(it as JsonObject) })
            }
        val changed: Map<String, JsonElement> = buildMap {
            if ("screens" in root) put("screens", JsonArray(screens))
            if ("components" in root) put("components", JsonObject(mains))
        }
        return JsonObject(root + changed)
    }

    /**
     * If the [annotation] of a main says that it is a field whose text is drawn as it is written.
     */
    fun isField(annotation: String?, customMarks: Set<String> = emptySet()): Boolean =
        when (PenpotMarks(annotation, customMarks).textField) {
            null,
            PenpotTextField.Password,
            PenpotTextField.Code -> false
            PenpotTextField.Plain,
            PenpotTextField.Email,
            PenpotTextField.Number,
            PenpotTextField.Amount,
            PenpotTextField.Phone,
            PenpotTextField.Search,
            PenpotTextField.Multiline,
            PenpotTextField.Choice -> true
        }

    private fun inCopies(layer: JsonObject): JsonObject {
        val annotation: String? = layer.child("copy")?.string("annotation")
        val field: JsonObject =
            if (annotation != null && "@" in annotation && isField(annotation)) joined(layer)
            else layer
        val children: List<JsonObject> = field.objects("children")
        return field.withChildren(children, children.map(::inCopies))
    }

    /** The same object if nothing changes: a big design is not copied. */
    private fun JsonObject.withChildren(
        old: List<JsonObject>,
        new: List<JsonObject>,
    ): JsonObject =
        if (old.zip(new).all { (before, after) -> before === after }) this
        else JsonObject(this + ("children" to JsonArray(new)))

    private fun isValue(layer: JsonObject): Boolean =
        layer.string("type") == "frame" && isNamedValue(layer) && hasOnlyTexts(layer)

    private fun isNamedValue(layer: JsonObject): Boolean =
        layer.string("name").orEmpty().trim().equals(Value, ignoreCase = true)

    private fun hasOnlyTexts(board: JsonObject): Boolean {
        val layers: List<JsonObject> = board.objects("children")
        return layers.isNotEmpty() &&
            layers.all { layer ->
                when {
                    layer.child("copy") != null || layer.string("component") != null -> false
                    layer.string("type") == "text" -> true
                    layer.string("type") == "frame" -> hasOnlyTexts(layer)
                    else -> false
                }
            }
    }

    /** The [board] of a value as a text, in its place. */
    private fun text(board: JsonObject): JsonObject {
        val words: List<JsonObject> = words(board)
        val base: JsonObject =
            words.groupBy(::style).maxByOrNull { (_, same) -> same.sumOf(::length) }?.value?.first()
                ?: return board
        val (plain: List<JsonObject>, styled: List<JsonObject>) =
            words.partition { style(it) == style(base) }
        // What a copy changes of a word, out of its place and its size, it changes of the text
        val changed: List<String> =
            words
                .flatMap { it.strings(PenpotScreensExtractor.ChangedKey) }
                .distinct()
                .minus(PenpotComponents.SizeGroup)
        val hasText: Boolean = words.any { "text" in it }
        return JsonObject(
            board.filterKeys { it !in BoardKeys } +
                buildMap {
                    put("type", JsonPrimitive("text"))
                    val hugs: Boolean = board.string("layoutItemHSizing") == "auto"
                    put("growType", JsonPrimitive(if (hugs) "auto-width" else "auto-height"))
                    TextKeys.forEach { key -> base[key]?.let { put(key, it) } }
                    if (hasText) put("text", JsonPrimitive(joinedText(board).trimEnd(' ')))
                    if (changed.isNotEmpty()) {
                        put(
                            PenpotScreensExtractor.ChangedKey,
                            JsonArray(changed.map(::JsonPrimitive)),
                        )
                    }
                    if (words.any { it.flag("unresolved") == true }) {
                        put("unresolved", JsonPrimitive(true))
                    }
                    if (styled.isNotEmpty()) {
                        put(Parts, JsonArray(styled))
                        put(
                            Plain,
                            JsonArray(
                                plain
                                    .map { it.string("name").orEmpty().trim() }
                                    .distinct()
                                    .map(::JsonPrimitive)
                            ),
                        )
                    }
                }
        )
    }

    private fun isShown(layer: JsonObject): Boolean = layer.flag("hidden") != true

    private fun words(board: JsonObject): List<JsonObject> =
        board.objects("children").filter(::isShown).flatMap { layer ->
            if (layer.string("type") == "text") listOf(layer) else words(layer)
        }

    /** The words of a [board] as they are read: one line under the other in a column. */
    private fun joinedText(board: JsonObject): String {
        val isColumn: Boolean = board.string("layoutFlexDir").orEmpty().startsWith("column")
        val gap: Double = board.child("layoutGap")?.double("columnGap") ?: 0.0
        val words: List<String> =
            board.objects("children").filter(::isShown).map { layer ->
                if (layer.string("type") == "text") layer.string("text").orEmpty().withSpaces()
                else joinedText(layer)
            }
        return words
            .reduceOrNull { text, word ->
                when {
                    isColumn -> "$text\n$word"
                    // The space between two words is the gap of their board, or one of them
                    gap <= 0.0 || text.endsWith(" ") || word.startsWith(" ") -> "$text$word"
                    else -> "$text $word"
                }
            }
            .orEmpty()
    }

    /**
     * The text of a word with a normal space at its ends: Penpot only draws there a no-break one,
     * and with it the lines of the whole text would break in the middle of its words.
     */
    private fun String.withSpaces(): String {
        val word: String = trim(NoBreakSpace)
        if (word.isEmpty()) return replace(NoBreakSpace, ' ')
        val start: Int = indexOf(word)
        return " ".repeat(start) + word + " ".repeat(length - start - word.length)
    }

    private const val NoBreakSpace: Char = '\u00A0'

    /** A text without its characters, as the one of a main, is as long as it is wide. */
    private fun length(word: JsonObject): Double =
        word.string("text")?.length?.toDouble() ?: word.double("width") ?: 0.0

    /** The style of a [word]: its alignment isn't one, as the text of its line has its own. */
    private fun style(word: JsonObject): List<Any?> =
        listOf(
            word.child("appliedTokens")?.get("fill"),
            word.child("appliedTokens")?.get("typography"),
            word.objects("textStyles").map { it - "textAlign" },
        )

    /** What a board has and a text hasn't. */
    private val BoardKeys: Set<String> =
        setOf(
            "children",
            "layout",
            "layoutAlignItems",
            "layoutAlignContent",
            "layoutFlexDir",
            "layoutGap",
            "layoutJustifyContent",
            "layoutPadding",
            "layoutWrapType",
            "r1",
            "r2",
            "r3",
            "r4",
            "showContent",
            "type",
            PenpotScreensExtractor.ChangedKey,
        )

    /** What the text has of its words. */
    private val TextKeys: List<String> = listOf("appliedTokens", "fills", "textStyles")
}
