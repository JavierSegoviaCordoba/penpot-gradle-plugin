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
    Switch(value = "switch", role = "Switch", isToggleable = true);

    /** It keeps an answer in the screen where it is, so it needs no destination. */
    val isChoice: Boolean
        get() = this == Checkbox || this == Radio || this == Switch
}

/** What the text of a component edits, from its mark `@text-field: search`. */
internal enum class PenpotTextField(
    val value: String?,
    /** The `KeyboardType` of Compose with its keys, or null with the ones of any text. */
    val keyboardType: String? = null,
) {
    Plain(null),
    Email("email", keyboardType = "Email"),
    /** Only digits, as how many people travel. */
    Number("number", keyboardType = "Number"),
    /** A number with decimals, as a price. */
    Amount("amount", keyboardType = "Decimal"),
    Phone("phone", keyboardType = "Phone"),
    Search("search"),
    Password("password", keyboardType = "Password"),
    /** A code, with a cell for each character. */
    Code("code"),
    Multiline("multiline"),
}

/** The calendar that a component or a board is, from its mark `@calendar: month`. */
internal enum class PenpotCalendarView(val value: String) {
    /** The days of a month, in seven columns under the days of the week. */
    Month("month"),
    /** The seven days of a week, in a row. */
    Week("week"),
    /** The months of every year with their days: a board of a screen with twelve `month` copies. */
    Year("year"),
    /** The twelve months of a year, without their days. */
    Months("months"),
}

/** What Enter does in a text field, from its mark `@enter: next`. */
internal enum class PenpotEnter(val value: String) {
    /** It moves the focus to the next layer that takes it, in the order of the layers. */
    Next("next"),
    /**
     * It clicks the `@clickable: button` of the board that submits it. On a button, it says that it
     * is that one.
     */
    Submit("submit"),
}

/** A key of a `@key` mark, as `arrow-up`, with the Compose `Key` that it is. */
internal enum class PenpotKey(val value: String, val code: String, val shift: Boolean = false) {
    ArrowUp("arrow-up", "Key.DirectionUp"),
    ArrowDown("arrow-down", "Key.DirectionDown"),
    ArrowLeft("arrow-left", "Key.DirectionLeft"),
    ArrowRight("arrow-right", "Key.DirectionRight"),
    Enter("enter", "Key.Enter"),
    Escape("escape", "Key.Escape"),
    Tab("tab", "Key.Tab"),
    ShiftTab("shift-tab", "Key.Tab", shift = true),
}

/** What a key of a `@key` mark does, as `increment`. */
internal enum class PenpotKeyAction(val value: String) {
    /** It adds one to the number of the field, up to `maxValue`. */
    Increment("increment"),
    /** It takes one from the number of the field, down to `minValue`. */
    Decrement("decrement"),
    /** It moves the focus to the next layer that takes it. */
    Next("next"),
    /** It moves the focus to the previous layer that takes it. */
    Previous("previous"),
    /** It clicks the button of the board, as `@enter: submit`. */
    Submit("submit"),
    /** It calls `onDismiss`, as closing what is open. */
    Dismiss("dismiss"),
}

/** A key and what it does, from the mark `@key: arrow-up = increment`. */
internal data class PenpotKeyBinding(val key: PenpotKey, val action: PenpotKeyAction) {

    /** The value of its mark, as `arrow-up = increment`. */
    val value: String = "${key.value} = ${action.value}"

    companion object {
        /** The key and the action of the [value] of a mark, or null if they aren't valid. */
        fun of(value: String?): PenpotKeyBinding? {
            val parts: List<String> = value.orEmpty().split("=").map { it.trim().lowercase() }
            if (parts.size != 2) return null
            val key: PenpotKey =
                PenpotKey.entries.firstOrNull { it.value == parts[0] } ?: return null
            val action: PenpotKeyAction =
                PenpotKeyAction.entries.firstOrNull { it.value == parts[1] } ?: return null
            return PenpotKeyBinding(key, action)
        }
    }
}

/**
 * The direction in which a row scrolls its layers that don't fit, from its mark `@scroll:
 * horizontal`. A screen infers the vertical scroll from the height of its board, which hugs its
 * layers, so a row is the only one that says it.
 */
internal enum class PenpotScroll(val value: String) {
    Horizontal("horizontal")
}

/** Which layer has the focus when its screen opens, from its mark `@focus: start`. */
internal enum class PenpotFocus(val value: String) {
    Start("start")
}

/**
 * The most lines that a text takes before its ellipsis, from its mark `@lines: 2`, or `@lines:
 * title = 2` where the mark is not in the name of the text, as in the annotation of a main or in
 * the name of a copy: the [layer] is the text, null for the only one of the component.
 */
internal data class PenpotLines(val layer: String?, val count: Int) {

