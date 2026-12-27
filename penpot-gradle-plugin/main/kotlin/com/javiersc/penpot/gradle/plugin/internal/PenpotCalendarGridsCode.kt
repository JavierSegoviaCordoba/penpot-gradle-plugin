package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarCode.Companion.MinMonthWidth

/** One month, as large as in the design or smaller in less width: see [monthParameters]. */
internal fun PenpotCalendarCode.scaledMonth(): String = buildString {
    appendLine("    BoxWithConstraints(modifier = modifier, propagateMinConstraints = true) {")
    appendLine("        val fullWidth: Dp = ${style.minWidth}")
    appendLine("        ${prefix}CalendarScaled(")
    appendLine("            width = if ($MinMonthWidth < fullWidth) maxWidth else fullWidth,")
    appendLine("            fullWidth = fullWidth,")
    appendLine("        ) {")
    cardCall(
        pad = " ".repeat(12),
        month = "state.firstVisibleMonth.yearMonth",
        modifier = "Modifier.fillMaxWidth()",
    ) {
        append(monthPager(" ".repeat(16)))
    }
    appendLine("        }")
    appendLine("    }")
}

internal fun PenpotCalendarCode.monthPager(pad: String): String = buildString {
    appendLine("${pad}HorizontalCalendar(")
    appendLine("$pad    modifier = Modifier.fillMaxWidth(),")
    appendLine("$pad    state = state,")
    appendLine("$pad    userScrollEnabled = userScrollEnabled,")
    appendLine("$pad    dayContent = { day ->")
    append(cellCall("$pad        ", "day"))
    appendLine("$pad    },")
    appendLine("$pad)")
}

internal fun PenpotCalendarCode.weekPager(): String = buildString {
    appendLine("        WeekCalendar(")
    appendLine("            modifier = Modifier.fillMaxWidth(),")
    appendLine("            state = state,")
    appendLine("            userScrollEnabled = userScrollEnabled,")
    appendLine("            dayContent = { day ->")
    append(cellCall(" ".repeat(16), "day.date"))
    appendLine("            },")
    appendLine("        )")
}

internal fun PenpotCalendarCode.monthGrid(): String = buildString {
    appendLine("        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {")
    appendLine("            val spacing: Dp = ${style.columnGap ?: "0.dp"}")
    appendLine("            val columns: Int =")
    columns(
        pad = " ".repeat(16),
        minWidth = style.itemMinWidth.orEmpty(),
        spacing = "spacing",
        max = style.columns,
    )
    val rowGap: String = style.rowGap ?: "0.dp"
    appendLine("            Column(verticalArrangement = Arrangement.spacedBy($rowGap)) {")
    appendLine("                (1..12).chunked(columns).forEach { months ->")
    appendLine("                    Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {")
    appendLine("                        months.forEach { month ->")
    appendLine("                            Box(modifier = Modifier.weight(1f)) {")
    append(cellCall(" ".repeat(32), "YearMonth(year, month)"))
    appendLine("                            }")
    appendLine("                        }")
    appendLine("                    }")
    appendLine("                }")
    appendLine("            }")
    appendLine("        }")
}
