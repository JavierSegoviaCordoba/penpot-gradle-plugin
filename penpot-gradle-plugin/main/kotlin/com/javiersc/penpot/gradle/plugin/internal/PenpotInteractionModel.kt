package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.Serializable

/**
 * What a component clicked whole is, from the `as` of its `click` in Penpot Blueprint: its [role]
 * for accessibility, as `Role.Button`.
 */
internal enum class PenpotClickable(
    /** Its name in Blueprint, or null for a click that only a link says. */
    val value: String?,
    val role: String?,
    /** It is one of several, so it has a selected state, with Compose's `selectable`. */
    val isSelectable: Boolean = false,
    /** It is on or off, with Compose's `toggleable`. */
    val isToggleable: Boolean = false,
) {
    /** A layer with a link, whose component doesn't say what it is. */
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

/** What the text of a component edits, from the `type` of its `field`. */
internal enum class PenpotTextField(
    val value: String,
    /** The `KeyboardType` of Compose with its keys, or null with the ones of any text. */
    val keyboardType: String? = null,
) {
    Plain("text"),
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
    Multiline("lines"),
    /** One of a list is chosen: nothing is written in it, and all of it opens the list. */
    Choice("choice"),
}

/** The calendar that a component or a board is, from the `view` of its `calendar`. */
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

/** What Enter does in a text field, from the `enter` of its `keyboard`. */
internal enum class PenpotEnter(val value: String) {
    /** It moves the focus to the next layer that takes it, in the order of the layers. */
    Next("next"),
    /** It clicks the button of the board. On a button, it says that it is that one. */
    Submit("submit"),
}

/** A key, as `arrow-up`, with the Compose `Key` that it is. */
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

/** What a key does while its field has the focus, as `increment`. */
internal enum class PenpotKeyAction(val value: String) {
    /** It adds one to the number of the field, up to `maxValue`. */
    Increment("increment"),
    /** It takes one from the number of the field, down to `minValue`. */
    Decrement("decrement"),
    /** It moves the focus to the next layer that takes it. */
    Next("next"),
    /** It moves the focus to the previous layer that takes it. */
    Previous("previous"),
    /** It clicks the button of the board, as Enter with `submit`. */
    Submit("submit"),
    /** It calls `onDismiss`, as closing what is open. */
    Dismiss("dismiss"),
}

/** A key and what it does, from the `keys` of a `keyboard`. */
@Serializable
internal data class PenpotKeyBinding(val key: PenpotKey, val action: PenpotKeyAction) {

    /** For a message, as `arrow-up = increment`. */
    val value: String
        get() = "${key.value} = ${action.value}"
}

/**
 * The variants of a component whose [property] is [drawn], which are only another drawing of it, as
 * the smaller one of a calendar, or the ones of a field with the focus or with an error.
 */
@Serializable
internal data class PenpotStateVariant(val property: String, val drawn: String) {

    /** As Penpot Blueprint writes it, as `size = compact`. */
    val value: String
        get() = "$property = $drawn"

    /** If a variant with these [properties] is this one. */
    fun isOf(properties: Map<String, String>): Boolean = properties[property] == drawn

    companion object {
        /** The property and the value of what Blueprint writes, or null if it isn't a variant. */
        fun of(written: String): PenpotStateVariant? {
            val parts: List<String> = written.split("=").map { it.trim() }
            return if (parts.size != 2 || parts.any(String::isEmpty)) null
            else PenpotStateVariant(parts[0], parts[1])
        }
    }
}

/** How many lines a text can have in the code. */
internal object PenpotLines {
    /** The lines of a text that takes all the ones that it needs. */
    const val All: Int = Int.MAX_VALUE

    /** The number of [count] lines in the code. */
    fun code(count: Int): String = if (count == All) "Int.MAX_VALUE" else "$count"
}

/** What a screen leaves free for a bar of the system. */
internal enum class PenpotSystemBar(val value: String) {
    Status("status"),
    Navigation("navigation"),
    /** The space of a bar that is over the content of its screen. */
    Pinned("pinned"),
}
