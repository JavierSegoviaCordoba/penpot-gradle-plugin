package com.javiersc.penpot.gradle.plugin.internal

/**
 * Why the `@enter` of a main doesn't fit it: Enter is a key of a text field of one line, or it
 * clicks a button.
 */
internal fun PenpotMarks.enterErrors(): List<String> {
    val enter: PenpotEnter = enter ?: return emptyList()
    val written: String = PenpotMarks.mark(PenpotMarks.Enter, enter.value)
    val subject: String = place.subject
    return when {
        textField == PenpotTextField.Multiline ->
            listOf(
                "$subject has `$written` and `${PenpotMarks.mark(PenpotMarks.TextField, textField.value)}`: Enter " +
                    "writes a new line in a field of several lines, so remove `$written`"
            )
        textField != null -> emptyList()
        clickable == PenpotClickable.Button && enter == PenpotEnter.Submit -> emptyList()
        else ->
            listOf(
                "$subject has `$written` without `${PenpotMarks.mark(PenpotMarks.TextField)}`: Enter is a key of " +
                    "a text field, or `${PenpotMarks.mark(PenpotMarks.Enter, PenpotEnter.Submit.value)}` on a " +
                    "`${PenpotMarks.mark(PenpotMarks.Clickable, PenpotClickable.Button.value)}` is the button that " +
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
            "$subject has `${PenpotMarks.mark(PenpotMarks.SelectOnFocus)}` without `${PenpotMarks.mark(PenpotMarks.TextField)}`: it selects " +
                "the text of a field, so mark the component as a field, or remove it"
    }
    listOfNotNull(
            PenpotMarks.mark(PenpotMarks.Focused, focusedChange).takeIf { focused },
            error?.let { PenpotMarks.mark(PenpotMarks.Error, it) },
        )
        .filter { !field }
        .forEach { written ->
            errors +=
                "$subject has `$written` without `${PenpotMarks.mark(PenpotMarks.TextField)}`: it is a state of a text " +
                    "field, so mark the component as a field, or remove it"
        }
    if (keys.isNotEmpty() && !field) {
        errors +=
            "$subject has `${PenpotMarks.mark(PenpotMarks.Key, keys.first().value)}` without `${PenpotMarks.mark(PenpotMarks.TextField)}`: " +
                "the keys act while a field has the focus, so mark the component as a field, " +
                "or remove it"
    }
    val enterKey: PenpotKeyBinding? = keys.firstOrNull { it.key == PenpotKey.Enter }
    if (enterKey != null && enter != null) {
        errors +=
            "$subject has `${PenpotMarks.mark(PenpotMarks.Key, enterKey.value)}` and `${PenpotMarks.mark(PenpotMarks.Enter, enter.value)}`: " +
                "keep one"
    }
    return errors
}

/** Why a [line] that starts with `@` isn't a mark, or null if it is one. */
internal fun PenpotMarks.markError(line: String, key: String, value: String?): String? {
    val keys: List<String> = PenpotMarkSets.Keys + customMarks
    if (key in keys) {
        if (place == PenpotMarks.Place.Screen && key !in PenpotMarkSets.ScreenMarks) {
            return "${place.subject} has `$line`, but a whole screen is only marked as " +
                "`${PenpotMarks.mark(PenpotMarks.UnderConstruction)}`, with its title, as " +
                "`${PenpotMarks.mark(PenpotMarks.Title, "Start")}`, as opened from outside the app, with " +
                "`${PenpotMarks.mark(PenpotMarks.Entry)}`, or as the state of another screen, with " +
                "`${PenpotMarks.mark(PenpotMarks.State)}`: remove the mark"
        }
        if (key == PenpotMarks.Entry && place != PenpotMarks.Place.Screen) {
            return "${place.subject} has `$line`, which is a mark of a whole screen: write it " +
                "in the name of its board, after its width, as " +
                "`Home [wide] ${PenpotMarks.mark(PenpotMarks.Entry)}`, or remove it"
        }
        if (key == PenpotMarks.Action && place == PenpotMarks.Place.Main) {
            return "${place.subject} has `$line`, but what a click does in the app is said " +
                "where the button is used: write it in the name of its copy in a screen, or " +
                "in the name of a copy or a layer inside another component, as " +
                "`pay ${PenpotMarks.mark(PenpotMarks.Action, "pays")}`, and not in the component itself"
        }
        if (key == PenpotMarks.Title && place != PenpotMarks.Place.Screen) {
            return "${place.subject} has `$line`, which is a mark of a whole screen: write it " +
                "in the name of its board, after its width, as " +
                "`Home [wide] ${PenpotMarks.mark(PenpotMarks.Title, "Start")}`, or remove it"
        }
        if (
            key == PenpotMarks.UnderConstruction &&
                place != PenpotMarks.Place.Screen &&
                place != PenpotMarks.Place.Main
        ) {
            return "${place.subject} has `$line`, which is a mark of a whole screen: write it " +
                "in the name of its board, after its width, as " +
                "`Home [wide] ${PenpotMarks.mark(PenpotMarks.UnderConstruction)}`, or remove it"
        }
        if (
            key == PenpotMarks.Lines &&
                (place == PenpotMarks.Place.Layer || place == PenpotMarks.Place.Board)
        ) {
            return "${place.subject} has `$line`, but only a text has lines: write the mark in " +
                "the name of the text, as `title ${PenpotMarks.mark(PenpotMarks.Lines, "2")}`"
        }
        if (key == PenpotMarks.Calendar && valueError(key, value) == null) {
            val isYear: Boolean = value.equals(PenpotCalendarView.Year.value, ignoreCase = true)
            if (place == PenpotMarks.Place.Main && isYear) {
                return "${place.subject} has `$line`, but a year is a board of a screen with " +
                    "the twelve copies of a component marked as " +
                    "`${PenpotMarks.mark(PenpotMarks.Calendar, PenpotCalendarView.Month.value)}`: write the mark in " +
                    "the name of that board, or " +
                    "`${PenpotMarks.mark(PenpotMarks.Calendar, PenpotCalendarView.Months.value)}` for the twelve " +
                    "months without their days"
            }
            if (place == PenpotMarks.Place.Board && !isYear) {
                return "${place.subject} has `$line`, but a board of a screen is only a " +
                    "`${PenpotMarks.mark(PenpotMarks.Calendar, PenpotCalendarView.Year.value)}`: write the mark in the " +
                    "annotation of the main of a component, and draw a copy of it"
            }
        }
        if (place == PenpotMarks.Place.Layer && key !in PenpotMarkSets.LayerMarks) {
            return "${place.subject} has `$line`, but a layer inside a component that isn't a " +
                "copy is only marked as clicked, with `${PenpotMarks.mark(PenpotMarks.Clickable)}` or " +
                "`${PenpotMarks.mark(PenpotMarks.Clickable, PenpotClickable.Button.value)}`, as scrolled, with " +
                "`${PenpotMarks.mark(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)}`, as turning, with " +
                "`${PenpotMarks.mark(PenpotMarks.Spin)}`, or as a picture with a glow, with " +
                "`${PenpotMarks.mark(PenpotMarks.Glow, PenpotGlow.Reflection.value)}`: move the mark to the annotation of its main, or remove it"
        }
        if (place == PenpotMarks.Place.Board && key !in PenpotMarkSets.BoardMarks) {
            return "${place.subject} has `$line`, but a board of a screen that isn't a copy " +
                "is only marked as scrolled, with " +
                "`${PenpotMarks.mark(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)}`, as a calendar, with " +
                "`${PenpotMarks.mark(PenpotMarks.Calendar, PenpotCalendarView.Year.value)}`, as the one of a picture " +
                "with a glow, with `${PenpotMarks.mark(PenpotMarks.Glow, PenpotGlow.Reflection.value)}`, as " +
                "navigation, with " +
                "`${PenpotMarks.mark(PenpotMarks.Navigation)}`, or with what its texts are, with `${PenpotMarks.mark(PenpotMarks.Data)}` or " +
                "`${PenpotMarks.mark(PenpotMarks.Text)}`: make it a copy of a component marked as `$line`, or remove it"
        }
        if (
            place == PenpotMarks.Place.Board &&
                (key == PenpotMarks.Data || key == PenpotMarks.Text) &&
                value != null
        ) {
            return "${place.subject} has `$line`, but it says what all of its texts are: " +
                "write `${PenpotMarks.mark(key)}`, or write the mark in the name of the text"
        }
        if (place == PenpotMarks.Place.Text && key == PenpotMarks.Data && value != null) {
            return "${place.subject} has `$line`, and the mark is already of this text: " +
                "write `${PenpotMarks.mark(PenpotMarks.Data)}`"
        }
        if (
            place == PenpotMarks.Place.Layer &&
                key == PenpotMarks.Clickable &&
                !value.isNullOrEmpty() &&
                !value.equals(PenpotClickable.Button.value, ignoreCase = true)
        ) {
            return "${place.subject} has `$line`, but a layer inside a component has no " +
                "selected state: write `${PenpotMarks.mark(PenpotMarks.Clickable)}` or " +
                "`${PenpotMarks.mark(PenpotMarks.Clickable, PenpotClickable.Button.value)}`, or make it a copy of a " +
                "component marked as `$line`"
        }
        if (place == PenpotMarks.Place.Text && key !in PenpotMarkSets.TextMarks) {
            return "${place.subject} has `$line`, but a text is only marked with the most " +
                "lines that it takes, as `${PenpotMarks.mark(PenpotMarks.Lines, "2")}`, or with what it is, with " +
                "`${PenpotMarks.mark(PenpotMarks.Data)}`, `${PenpotMarks.mark(PenpotMarks.Text)}` or `${PenpotMarks.mark(PenpotMarks.Plural)}`: remove the mark"
        }
        if (
            place == PenpotMarks.Place.Text &&
                key == PenpotMarks.Lines &&
                PenpotLines.of(value)?.layer != null
        ) {
            return "${place.subject} has `$line`, which names a text, and the mark is already " +
                "of this one: write `${PenpotMarks.mark(PenpotMarks.Lines, "2")}`"
        }
        if (place == PenpotMarks.Place.Copy && key == PenpotMarks.NotClickable && value == null) {
            return null
        }
        if (place == PenpotMarks.Place.Copy && key in PenpotMarkSets.MainOnly) {
            return "${place.subject} has `$line`, which says how its component is generated, " +
                "so it is only a mark of the annotation of its main: move it there, or remove it"
        }
        return valueError(key, value)
    }
    val closest: String = keys.minBy { key.distanceTo(it) }
    val suggestion: String =
        if (key.distanceTo(closest) > PenpotMarks.SimilarLetters) ""
        else {
            val valid: String? = value.takeIf { valueError(closest, it) == null }
            "did you mean `${PenpotMarks.mark(closest, valid)}`? The "
        }
    return "${place.subject} has the unknown mark `$line`: " +
        "${suggestion.ifEmpty { "the " }}marks are ${keys.joinToString { "`${PenpotMarks.mark(it)}`" }}; " +
        "declare one of the project with `customMarks(\"…\")` in `components {}` of `penpot {}`"
}

/** Why a [line] without `@` isn't free text: it is exactly a valid mark without it. */
internal fun PenpotMarks.missingSignError(line: String, key: String, value: String?): String? {
    val isExact: Boolean =
        line == PenpotMarks.mark(key, value).removePrefix(PenpotMarks.Sign) &&
            // The title is only a mark of a screen, so here it is free text, and `data` and
            // `string` are words of any text
            (key in
                PenpotMarkSets.Keys -
                    (setOf(
                        PenpotMarks.Title,
                        PenpotMarks.Data,
                        PenpotMarks.Text,
                        PenpotMarks.Plural,
                    ) + PenpotMarkSets.NavigationWords) || key in customMarks) &&
            (key in PenpotMarkSets.NamedValues ||
                key == PenpotMarks.Material ||
                line == line.lowercase()) &&
            valueError(key, value) == null
    return if (isExact) {
        "the annotation has `$line` without the `${PenpotMarks.Sign}`: write `${PenpotMarks.mark(key, value)}`"
    } else {
        null
    }
}

internal fun PenpotMarks.valueError(key: String, value: String?): String? {
    if (key in customMarks || key in PenpotMarkSets.WithoutValue) {
        return if (value == null) null
        else
            "${place.subject} has a value in `${PenpotMarks.mark(key)}`, which takes none: write " +
                "`${PenpotMarks.mark(key)}`"
    }
    val values: List<String?> =
        when (key) {
            PenpotMarks.Codegen -> listOf("skip")
            PenpotMarks.Clickable -> PenpotClickable.entries.map { it.value }
            PenpotMarks.TextField -> PenpotTextField.entries.map { it.value }
            PenpotMarks.Material -> PenpotMaterial3Component.entries.map { it.officialName }
            PenpotMarks.Enter -> PenpotEnter.entries.map { it.value }
            PenpotMarks.Focus -> PenpotFocus.entries.map { it.value }
            PenpotMarks.Glow -> PenpotGlow.entries.map { it.value }
            PenpotMarks.Scroll -> PenpotScroll.entries.map { it.value }
            PenpotMarks.Calendar -> PenpotCalendarView.entries.map { it.value }
            PenpotMarks.Key -> {
                return if (PenpotKeyBinding.of(value) != null) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key, value)}`, which isn't a key and what it " +
                        "does: write `${PenpotMarks.mark(key, "<key> = <action>")}`, as " +
                        "`${PenpotMarks.mark(key, "arrow-up = increment")}`, with a key of " +
                        PenpotKey.entries.joinToString { it.value } +
                        ", and an action of " +
                        PenpotKeyAction.entries.joinToString { it.value }
            }
            PenpotMarks.Focused -> {
                return when {
                    value == null || PenpotFocusedChange.of(value) != null -> null
                    value.isEmpty() ->
                        "${place.subject} has `${PenpotMarks.mark(key)}:` without a token: write " +
                            "`${PenpotMarks.mark(key)}`, or " +
                            "`${PenpotMarks.mark(key, "motion.fast")}` with a number token of its " +
                            "milliseconds"
                    else ->
                        "${place.subject} has `${PenpotMarks.mark(key, value)}`, which isn't a " +
                            "variant and a token: write " +
                            "`${PenpotMarks.mark(key, "state = typing | motion.fast")}`, with a " +
                            "number token of its milliseconds"
                }
            }
            PenpotMarks.Error -> {
                return if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a text: write the name of " +
                        "the one with the message, as `${PenpotMarks.mark(key, "supporting")}`"
            }
            PenpotMarks.Collapse -> {
                return if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a text: write the name of " +
                        "the one that it hides, as `${PenpotMarks.mark(key, "label")}`"
            }
            PenpotMarks.AccessibleName -> {
                return if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a text: write what it " +
                        "is for who can't see it, as `${PenpotMarks.mark(key, "Previous day")}`"
            }
            PenpotMarks.Title -> {
                return if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a text: write what the " +
                        "buttons that go to the screen say, as `${PenpotMarks.mark(key, "Start")}`, or " +
                        "remove it, and they say its name"
            }
            PenpotMarks.Navigate -> {
                return PenpotMarks.navigateError(value.orEmpty())?.let {
                    "${place.subject} has `${PenpotMarks.mark(key, value)}`, which $it"
                }
            }
            PenpotMarks.State -> {
                // On a screen it may say which one is its screen, and else it is its name
                return if (place == PenpotMarks.Place.Screen) {
                    if (value == null || value.isNotEmpty()) null
                    else
                        "${place.subject} has `${PenpotMarks.mark(key)}:` without a screen: write " +
                            "`${PenpotMarks.mark(key)}`, or the screen that it is a state of, as " +
                            "`${PenpotMarks.mark(key, "Log in")}`"
                } else if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a state: write the one of " +
                        "the screen that the click goes to, as `${PenpotMarks.mark(key, "Paid")}`, next " +
                        "to its `${PenpotMarks.mark(PenpotMarks.Navigate, "Orders")}`"
            }
            PenpotMarks.External -> {
                return if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a name: write where the " +
                        "click leaves the app to, as `${PenpotMarks.mark(key, "Google")}`"
            }
            PenpotMarks.Missing,
            PenpotMarks.Action,
            PenpotMarks.Entry -> return null
            PenpotMarks.Data,
            PenpotMarks.Text -> {
                return if (value == null || value.isNotEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}:` without a value: write " +
                        "`${PenpotMarks.mark(key)}`, or the texts that it is of, as `${PenpotMarks.mark(key, "title")}`"
            }
            PenpotMarks.Plural -> {
                val forms: List<String> = value.orEmpty().split("|").map(String::trim)
                return if (forms.size == 2 && forms.all(String::isNotEmpty)) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key, value)}`, which isn't the text for one " +
                        "and the text for the others: write " +
                        "`${PenpotMarks.mark(key, "{count} seat | {count} seats")}`"
            }
            PenpotMarks.Scaled -> {
                return if (PenpotStateVariant.of(value) != null) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key, value)}`, which isn't a property and " +
                        "its value: write `${PenpotMarks.mark(key, "<property> = <value>")}`, as " +
                        "`${PenpotMarks.mark(key, "size = compact")}`"
            }
            PenpotMarks.Shrink -> {
                return if (PenpotShrink.of(value) != null) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key, value)}`, which isn't a text and its " +
                        "smallest size: write `${PenpotMarks.mark(key, "<text> = <typography token>")}`, " +
                        "as `${PenpotMarks.mark(key, "value = type.title")}`"
            }
            PenpotMarks.Lines -> {
                return if (PenpotLines.of(value) != null) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key, value)}`, which isn't a maximum of " +
                        "lines: write a number from 1, as `${PenpotMarks.mark(key, "2")}`" +
                        if (place == PenpotMarks.Place.Text) ""
                        else ", or `${PenpotMarks.mark(key, "title = 2")}` for one of its texts"
            }
            else -> {
                val what: String =
                    if (key == PenpotMarks.NotFocusable) "that the focus skips"
                    else "that isn't clicked"
                return if (!value.isNullOrEmpty()) null
                else
                    "${place.subject} has `${PenpotMarks.mark(key)}` without a layer: write the name of " +
                        "the layer $what, as `${PenpotMarks.mark(key, "action")}`"
            }
        }
    if (values.any { it.equals(value, ignoreCase = true) }) return null
    val options: String = values.joinToString(" or ") { "`${PenpotMarks.mark(key, it)}`" }
    val what: String =
        if (value.isNullOrEmpty()) "`${PenpotMarks.mark(key)}` without a value"
        else "`${PenpotMarks.mark(key, value)}`, which isn't a value of `${PenpotMarks.mark(key)}`"
    return "${place.subject} has $what: write $options"
}
