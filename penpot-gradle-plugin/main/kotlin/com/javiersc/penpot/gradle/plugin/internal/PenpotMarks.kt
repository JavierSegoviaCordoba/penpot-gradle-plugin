package com.javiersc.penpot.gradle.plugin.internal

/**
 * What a component clicked whole is, from its mark `@clickable: button`: its [role] for
 * accessibility, as `Role.Button`, or none with `@clickable`, as a card.
 */
internal enum class PenpotClickable(
    val value: String?,
    val role: String?,
    /** It is one of several, so it has a selected state, with Compose's `selectable`. */
    val isSelectable: Boolean = false,
    /** It is on or off, with Compose's `toggleable`. */
    val isToggleable: Boolean = false,
) {
    Plain(value = null, role = null),
    Button(value = "button", role = "Button"),
    Tab(value = "tab", role = "Tab", isSelectable = true),
    Checkbox(value = "checkbox", role = "Checkbox", isToggleable = true),
    Radio(value = "radio", role = "RadioButton", isSelectable = true),
    Switch(value = "switch", role = "Switch", isToggleable = true),
}

/** What the text of a component edits, from its mark `@text-field: search`. */
internal enum class PenpotTextField(val value: String?) {
    Plain(null),
    Search("search"),
    Password("password"),
    /** A code, with a cell for each character. */
    Code("code"),
    Multiline("multiline"),
}

/**
 * The marks of the annotation of a Penpot component, which say what its layers can't. Each one is a
 * line that starts with `@`:
 * - `@codegen: skip`: it is not generated.
 * - `@clickable`, or `@clickable: button`, with a value of [PenpotClickable]: it is clicked whole.
 * - `@not-clickable: <layer>`: the copy with that name, of a clickable component, isn't clicked.
 * - `@text-field`, or `@text-field: search`, with a value of [PenpotTextField]: its text is edited.
 * - `@material: NavigationBar`, with a [PenpotMaterial3Component]: it is that one in the theme of
 *   Material 3.
 * - `@shadow-from-image`: the drop shadows of its root take the most vivid color of its photo, read
 *   in the app; Penpot's color is the one they have until it is read. It has no value.
 * - A mark of the project, one of the [customMarks] that its build declares, as `@heatmap`: it is
 *   written by hand, so it isn't generated. It has no value.
 *
 * A line with an `@` that isn't a mark is an error. The other lines are free text and are ignored,
 * but one that is exactly a mark without its `@`, as `clickable: tab`, is an error too.
 */
