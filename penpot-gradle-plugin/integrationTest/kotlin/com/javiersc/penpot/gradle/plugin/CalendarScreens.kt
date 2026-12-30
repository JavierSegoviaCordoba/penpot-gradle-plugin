package com.javiersc.penpot.gradle.plugin

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenFact
import java.time.LocalDate
import java.time.YearMonth

/**
 * The screens with the calendars of `screens/calendar-components.json`: `Calendar`, with the 12
 * months of 2026 in a board that says that it is a year, and `Pick a day`, with one month. The 3rd
 * day of each month is closed.
 */
internal object CalendarScreens {

    /**
     * The JSON of the screens, with [years] as the calendar of the board of the months, whose
     * copies have the variants of [narrowSize] and [wideSize] of
     * `screens/scaled-calendar-components.json`, and [pickSize] the only month of `Pick a day`.
     */
    fun json(
        years: PenpotCalendarView = PenpotCalendarView.Year,
        narrowSize: String? = null,
        wideSize: String? = null,
        pickSize: String? = null,
    ): String =
        """{"screens": [
        ${calendar("narrow", 390, years, narrowSize)},
        ${calendar("wide", 1440, years, wideSize)},
        ${pickADay("narrow", 390, pickSize)},
        ${pickADay("wide", 1440, pickSize)}
        ]}"""

    private fun calendar(
        board: String,
        width: Int,
        years: PenpotCalendarView,
        size: String?,
    ): String {
        val months: String =
            row(
                "months",
                (1..12).map { month(it, monthName(it), size) },
                "space.md",
                ", \"layoutWrapType\": \"wrap\"",
            )
        val children: List<String> =
            listOf(text("year", "2026"), months, text("legend", "The closed days are red"))
        val year: String = column("years", children, ", ${facts(PenpotFact.Calendar(years))}")
        return screen("Calendar", board, width, listOf(text("heading", "Calendar"), year))
    }

    private fun pickADay(board: String, width: Int, size: String?): String =
        screen(
            "Pick a day",
            board,
            width,
            listOf(text("heading", "Pick a day"), month(11, "month", size)),
        )

    private fun screen(name: String, board: String, width: Int, children: List<String>): String =
        """{"file": "Sample screens", "screen": "$name", "width": "$board", ${facts(PenpotScreenFact.OpenedFromOutside())}, "root": """ +
            column("$name [$board]", children, """, "width": $width""", sizing = "fix") +
            "}"

    private fun facts(fact: PenpotFact): String =
        "\"${PenpotFacts.Key}\": ${PenpotFacts(fact).json()}"

    private fun month(month: Int, layer: String, size: String? = null): String {
        val first: LocalDate = LocalDate.of(2026, month, 1)
        val start: LocalDate = first.minusDays(first.dayOfWeek.ordinal.toLong())
        val weeks: List<String> =
            List(6) { week ->
                val days: List<String> =
                    List(7) { start.plusDays(week * 7L + it).day(YearMonth.of(2026, month)) }
                row("days[]", days)
            }
        val weekdays: String = row("weekdays[]", "MTWTFSS".map { text("weekday", "$it") })
        val children: List<String> =
            listOf(text("title", monthName(month)), weekdays, column("weeks[]", weeks))
        val properties: String = size?.let { ", \"properties\": {\"size\": \"$it\"}" }.orEmpty()
        return """{"name": "$layer", "type": "frame", "width": 358, "height": 300,
            "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
            "copy": {"component": "Calendar / month", "group": "Calendar"$properties},
            "children": ${children.array()}}"""
    }

    private fun LocalDate.day(month: YearMonth): String {
        val isInMonth: Boolean = YearMonth.from(this) == month
        val state: String = if (isInMonth && dayOfMonth == 3) "closed" else "open"
        val number: String =
            if (isInMonth) ", \"children\": [${text("number", "$dayOfMonth")}]" else ""
        return """{"name": "day", "type": "frame", "width": 40, "height": 40,
            "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
            "copy": {"component": "Calendar / day", "group": "Calendar",
            "properties": {"state": "$state"}}$number}"""
    }

    private fun monthName(month: Int): String =
        YearMonth.of(2026, month).month.name.lowercase().replaceFirstChar(Char::uppercase)

    private fun text(name: String, text: String): String =
        """{"name": "$name", "type": "text", "text": "$text", "growType": "auto-width",
            "appliedTokens": {"fill": "color.ink", "typography": "type.body"}}"""

    private fun row(
        name: String,
        children: List<String>,
        gap: String? = null,
        more: String = "",
    ): String = board(name, "row", children, gap, more, sizing = "fill")

    private fun column(
        name: String,
        children: List<String>,
        more: String = "",
        sizing: String = "fill",
    ): String = board(name, "column", children, "space.md", more, sizing)

    private fun board(
        name: String,
        direction: String,
        children: List<String>,
        gap: String?,
        more: String,
        sizing: String,
    ): String {
        val gaps: String =
            if (gap == null) ""
            else
                """, "layoutGap": {"columnGap": 16, "rowGap": 16},
                "appliedTokens": {"columnGap": "$gap", "rowGap": "$gap"}"""
        return """{"name": "$name", "type": "frame", "layout": "flex",
            "layoutFlexDir": "$direction", "layoutItemHSizing": "$sizing",
            "layoutItemVSizing": "auto"$gaps$more, "children": ${children.array()}}"""
    }

    private fun List<String>.array(): String = joinToString(", ", "[", "]")
}
