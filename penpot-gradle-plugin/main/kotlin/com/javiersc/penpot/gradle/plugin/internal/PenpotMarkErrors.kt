package com.javiersc.penpot.gradle.plugin.internal

/**
 * Why the `@enter` of a main doesn't fit it: Enter is a key of a text field of one line, or it
 * clicks a button.
 */
internal fun PenpotMarks.enterErrors(): List<String> {
    val enter: PenpotEnter = enter ?: return emptyList()
    val written: String = PenpotMarks.said(PenpotMarks.Enter, enter.value)
    val subject: String = place.subject
    return when {
        textField == PenpotTextField.Multiline ->
            listOf(
                "$subject has `$written` and `${PenpotMarks.said(PenpotMarks.TextField, textField.value)}`: Enter " +
                    "writes a new line in a field of several lines, so remove `$written`"
            )
        textField != null -> emptyList()
        clickable == PenpotClickable.Button && enter == PenpotEnter.Submit -> emptyList()
        else ->
            listOf(
                "$subject has `$written` without `${PenpotMarks.said(PenpotMarks.TextField)}`: Enter is a key of " +
                    "a text field, or `${PenpotMarks.said(PenpotMarks.Enter, PenpotEnter.Submit.value)}` on a " +
                    "`${PenpotMarks.said(PenpotMarks.Clickable, PenpotClickable.Button.value)}` is the button that " +
                    "Enter clicks"
            )
    }
}

/**
 * Why `@select-on-focus` or `@key` don't fit a main: they are what its text field does, and `@key:
 * enter` is what `@enter` says.
 */
internal fun PenpotMarks.fieldErrors(): List<String> {
    val errors: MutableList<String> = mutableListOf()
    val subject: String = place.subject
    val field: Boolean = textField != null && textField != PenpotTextField.Code
    if (selectOnFocus && !field) {
        errors +=
            "$subject has `${PenpotMarks.said(PenpotMarks.SelectOnFocus)}` without `${PenpotMarks.said(PenpotMarks.TextField)}`: it selects " +
                "the text of a field, so say that the component is a field, or remove it"
    }
    listOfNotNull(
            PenpotMarks.said(PenpotMarks.Focused, focusedChange).takeIf { focused },
            error?.let { PenpotMarks.said(PenpotMarks.Error, it) },
        )
        .filter { !field }
        .forEach { written ->
            errors +=
                "$subject has `$written` without `${PenpotMarks.said(PenpotMarks.TextField)}`: it is a state of a text " +
                    "field, so say that the component is a field, or remove it"
        }
    if (keys.isNotEmpty() && !field) {
        errors +=
            "$subject has `${PenpotMarks.said(PenpotMarks.Key, keys.first().value)}` without `${PenpotMarks.said(PenpotMarks.TextField)}`: " +
                "the keys act while a field has the focus, so say that the component is a field, " +
                "or remove it"
    }
    val enterKey: PenpotKeyBinding? = keys.firstOrNull { it.key == PenpotKey.Enter }
    if (enterKey != null && enter != null) {
        errors +=
            "$subject has `${PenpotMarks.said(PenpotMarks.Key, enterKey.value)}` and `${PenpotMarks.said(PenpotMarks.Enter, enter.value)}`: " +
                "keep one"
    }
    return errors
}

/** Why this place can't have the mark [key] with this [value], or null if it can. */
internal fun PenpotMarks.markError(key: String, value: String?): String? {
    val written = "`${PenpotMarks.said(key, value)}`"
    val isYear: Boolean = value.equals(PenpotCalendarView.Year.value, ignoreCase = true)
    val hasState: Boolean =
        !value.isNullOrEmpty() && !value.equals(PenpotClickable.Button.value, ignoreCase = true)
    return when {
        place == PenpotMarks.Place.Main && key == PenpotMarks.Calendar && isYear ->
            "${place.subject} has $written, but a year is a board of a screen with the twelve " +
                "copies of a month: say it in that board, or say here " +
                "`${PenpotMarks.said(key, PenpotCalendarView.Months.value)}`, the twelve months " +
                "without their days"
        place == PenpotMarks.Place.Board && key == PenpotMarks.Calendar && !isYear ->
            "${place.subject} has $written, but a board of a screen is only a year: say it in a " +
                "component, and draw a copy of it"
        place == PenpotMarks.Place.Layer && key == PenpotMarks.Clickable && hasState ->
            "${place.subject} has $written, but a layer inside a component has no selected state: " +
                "make it a copy of a component that is clicked so"
        key !in PenpotMarkSets.Keys && key !in customMarks ->
            "${place.subject} has $written, which the build doesn't know: declare it with " +
                "`customMarks(\"$key\")`"
        !takes(key, value) ->
            "${place.subject} has $written, which it can't be: say it in its component, or make it " +
                "a copy of one that is it"
        !isValue(key, value) -> "${place.subject} has $written, whose value isn't valid"
        else -> null
    }
}