    companion object {
        /** The lines of the [value] of a mark, or null if it isn't valid. */
        fun of(value: String?): PenpotLines? {
            val text: String = value?.trim().orEmpty()
            val layer: String? =
                if ("=" !in text) null
                else
                    text.substringBeforeLast("=").trim().ifEmpty {
                        return null
                    }
            val count: Int = text.substringAfterLast("=").trim().toIntOrNull() ?: return null
            return if (count > 0) PenpotLines(layer, count) else null
        }
    }
}

/**
 * The text that gets smaller to fit, from its mark `@shrink: value = type.title`: the name of its
 * [layer], and the typography [token] whose size is the smallest one that it takes.
 */
internal data class PenpotShrink(val layer: String, val token: String) {

    /** The value of its mark, as `value = type.title`. */
    val value: String = "$layer = $token"

    companion object {
        /** The text and the token of the [value] of a mark, or null if it isn't valid. */
        fun of(value: String?): PenpotShrink? {
            val text: String = value.orEmpty()
            val layer: String = text.substringBeforeLast("=", missingDelimiterValue = "").trim()
            val token: String = text.substringAfterLast("=").trim()
            return if (layer.isEmpty() || token.isEmpty()) null else PenpotShrink(layer, token)
        }
    }
}

/** What is between the text of an `@error` and its variant. */
internal const val ErrorSeparator: String = "|"

/** The variant of the [value] of `@error: supporting | state = wrong`, or null without it. */
internal fun errorVariantOf(value: String?): PenpotStateVariant? =
    value
        ?.takeIf { ErrorSeparator in it && it.substringBeforeLast(ErrorSeparator).isNotBlank() }
        ?.let { PenpotStateVariant.of(it.substringAfterLast(ErrorSeparator)) }

/**
 * The variants that are only another drawing of their component, the ones whose [property] is
 * [drawn]: the smaller one of a calendar, from its mark `@scaled: size = compact`, and the ones of
 * a field with the focus or with an error, from `@focused: state = typing` and `@error: supporting
 * | state = wrong`.
 */
internal data class PenpotStateVariant(val property: String, val drawn: String) {

    /** The value of its mark, as `size = compact`. */
    val value: String = "$property = $drawn"

    companion object {
        /** The property and the value of the [value] of a mark, or null if it isn't valid. */
        fun of(value: String?): PenpotStateVariant? {
            val parts: List<String> = value.orEmpty().split("=").map { it.trim() }
            return if (parts.size != 2 || parts.any(String::isEmpty)) null
            else PenpotStateVariant(parts[0], parts[1])
        }
    }
}

/**
 * The name of a text, with its marks, as `title @lines: 2 @data`. The [name] is the one without
 * them. Penpot names a text after what it says, which can have an `@`, so only the marks of the
 * texts are read there: `@lines`, and the ones of the strings, `@data`, `@string` and `@plural`.
 */
internal class PenpotTextMarks(layerName: String) {

    /** The name without its marks, as `title`. */
    val name: String

    /** Each mark as it is written, as `@lines: 2`; empty without them. */
    val marks: List<String>

    init {
        val starts: List<Int> = Mark.findAll(layerName).map { it.range.first }.toList()
        name = if (starts.isEmpty()) layerName else layerName.take(starts.first()).trim()
        marks = starts.mapIndexed { index, start ->
            layerName.substring(start, starts.getOrElse(index + 1) { layerName.length }).trim()
        }
    }

    /** The marks of the strings, as `@data`. */
    val stringMarks: List<String>
        get() = marks.filterNot { it.startsWith("@${PenpotMarks.Lines}", ignoreCase = true) }

    /** The most lines of the text, or null without a valid mark. */
    val lines: Int?
        get() = PenpotMarks.ofText(marks).maxLines.singleOrNull()?.count

    private companion object {
        /**
         * Where a mark starts, at the start of the name or after a space: with a value, or alone
         * before another one or the end, as `call @data now` is a text.
         */
        val Mark: Regex =
            listOf(PenpotMarks.Lines, PenpotMarks.Data, PenpotMarks.Text, PenpotMarks.Plural)
                .joinToString("|")
                .let { Regex("""(?:^|\s)@($it)(?=\s*(?::|$|@($it)\b))""", RegexOption.IGNORE_CASE) }
    }
}

/**
 * The layer name of a copy, with the marks that say what only that copy is, not every copy of its
 * component, as `status @text-field: multiline`. The [name] is the layer name without them, and
 * each mark starts at an `@` after a space, or at the start of the name. [PenpotMarks.ofCopy] reads
 * them with the rules of the marks of a main.
 */
internal class PenpotCopyMarks(layerName: String) {

    /** The layer name without its marks, as `status`. */
    val name: String

    /** Each mark as it is written, as `@text-field: multiline`. */
    val marks: List<String>

    init {
        val parts: List<String> = MarkStart.split(layerName)
        name = parts.first().trim()
        marks = parts.drop(1).map { "@${it.trim()}" }
    }

    private companion object {
        /** Where a mark starts: an `@` at the start of the name or after a space. */
        val MarkStart: Regex = Regex("""(?:^|\s)@""")
    }
}
