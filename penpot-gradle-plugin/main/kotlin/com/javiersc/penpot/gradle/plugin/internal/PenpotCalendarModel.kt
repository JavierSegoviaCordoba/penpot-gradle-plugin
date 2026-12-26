package com.javiersc.penpot.gradle.plugin.internal

/**
 * The layers of the main of a component marked with `@calendar`, which its composable doesn't draw
 * as they are: the calendar gives its days, or its months, from real dates.
 */
internal class PenpotCalendarLayers(
    /** The board whose place the calendar takes: the weeks, the row of a week, or the months. */
    val content: PenpotShape,
    /** The board of the names of the days of the week, only in a month. */
    val weekdays: PenpotShape?,
    /** The rows of days or of months in [content], or itself. */
    val rows: List<PenpotShape>,
    /** The copies of a day, or of a month, of all the [rows]. */
    val items: List<PenpotShape>,
) {

    /** The component of a day, or of a month. */
    val component: String = items.first().component.orEmpty()

    sealed interface Result {
        class Found(val layers: PenpotCalendarLayers) : Result

        class Wrong(val message: String) : Result
    }

    companion object {

        const val DaysOfWeek: Int = 7
        const val MonthsOfYear: Int = 12

        /** A month has 4 weeks at least. */
        private const val MinimumWeeks: Int = 4

        /**
         * The texts of the 7 days of the week in [row], in order, some of them maybe in a board
         * that marks its days, as the weekend; or null if it isn't their row.
         */
        fun weekdayTexts(row: PenpotShape): List<PenpotShape>? {
            fun PenpotShape.isText(): Boolean = component == null && type == "text"
            val texts: List<PenpotShape> =
                row.children.flatMap { child ->
                    when {
                        child.isText() -> listOf(child)
                        child.component == null &&
                            child.type == "frame" &&
                            child.children.isNotEmpty() &&
                            child.children.all { it.isText() } -> child.children
                        else -> return null
                    }
                }
            return texts.takeIf { it.size == DaysOfWeek && row.children.size > 1 }
        }

        /** The layers of [root], the main of a calendar of [view], or why they aren't one. */
        fun of(view: PenpotCalendarView, root: PenpotShape): Result {
            fun boards(shape: PenpotShape): List<PenpotShape> =
                if (shape.type != "frame" || (shape !== root && shape.component != null)) {
                    emptyList()
                } else listOf(shape) + shape.children.flatMap(::boards)
            fun PenpotShape.isRowOf(count: Int): Boolean =
                children.size == count &&
                    children.all { it.component != null } &&
                    children.map { it.component }.distinct().size == 1
            val boards: List<PenpotShape> = boards(root)
            val mark: String = PenpotMarks.mark(PenpotMarks.Calendar, view.value)
            fun wrong(what: String): Result =
                Result.Wrong("it is `$mark`, but $what, or remove the mark from its annotation")
            fun parentOf(rows: List<PenpotShape>): PenpotShape? = boards.singleOrNull { board ->
                board !== root && board.children.isNotEmpty() && board.children == rows
            }
            fun found(
                content: PenpotShape,
                weekdays: PenpotShape?,
                rows: List<PenpotShape>,
            ): Result {
                val items: List<PenpotShape> = rows.flatMap { it.children }
                val components: List<String> = items.mapNotNull { it.component }.distinct()
                return if (components.size == 1) {
                    Result.Found(PenpotCalendarLayers(content, weekdays, rows, items))
                } else {
                    wrong(
                        "its rows have copies of ${components.joinToString(" and ") { "`$it`" }}: " +
                            "use one"
                    )
                }
            }
            return when (view) {
                PenpotCalendarView.Month -> {
                    val rows: List<PenpotShape> = boards.filter { it.isRowOf(DaysOfWeek) }
                    val weekdays: List<PenpotShape> = boards.filter { weekdayTexts(it) != null }
                    val content: PenpotShape? = parentOf(rows)
                    when {
                        weekdays.size != 1 ->
                            wrong(
                                "it has no row with the texts of the 7 days of the week, or " +
                                    "several ones: draw one, as `weekdays[]`"
                            )
                        rows.size < MinimumWeeks || content == null ->
                            wrong(
                                "it has no board with the rows of its weeks, each one with 7 " +
                                    "copies of a day: draw them, as `weeks[]` with a `days[]` " +
                                    "for each week"
                            )
                        else -> found(content, weekdays.single(), rows)
                    }
                }
                PenpotCalendarView.Week -> {
                    val rows: List<PenpotShape> = boards.filter { it.isRowOf(DaysOfWeek) }
                    val row: PenpotShape? = rows.singleOrNull()?.takeIf { it !== root }
                    if (row != null) found(row, null, rows)
                    else
                        wrong(
                            "it has no board with 7 copies of a day inside its root, or several " +
                                "ones: draw one, as `days[]`"
                        )
                }
                PenpotCalendarView.Months -> {
                    val rows: List<PenpotShape> = boards.filter { board ->
                        board.children.size > 1 && board.isRowOf(board.children.size)
                    }
                    val content: PenpotShape? =
                        if (rows.size == 1) rows.single().takeIf { it !== root } else parentOf(rows)
                    val hasMonths: Boolean = rows.sumOf { it.children.size } == MonthsOfYear
                    val isEven: Boolean = rows.map { it.children.size }.distinct().size == 1
                    if (content != null && hasMonths && isEven) found(content, null, rows)
                    else
                        wrong(
                            "it has no board with the 12 copies of a month inside its root, in " +
                                "rows of the same length: draw them, as `rows[]` with a " +
                                "`months[]` for each row"
                        )
                }
                // It is a board of a screen: see [PenpotMarks]
                PenpotCalendarView.Year -> wrong("a year is a board of a screen")
            }
        }
    }
}