internal class PenpotMarks(
    annotation: String?,
    private val customMarks: Set<String> = emptySet(),
) {

    /** Why some lines aren't valid marks, with how to fix them. */
    val errors: List<String>

    /** The valid marks as they are written, as `@clickable: button`. */
    val marks: List<String>

    val skipsCodegen: Boolean

    val clickable: PenpotClickable?

    /** The names of the copies that aren't clicked. */
    val notClickable: List<String>

    val textField: PenpotTextField?

    /** The official component that it is in the theme of Material 3. */
    val material: PenpotMaterial3Component?

    /** The mark of the project that it has, without its `@`, as it is written by hand. */
    val custom: String?

    /** The drop shadows of its root take the color of its photo, with `@shadow-from-image`. */
    val shadowFromImage: Boolean

    /** It isn't generated, and a copy of it in another component is a slot. */
    val isSkipped: Boolean
        get() = skipsCodegen || custom != null

    init {
        val errors: MutableList<String> = mutableListOf()
        val marks: MutableList<Pair<String, String?>> = mutableListOf()
        annotation.orEmpty().lines().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            val isMark: Boolean = line.startsWith(Sign)
            val text: String = line.removePrefix(Sign)
            val key: String = text.substringBefore(":").trimEnd()
            val value: String? = if (":" in text) text.substringAfter(":").trim() else null
            val error: String? =
                if (isMark) markError(line, key.lowercase(), value)
                else missingSignError(line, key, value)
            when {
                error != null -> errors += error
                isMark -> marks += key.lowercase() to value
            }
        }
        fun values(key: String): List<String?> =
            marks.filter { it.first == key }.map { it.second }.distinct()
        listOf(Clickable, TextField, Material).forEach { key ->
            val values: List<String?> = values(key)
            if (values.size > 1) {
                errors +=
                    "the annotation has ${values.joinToString(" and ") { "`${mark(key, it)}`" }}: " +
                        "keep one"
            }
        }
        if (values(Clickable).isNotEmpty() && values(TextField).isNotEmpty()) {
            errors +=
                "the annotation has `${mark(Clickable)}` and `${mark(TextField)}`: a component is " +
                    "clicked whole or its text is edited, so keep one"
        }
        val custom: List<String> = marks.map { it.first }.filter { it in customMarks }.distinct()
        if (custom.size > 1) {
            errors +=
                "the annotation has ${custom.joinToString(" and ") { "`${mark(it)}`" }}: keep one"
        }
        this.custom = custom.firstOrNull()
        this.errors = errors.distinct()
        this.marks = marks.map { (key, value) -> mark(key, value) }.distinct()
        skipsCodegen = values(Codegen).isNotEmpty()
        clickable =
            values(Clickable).firstOrNull().let { value ->
                if (values(Clickable).isEmpty()) null
                else PenpotClickable.entries.firstOrNull { it.value == value?.lowercase() }
            }
        notClickable = values(NotClickable).filterNotNull()
        shadowFromImage = values(ShadowFromImage).isNotEmpty()
        textField =
            values(TextField).firstOrNull().let { value ->
                if (values(TextField).isEmpty()) null
                else PenpotTextField.entries.firstOrNull { it.value == value?.lowercase() }
            }
        material = PenpotMaterial3Component.of(values(Material).firstOrNull())
    }

    /** Why a [line] that starts with `@` isn't a mark, or null if it is one. */
    private fun markError(line: String, key: String, value: String?): String? {
        val keys: List<String> = Keys + customMarks
        if (key in keys) return valueError(key, value)
        val closest: String = keys.minBy { key.distanceTo(it) }
        val suggestion: String =
            if (key.distanceTo(closest) > SimilarLetters) ""
            else {
                val valid: String? = value.takeIf { valueError(closest, it) == null }
                "did you mean `${mark(closest, valid)}`? The "
            }
        return "the annotation has the unknown mark `$line`: " +
            "${suggestion.ifEmpty { "the " }}marks are ${keys.joinToString { "`${mark(it)}`" }}; " +
            "declare one of the project with `customMarks(\"…\")` in `components {}` of `penpot {}`"
    }

    /** Why a [line] without `@` isn't free text: it is exactly a valid mark without it. */
    private fun missingSignError(line: String, key: String, value: String?): String? {
        val isExact: Boolean =
            line == mark(key, value).removePrefix(Sign) &&
                (key in Keys || key in customMarks) &&
                (key == NotClickable || key == Material || line == line.lowercase()) &&
                valueError(key, value) == null
        return if (isExact) {
            "the annotation has `$line` without the `$Sign`: write `${mark(key, value)}`"
        } else {
            null
        }
    }

    private fun valueError(key: String, value: String?): String? {
        if (key in customMarks || key == ShadowFromImage) {
            return if (value == null) null
            else
                "the annotation has a value in `${mark(key)}`, which takes none: write `${mark(key)}`"
        }
        val values: List<String?> =
            when (key) {
                Codegen -> listOf("skip")
                Clickable -> PenpotClickable.entries.map { it.value }
                TextField -> PenpotTextField.entries.map { it.value }
                Material -> PenpotMaterial3Component.entries.map { it.officialName }
                else -> {
                    return if (!value.isNullOrEmpty()) null
                    else
                        "the annotation has `${mark(key)}` without a layer: write the name of the " +
                            "copy that isn't clicked, as `${mark(key, "action")}`"
                }
            }
        if (values.any { it.equals(value, ignoreCase = true) }) return null
        val options: String = values.joinToString(" or ") { "`${mark(key, it)}`" }
        val what: String =
            if (value.isNullOrEmpty()) "`${mark(key)}` without a value"
            else "`${mark(key, value)}`, which isn't a value of `${mark(key)}`"
        return "the annotation has $what: write $options"
    }

    /**
     * How many letters to add, remove or change to write [key], whatever its spaces and hyphens.
     */
    private fun String.distanceTo(key: String): Int {
        val first: String = filter(Char::isLetter)
        val second: String = key.filter(Char::isLetter)
        var previous: List<Int> = (0..second.length).toList()
        first.forEachIndexed { row, letter ->
            val current: MutableList<Int> = mutableListOf(row + 1)
            second.forEachIndexed { column, other ->
                val change: Int = previous[column] + if (letter == other) 0 else 1
                current += minOf(change, previous[column + 1] + 1, current[column] + 1)
            }
            previous = current
        }
        return previous.last()
    }

    companion object {
        const val Codegen: String = "codegen"
        const val Clickable: String = "clickable"
        const val NotClickable: String = "not-clickable"
        const val TextField: String = "text-field"

        const val Material: String = "material"
        const val ShadowFromImage: String = "shadow-from-image"

        private val Keys: List<String> =
            listOf(Codegen, Clickable, NotClickable, TextField, Material, ShadowFromImage)

        /** What a line of a mark starts with. */
        private const val Sign: String = "@"

        /** How many letters a mistyped mark can have wrong, to suggest the one it looks like. */
        private const val SimilarLetters: Int = 2

        /** The name of a mark, as `heat-map`. */
        private val CustomName: Regex = Regex("[a-z][a-z0-9]*(-[a-z0-9]+)*")

        /**
         * The [names] of the marks that a project declares with `customMarks("heatmap")`, or it
         * fails if one is a built-in mark or isn't a valid name.
         */
        fun customMarks(names: List<String>): Set<String> =
            names
                .onEach { name ->
                    val valid: String =
                        name
                            .trim()
                            .lowercase()
                            .split(Regex("[^a-z0-9]+"))
                            .filter(String::isNotEmpty)
                            .joinToString("-")
                    if (valid in Keys) {
                        penpotFail(
                            "`${mark(valid)}` is a built-in mark; remove it from `customMarks`"
                        )
                    }
                    if (!CustomName.matches(name)) {
                        val example: String = valid.takeIf(CustomName::matches) ?: "map"
                        penpotFail(
                            "`customMarks(\"$name\")` isn't a valid name of a mark: write it without " +
                                "the `$Sign`, in lowercase letters, digits and hyphens, and with a " +
                                "letter first, as `customMarks(\"$example\")`"
                        )
                    }
                }
                .toSet()

        /** The line of a mark, as `@clickable: button`. */
        fun mark(key: String, value: String? = null): String =
            if (value.isNullOrEmpty()) "$Sign$key" else "$Sign$key: $value"
    }
}
