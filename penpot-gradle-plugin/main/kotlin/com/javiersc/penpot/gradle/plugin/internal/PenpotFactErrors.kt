package com.javiersc.penpot.gradle.plugin.internal

/** Why what a [subject], as `the copy`, says of itself can't be together. */
internal fun PenpotFacts.errors(subject: String): List<String> = buildList {
    val click: PenpotFact.Click? = all.firstNotNullOfOrNull { it as? PenpotFact.Click }
    if (click != null && textField != null) {
        add(
            "$subject has `click` and `field`: a component is clicked whole or its text is " +
                "edited, so keep one"
        )
    }
    val hidden: List<PenpotFact> = all.filterIsInstance<PenpotFact.Collapses>()
    if (hidden.size > 1) add("$subject has ${hidden.written()}: keep one")
    lines
        .groupBy { it.layer }
        .filterValues { it.size > 1 }
        .forEach { (layer, counts) ->
            val what: String = if (layer == null) "a text" else "the text `$layer`"
            add("$subject has ${counts.written()}: $what has one maximum of lines, so keep one")
        }
}

/** Why what a copy says can't be: how a field is drawn is only of its component. */
internal fun PenpotFacts.copyErrors(): List<String> {
    val subject = "the copy"
    return errors(subject) +
        listOfNotNull(focused, error).map {
            "$subject has `${it.said}`, which it can't be: say it in its component"
        }
}

/** Why what a layer inside a component, which isn't a copy, says can't be. */
internal fun PenpotFacts.layerErrors(): List<String> {
    val subject = "the layer"
    val role: PenpotClickable? = clickable?.takeIf {
        it != PenpotClickable.Plain && it != PenpotClickable.Button
    }
    return errors(subject) +
        listOfNotNull(role).map {
            "$subject has `${PenpotFact.Click(it).said}`, but a layer inside a component has no " +
                "selected state: make it a copy of a component that is clicked so"
        }
}

/** Why what a component says of itself can't be together, or doesn't fit what it is. */
internal fun PenpotFacts.componentErrors(): List<String> {
    val subject = "the component"
    return errors(subject) +
        listOfNotNull(yearError(subject), enterError(subject)) +
        fieldErrors(subject)
}

/** Why what a board of a screen says can't be: a component has the other calendars. */
internal fun PenpotFacts.boardErrors(): List<String> {
    val view: PenpotCalendarView = calendar ?: return emptyList()
    if (view == PenpotCalendarView.Year) return emptyList()
    return listOf(
        "the board has `${PenpotFact.Calendar(view).said}`, but a board of a screen is only a " +
            "year: say it in a component, and draw a copy of it"
    )
}

/** Why what the whole board of a screen says can't be together. */
internal fun PenpotFacts.screenErrors(): List<String> {
    val opener: PenpotScreenFact = opener ?: return emptyList()
    val state: PenpotScreenFact = state ?: return emptyList()
    return listOf(
        "the screen has `${opener.said}` and `${state.said}`: a state is shown by its screen, " +
            "and a screen is opened from outside, so keep one"
    )
}

private fun PenpotFacts.yearError(subject: String): String? {
    if (calendar != PenpotCalendarView.Year) return null
    return "$subject has `${PenpotFact.Calendar(PenpotCalendarView.Year).said}`, but a year is a " +
        "board of a screen with the twelve copies of a month: say it in that board, or say here " +
        "`${PenpotFact.Calendar(PenpotCalendarView.Months).said}`, the twelve months without " +
        "their days"
}

/** Enter is a key of a text field of one line, or it clicks a button. */
private fun PenpotFacts.enterError(subject: String): String? {
    val enter: PenpotEnter = enter ?: return null
    val written: String = PenpotFact.Enter(enter).said
    return when {
        textField == PenpotTextField.Multiline ->
            "$subject has `$written` and `${PenpotFact.Field(PenpotTextField.Multiline).said}`: " +
                "Enter writes a new line in a field of several lines, so remove `$written`"
        textField != null -> null
        clickable == PenpotClickable.Button && enter == PenpotEnter.Submit -> null
        else ->
            "$subject has `$written` without `field`: Enter is a key of a text field, or " +
                "`${PenpotFact.Enter(PenpotEnter.Submit).said}` on a " +
                "`${PenpotFact.Click(PenpotClickable.Button).said}` is the button that Enter clicks"
    }
}

/** What only a text field does, and the key that does two things. */
private fun PenpotFacts.fieldErrors(subject: String): List<String> = buildList {
    // What a code has and its cells do by themselves is what its own rule says
    if (textField == null) {
        if (selectsAll) {
            add(
                "$subject has `${PenpotFact.SelectsAll.said}` without `field`: it selects the " +
                    "text of a field, so say that the component is a field, or remove it"
            )
        }
        listOfNotNull(focused, error).forEach { state ->
            add(
                "$subject has `${state.said}` without `field`: it is a state of a text field, so " +
                    "say that the component is a field, or remove it"
            )
        }
        keys.firstOrNull()?.let { key ->
            add(
                "$subject has `${PenpotFact.Key(key).said}` without `field`: the keys act while " +
                    "a field has the focus, so say that the component is a field, or remove it"
            )
        }
    }
    val enterKey: PenpotKeyBinding? = keys.firstOrNull { it.key == PenpotKey.Enter }
    val enter: PenpotEnter? = enter
    if (enterKey != null && enter != null) {
        val both: List<PenpotFact> = listOf(PenpotFact.Key(enterKey), PenpotFact.Enter(enter))
        add("$subject has ${both.written()}: keep one")
    }
}

private fun List<PenpotFact>.written(): String = joinToString(" and ") { "`${it.said}`" }