/** The sizes and the gaps of a calendar, as references to the tokens of the theme. */
internal class PenpotCalendarStyle(
    /** The gap between the weeks, or between the rows of months. */
    val rowGap: String?,
    /** The gap between the months of a row. */
    val columnGap: String?,
    /** The width of a day, with less only in a narrower column, null if it fills its column. */
    val itemWidth: String?,
    /** The width of a day or of a month over its height, as `1f` for a circle, null if it hugs. */
    val itemRatio: String?,
    /** The minimum width of a month without its days. */
    val itemMinWidth: String?,
    /** The minimum width of the main, the one of each month of a year. */
    val minWidth: String?,
    /** The minimum width of the smaller drawing of the main, as `@scaled` says, or null. */
    val scaledWidth: String?,
    /** The most months in a row, the ones of the design. */
    val columns: Int,
)

/** How the screens call the composables of a calendar. */
internal data class PenpotCalendarApi(
    val view: PenpotCalendarView,
    /** The composable of the months of every year, null for a main without a minimum width. */
    val years: String?,
    /** The least width of a month that is drawn smaller, null for one that never is. */
    val scaledWidth: String?,
    /** The component of its days or months. */
    val item: PenpotComponentApi,
    val itemParameters: List<PenpotCalendarParameter>,
    /** The texts of a month, as its title, which are functions of it. */
    val texts: Set<String>,
)

/** What a day, or a month, of a calendar takes from its date. */
internal class PenpotCalendarParameter(
    /** The parameter of the calendar, as `dayPurpose`, null for the number of the day. */
    val name: String?,
    /** The type of the parameter of the calendar, as `(DayOfWeek) -> String`. */
    val type: String,
    /** The argument of the component of the day, as `dayPurpose(date)`. */
    val argument: String,
    /** The parameter of the component of the day. */
    val parameter: PenpotComponentParameter,
) {

    companion object {

        const val Weekday: String = "weekday"
        const val ClickCallback: String = "onClick"

        /** The parameter of a day with the interactions of its column, whose effects it draws. */
        const val InteractionSource: String = "interactionSource"

        /**
         * The parameters of a calendar of [view] for the ones of the component of its days, or of
         * its months, [item], out of its click and its style. The [number] is the layer of the text
         * with the number of the day.
         */
        fun of(
            view: PenpotCalendarView,
            item: PenpotComponentApi,
            number: String?,
        ): List<PenpotCalendarParameter> {
            val isMonths: Boolean = view == PenpotCalendarView.Months
            val date: String = if (isMonths) "month" else "date"
            val prefix: String = if (isMonths) "month" else "day"
            val dateType: String = if (isMonths) "YearMonth" else "LocalDate"
            return item.parameters
                .filter { it.name != ClickCallback }
                .filter {
                    it.kind != PenpotComponentParameter.Kind.Behavior &&
                        it.kind != PenpotComponentParameter.Kind.Style
                }
                .map { parameter ->
                    val isText: Boolean = parameter.type.removeSuffix("?") == "String"
                    val own: String = parameter.name.replaceFirstChar(Char::uppercaseChar)
                    val name: String =
                        if (parameter.name == prefix) "${prefix}Label" else "$prefix$own"
                    when {
                        !isMonths && isText && parameter.layer == number ->
                            PenpotCalendarParameter(
                                name = null,
                                type = "",
                                argument = "$date.day.toString()",
                                parameter = parameter,
                            )
                        !isMonths && isText && parameter.name == Weekday ->
                            PenpotCalendarParameter(
                                name = Weekday,
                                type = "(DayOfWeek) -> String",
                                argument = "$Weekday($date.dayOfWeek)",
                                parameter = parameter,
                            )
                        else ->
                            PenpotCalendarParameter(
                                name = name,
                                type =
                                    if (isText) "($dateType) -> ${parameter.type}"
                                    else "@Composable ($dateType) -> ${parameter.type}",
                                argument = "$name($date)",
                                parameter = parameter,
                            )
                    }
                }
        }
    }
}
