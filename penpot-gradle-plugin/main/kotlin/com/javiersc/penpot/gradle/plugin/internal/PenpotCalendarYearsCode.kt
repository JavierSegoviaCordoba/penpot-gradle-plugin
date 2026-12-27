package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarCode.Companion.MinMonthWidth
import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarCode.Companion.decapitalized

internal fun PenpotCalendarCode.yearScroll(): String = buildString {
    sixWeeks()
    appendLine("    BoxWithConstraints(modifier = modifier) {")
    val shared: String = prefix.decapitalized()
    if (scaledWidth != null) {
        appendLine("        val layoutDirection: LayoutDirection = LocalLayoutDirection.current")
        appendLine("        val rowWidth: Dp =")
        appendLine("            maxWidth -")
        appendLine("                scrollPadding.calculateStartPadding(layoutDirection) -")
        appendLine("                scrollPadding.calculateEndPadding(layoutDirection)")
        appendLine("        val columns: Int =")
        appendLine("            ${shared}CalendarScaledColumns(")
        appendLine("                width = rowWidth,")
        appendLine("                minWidth = $MinMonthWidth,")
        appendLine("                fullWidth = ${style.minWidth},")
        appendLine("                spacing = columnSpacing,")
        appendLine("            )")
    }
    appendLine("        VerticalYearCalendar(")
    appendLine("            state = state,")
    if (scaledWidth != null) {
        appendLine("            monthColumns = columns,")
    } else {
        appendLine("            monthColumns =")
        columns(
            pad = " ".repeat(16),
            minWidth = style.minWidth.orEmpty(),
            spacing = "columnSpacing",
            max = null,
        )
    }
    appendLine("            calendarScrollPaged = false,")
    appendLine("            userScrollEnabled = userScrollEnabled,")
    appendLine("            contentPadding = scrollPadding,")
    appendLine("            monthVerticalSpacing = rowSpacing,")
    appendLine("            monthHorizontalSpacing = columnSpacing,")
    appendLine("            isMonthVisible = { isMonthVisible(it.yearMonth) },")
    appendLine("            dayContent = { day ->")
    append(cellCall(" ".repeat(16), "day"))
    appendLine("            },")
    appendLine("            monthContainer = { month, weeks ->")
    val pad: String = " ".repeat(if (scaledWidth == null) 16 else 20)
    if (scaledWidth != null) {
        appendLine("                ${prefix}CalendarScaled(")
        appendLine(
            "                    width = (rowWidth - columnSpacing * (columns - 1)) / columns,"
        )
        appendLine("                    fullWidth = ${style.minWidth},")
        appendLine("                ) {")
    }
    cardCall(pad, month = "month.yearMonth", modifier = "Modifier.fillMaxWidth()") {
        appendLine("$pad    weeks()")
    }
    if (scaledWidth != null) appendLine("                }")
    appendLine("            },")
    fun slot(name: String, side: String) {
        appendLine("            $name =")
        appendLine("                $name?.let { content ->")
        appendLine("                    { year ->")
        appendLine("                        Column(")
        appendLine("                            modifier =")
        appendLine(
            "                                Modifier.fillMaxWidth().padding($side = yearSpacing),"
        )
        appendLine(
            "                            verticalArrangement = Arrangement.spacedBy(yearSpacing),"
        )
        appendLine("                        ) {")
        appendLine("                            content(year.year.value)")
        appendLine("                        }")
        appendLine("                    }")
        appendLine("                },")
    }
    slot("yearHeader", "bottom")
    slot("yearFooter", "top")
    appendLine("            yearContainer = { year, months ->")
    appendLine("                val isLast: Boolean = year.year == state.endYear")
    appendLine("                Box(")
    appendLine("                    modifier =")
    appendLine("                        Modifier.fillParentMaxWidth()")
    appendLine("                            .padding(bottom = if (isLast) 0.dp else yearSpacing)")
    appendLine("                ) {")
    appendLine("                    months()")
    appendLine("                }")
    appendLine("            },")
    appendLine("        )")
    appendLine("    }")
}
