package com.javiersc.penpot.gradle.plugin.internal

/** What the code of a calendar imports, besides what its card draws. */
internal fun PenpotCalendarCode.imports(): Set<String> = buildSet {
    add("androidx.compose.foundation.layout.fillMaxWidth")
    add("androidx.compose.runtime.Composable")
    add("androidx.compose.ui.Modifier")
    if (style.itemWidth != null) add("androidx.compose.foundation.layout.widthIn")
    if (style.itemRatio != null) add("androidx.compose.foundation.layout.aspectRatio")
    if (isMonths) {
        add("androidx.compose.foundation.layout.Arrangement")
        add("androidx.compose.foundation.layout.Box")
        add("androidx.compose.foundation.layout.BoxWithConstraints")
        add("androidx.compose.foundation.layout.Column")
        add("androidx.compose.foundation.layout.Row")
        add("androidx.compose.ui.unit.Dp")
        add("kotlinx.datetime.YearMonth")
        if (style.rowGap == null || style.columnGap == null) {
            add("androidx.compose.ui.unit.dp")
        }
    } else {
        add("kotlinx.datetime.LocalDate")
    }
    if (hasWeekday) add("kotlinx.datetime.DayOfWeek")
    if (isMonth) {
        add("$Compose.CalendarState")
        add("$Compose.HorizontalCalendar")
        add("$Compose.rememberCalendarState")
        add("$Core.CalendarDay")
        add("$Core.DayPosition")
        add("$Core.OutDateStyle")
        add("$Core.daysOfWeek")
        add("androidx.compose.foundation.layout.Box")
        add("androidx.compose.foundation.layout.Row")
        add("androidx.compose.ui.Alignment")
        if (style.rowGap != null) add("androidx.compose.ui.unit.dp")
        add("kotlinx.datetime.YearMonth")
        if (monthColorsType != null) {
            add("androidx.compose.animation.animateColorAsState")
            add("androidx.compose.runtime.getValue")
            add("androidx.compose.runtime.remember")
            add("androidx.compose.ui.graphics.Color")
            add("kotlinx.datetime.Month")
        }
    }
    if (view == PenpotCalendarView.Week) {
        add("$Compose.WeekCalendar")
        add("$Compose.weekcalendar.WeekCalendarState")
        add("$Compose.weekcalendar.rememberWeekCalendarState")
    }
    if (years != null) {
        add("$Compose.VerticalYearCalendar")
        add("$Compose.yearcalendar.YearCalendarState")
        add("$Compose.yearcalendar.rememberYearCalendarState")
        add("androidx.compose.foundation.layout.Arrangement")
        add("androidx.compose.foundation.layout.BoxWithConstraints")
        add("androidx.compose.foundation.layout.Column")
        add("androidx.compose.foundation.layout.ColumnScope")
        add("androidx.compose.foundation.layout.PaddingValues")
        add("androidx.compose.foundation.layout.padding")
        add("androidx.compose.ui.unit.Dp")
        add("androidx.compose.ui.unit.dp")
    }
    if (scaledWidth != null) {
        add("androidx.compose.foundation.layout.calculateEndPadding")
        add("androidx.compose.foundation.layout.calculateStartPadding")
        add("androidx.compose.ui.platform.LocalLayoutDirection")
        add("androidx.compose.ui.unit.LayoutDirection")
    }
    val shape: String = pressShape()
    if ("RoundedCornerShape" in shape) {
        add("androidx.compose.foundation.shape.RoundedCornerShape")
    }
    if ("CircleShape" in shape) add("androidx.compose.foundation.shape.CircleShape")
    if ("RectangleShape" in shape) add("androidx.compose.ui.graphics.RectangleShape")
    if (".dp" in shape) add("androidx.compose.ui.unit.dp")
}

private const val Compose: String = "com.kizitonwose.calendar.compose"
private const val Core: String = "com.kizitonwose.calendar.core"