/** If this place can have the mark [key]. */
private fun PenpotMarks.takes(key: String, value: String?): Boolean =
    when (place) {
        PenpotMarks.Place.Main ->
            key in customMarks ||
                key in
                    PenpotMarkSets.Keys -
                        PenpotMarkSets.WordMarks -
                        setOf(PenpotMarks.Title, PenpotMarks.Entry, PenpotMarks.Action)
        PenpotMarks.Place.Copy ->
            key in customMarks ||
                key == PenpotMarks.NotClickable && value == null ||
                key in
                    PenpotMarkSets.Keys -
                        PenpotMarkSets.MainOnly -
                        PenpotMarkSets.WordMarks -
                        (PenpotMarkSets.ScreenMarks - PenpotMarks.State)
        PenpotMarks.Place.Layer -> key in PenpotMarkSets.LayerMarks
        PenpotMarks.Place.Board -> key in PenpotMarkSets.BoardMarks
        PenpotMarks.Place.Text -> key in PenpotMarkSets.TextMarks
        PenpotMarks.Place.Screen -> key in PenpotMarkSets.ScreenMarks
    }

private fun PenpotMarks.isValue(key: String, value: String?): Boolean {
    fun isOneOf(values: List<String?>): Boolean = values.any { it.equals(value, ignoreCase = true) }
    return when (key) {
        in customMarks,
        in PenpotMarkSets.WithoutValue -> value == null
        PenpotMarks.Codegen -> isOneOf(listOf("skip"))
        PenpotMarks.Clickable -> isOneOf(PenpotClickable.entries.map { it.value })
        PenpotMarks.TextField -> isOneOf(PenpotTextField.entries.map { it.value })
        PenpotMarks.Material -> isOneOf(PenpotMaterial3Component.entries.map { it.officialName })
        PenpotMarks.Enter -> isOneOf(PenpotEnter.entries.map { it.value })
        PenpotMarks.Focus -> isOneOf(PenpotFocus.entries.map { it.value })
        PenpotMarks.Glow -> isOneOf(PenpotGlow.entries.map { it.value })
        PenpotMarks.PictureHover ->
            value != null && value.split(",").all { PenpotPictureHover.of(it) != null }
        PenpotMarks.Scroll -> isOneOf(PenpotScroll.entries.map { it.value })
        PenpotMarks.Calendar -> isOneOf(PenpotCalendarView.entries.map { it.value })
        PenpotMarks.Key -> PenpotKeyBinding.of(value) != null
        PenpotMarks.Focused -> value == null || PenpotFocusedChange.of(value) != null
        PenpotMarks.Scaled -> PenpotStateVariant.of(value) != null
        PenpotMarks.Lines -> PenpotLines.of(value) != null
        PenpotMarks.Plural -> {
            val forms: List<String> = value.orEmpty().split("|").map(String::trim)
            forms.size == 2 && forms.all(String::isNotEmpty)
        }
        PenpotMarks.Missing,
        PenpotMarks.Action,
        PenpotMarks.Entry -> true
        PenpotMarks.State ->
            if (place == PenpotMarks.Place.Screen) value != "" else !value.isNullOrEmpty()
        PenpotMarks.Data,
        PenpotMarks.Text -> value != ""
        PenpotMarks.NotClickable ->
            !value.isNullOrEmpty() || value == null && place == PenpotMarks.Place.Copy
        else -> !value.isNullOrEmpty()
    }
}
