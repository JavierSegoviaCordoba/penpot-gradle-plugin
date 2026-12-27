package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarCode.Parameter

internal fun PenpotCalendarCode.cellParameters(): List<Parameter> =
    listOfNotNull(weekday.takeIf { itemHasWeekday }) + itemFunctions + onClick + isEnabled

/** The call of the [cell] of [day]. */
internal fun PenpotCalendarCode.cellCall(pad: String, day: String): String = buildString {
    appendLine("$pad$cell(")
    appendLine("$pad    ${if (isMonth) "day" else date} = $day,")
    if (isMonth) appendLine("$pad    firstDayOfWeek = state.firstDayOfWeek,")
    cellParameters().forEach { appendLine("$pad    ${it.name} = ${it.name},") }
    appendLine("$pad)")
}

/** The column of a day, or of a month, with the copy of its component in the center. */
internal fun PenpotCalendarCode.cell(): String = buildString {
    appendLine("/** A $what in the center of its column, which is clicked whole. */")
    appendLine("@Composable")
    appendLine("private fun $cell(")
    if (isMonth) {
        appendLine("    day: CalendarDay,")
        appendLine("    firstDayOfWeek: DayOfWeek,")
    } else {
        appendLine("    $date: $dateType,")
    }
    cellParameters().forEach { appendLine("    ${it.name}: ${it.type},") }
    appendLine(") {")
    if (isMonth) {
        appendLine("    val date: LocalDate = day.date")
        appendLine("    // The days of the other months only keep their places")
        appendLine("    val isInMonth: Boolean = day.position == DayPosition.MonthDate")
    }
    val call = "$click?.let { { it($date) } }"
    appendLine("    ${prefix}CalendarCell(")
    appendLine("        onClick = ${if (isMonth) "if (isInMonth) $call else null" else call},")
    appendLine("        enabled = $enabled($date),")
    // A day that is a clickable component draws the effects of the click of its column
    val hasEffects: Boolean =
        item.parameters.any { it.name == PenpotCalendarParameter.InteractionSource }
    if (!hasEffects) appendLine("        shape = ${pressShape()},")
    val sizing: List<String> =
        listOfNotNull(
            style.itemWidth?.let { "widthIn(max = $it)" },
            "fillMaxWidth()",
            style.itemRatio?.let { "aspectRatio($it)" },
        )
    appendLine("        sizing = Modifier.${sizing.joinToString(".")},")
    if (isMonth && style.rowGap != null) {
        appendLine("        topPadding =")
        appendLine("            if (day.isIn${prefix}CalendarFirstRow(firstDayOfWeek)) 0.dp")
        appendLine("            else ${style.rowGap},")
    }
    appendLine(if (hasEffects) "    ) { interactionSource ->" else "    ) {")
    val pad: String = if (isMonth) "            " else "        "
    if (isMonth) appendLine("        if (isInMonth) {")
    appendLine("$pad${item.function}(")
    itemParameters.forEach { appendLine("$pad    ${it.parameter.name} = ${it.argument},") }
    if (item.parameters.any { it.name == PenpotCalendarParameter.ClickCallback }) {
        appendLine("$pad    onClick = null,")
    }
    if (hasEffects) {
        val source: String = PenpotCalendarParameter.InteractionSource
        appendLine("$pad    $source = $source,")
    }
    appendLine("$pad)")
    if (isMonth) appendLine("        }")
    appendLine("    }")
    appendLine("}")
}

/** The shape of the press of a day, the one of its component if its variants share it. */
internal fun PenpotCalendarCode.pressShape(): String =
    item.parameters.firstOrNull { it.name == "shape" }?.default?.takeIf { "when" !in it }
        ?: "RectangleShape"
