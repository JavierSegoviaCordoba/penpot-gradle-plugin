package com.javiersc.penpot.gradle.plugin.internal

/** The code of the composables of a calendar, [name], drawn by its private card. */
internal class PenpotCalendarCode(
    private val name: String,
    private val penpotName: String,
    private val view: PenpotCalendarView,
    private val item: PenpotComponentApi,
    private val itemParameters: List<PenpotCalendarParameter>,
    private val style: PenpotCalendarStyle,
    /** What the start of the names of the shared functions is, as `Sample`. */
    private val prefix: String,
    /** The parameters of the card before `modifier`. */
    private val required: List<Parameter>,
    /** The parameters of the card after `modifier`. */
    private val optional: List<Parameter>,
    /** The class of the colors of the card that change with the month, or null without them. */
    private val monthColorsType: String?,
) {

    /** A parameter of a composable, with its documentation. */
    class Parameter(
        val name: String,
        val type: String,
        val doc: String,
        val default: String? = null,
        /** A text of the card, which the calendar takes as a function of the month. */
        val isText: Boolean = false,
    ) {

        /** Its value in the design changes with the month, as the color of the background. */
        val isOfMonth: Boolean = default.orEmpty().contains("$MonthColors.")
    }

    private val isMonths: Boolean = view == PenpotCalendarView.Months
    private val isMonth: Boolean = view == PenpotCalendarView.Month

    private val card: String = "${name}Card"
    private val cell: String = if (isMonths) "${name}Item" else "${name}Day"
    private val click: String = if (isMonths) "onMonthClick" else "onDayClick"
    private val enabled: String = if (isMonths) "isMonthEnabled" else "isDayEnabled"
    private val date: String = if (isMonths) "month" else "date"
    private val dateType: String = if (isMonths) "YearMonth" else "LocalDate"
    private val what: String = if (isMonths) "month" else "day"

    /** The composable of the months of every year, only for a month with a minimum width. */
    val years: String? = "${name}Years".takeIf { isMonth && style.minWidth != null }

    /** The least width of a month of the years if they can be drawn smaller, else null. */
    val scaledWidth: String? = style.scaledWidth.takeIf { years != null }

    /** The functions of the date that draw a day. */
    private val itemFunctions: List<Parameter> = itemParameters.mapNotNull { calendar ->
        val name: String = calendar.name ?: return@mapNotNull null
        if (name == PenpotCalendarParameter.Weekday) return@mapNotNull null
        val default: String? =
            calendar.parameter.takeIf { it.hasDefault }?.default?.let { "{ $it }" }
        val doc: String = calendar.parameter.doc.removeSuffix(".")
        Parameter(name, calendar.type, "$doc, for each $what.", default)
    }

    private val itemHasWeekday: Boolean = itemParameters.any {
        it.name == PenpotCalendarParameter.Weekday
    }

    private val hasWeekday: Boolean = isMonth || itemHasWeekday

    private val weekday: Parameter =
        Parameter(
            PenpotCalendarParameter.Weekday,
            "(DayOfWeek) -> String",
            "the name of a day of the week, as `M`, in the language of the app.",
        )

    private val onClick: Parameter =
        Parameter(
            click,
            "(($dateType) -> Unit)?",
            "called with the $what on a click on its column, or null if it isn't clickable.",
        )

    private val isEnabled: Parameter =
        Parameter(
            enabled,
            "($dateType) -> Boolean",
            "if a click on the $what does something.",
            "{ true }",
        )

    private val scroll: Parameter =
        Parameter(
            "userScrollEnabled",
            "Boolean",
            "if it is swiped; its state scrolls it anyway.",
            "true",
        )

    private val monthState: Parameter =
        Parameter(
            "state",
            "CalendarState",
            "its first and last months, its visible one, and its first day of the week. It scrolls " +
                "the calendar to another month, as the arrows of a picker do.",
            "rememberCalendarState()",
        )

    private val weekState: Parameter =
        Parameter(
            "state",
            "WeekCalendarState",
            "its first and last dates, its visible week, and its first day of the week. It scrolls " +
                "the calendar to another week.",
            "rememberWeekCalendarState()",
        )

    private val yearState: Parameter =
        Parameter(
            "state",
            "YearCalendarState",
            "its first and last years, its visible ones, and its first day of the week. It scrolls " +
                "the calendar to a date. Every month has 6 weeks, so all of them have the same " +
                "height.",
            "rememberYearCalendarState()",
        )

    /** What only one month that can be drawn smaller takes. */
    private val monthParameters: List<Parameter> =
        listOfNotNull(
            Parameter(
                    MinMonthWidth,
                    "Dp",
                    "the least width of the month. With the one of the design, the month is always " +
                        "as large as in it. With less, a narrower month has its days, letters and " +
                        "frame smaller.",
                    style.minWidth,
                )
                .takeIf { scaledWidth != null }
        )

    /** What only the months of every year take. */
    private val yearParameters: List<Parameter> =
        listOfNotNull(
            Parameter(
                "isMonthVisible",
                "(YearMonth) -> Boolean",
                "if a month is drawn, as the ones since the first date of the app; every year of " +
                    "the state has some.",
                "{ true }",
            ),
            Parameter(
                    MinMonthWidth,
                    "Dp",
                    "the least width of a month. With the one of the design, a row has as many " +
                        "months as fit whole. With less, it has the fewest ones that aren't wider " +
                        "than the design's, with their days, letters and frame smaller; a larger " +
                        "font needs wider months, so it has fewer ones.",
                    style.minWidth,
                )
                .takeIf { scaledWidth != null },
            Parameter("rowSpacing", "Dp", "the space between the rows of months.", "0.dp"),
            Parameter("columnSpacing", "Dp", "the space between the months of a row.", "0.dp"),
            Parameter(
                "yearSpacing",
                "Dp",
                "the space between a year and the next one, and around its months.",
                "0.dp",
            ),
            Parameter(
                "scrollPadding",
                "PaddingValues",
                "the space around the years, which scrolls with them.",
                "PaddingValues(0.dp)",
            ),
            Parameter(
                "yearHeader",
                "(@Composable ColumnScope.(year: Int) -> Unit)?",
                "what is over the months of a year, as its number.",
                "null",
            ),
            Parameter(
                "yearFooter",
                "(@Composable ColumnScope.(year: Int) -> Unit)?",
                "what is under the months of a year.",
                "null",
            ),
        )

    val imports: Set<String> = buildSet {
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

    private fun before(): List<Parameter> =
        listOfNotNull(
            Parameter("year", "Int", "the year of the months.").takeIf { isMonths },
            weekday.takeIf { hasWeekday },
        ) + itemFunctions.filter { it.default == null } + required.map(::ofMonth) + onClick

    private fun after(state: Parameter?, own: List<Parameter> = emptyList()): List<Parameter> =
        listOfNotNull(state) +
            itemFunctions.filter { it.default != null } +
            isEnabled +
            listOfNotNull(scroll.takeIf { !isMonths }) +
            own +
            listOfNotNull(
                monthColorsType?.let { type ->
                    Parameter(
                        name = MonthColors,
                        type = "@Composable (YearMonth) -> $type",
                        doc = "the colors of each month, the design's by default.",
                        default = "{ $MonthColorsFunction(it.month) }",
                    )
                }
            ) +
            optional.map(::ofMonth)

    private fun ofMonth(parameter: Parameter): Parameter =
        when {
            !isMonth -> parameter
            parameter.isOfMonth ->
                Parameter(
                    name = parameter.name,
                    type = "@Composable (YearMonth) -> ${parameter.type}",
                    doc = "${parameter.doc.removeSuffix(".")}, for each month.",
                    default =
                        "{ ${parameter.default.orEmpty().replace("$MonthColors.", "$MonthColors(it).")} }",
                )
            parameter.isText ->
                Parameter(
                    name = parameter.name,
                    type =
                        if (parameter.default == null) "(YearMonth) -> ${parameter.type}"
                        else "((YearMonth) -> ${parameter.type})?",
                    doc = "${parameter.doc.removeSuffix(".")}, for each month.",
                    default = parameter.default,
                    isText = true,
                )
            else -> parameter
        }

    /** The composables of the calendar, whose card is drawn by [body]. */
    fun render(body: String): String = buildString {
        val state: Parameter? =
            when (view) {
                PenpotCalendarView.Month -> monthState
                PenpotCalendarView.Week -> weekState
                else -> null
            }
        function(
            doc = "The Penpot component `$penpotName`: ${describe()}",
            name = name,
            before = before(),
            after = after(state, monthParameters),
        ) {
            if (isMonth) sixWeeks()
            if (scaledWidth != null) scaledMonth()
            else
                cardCall("    ", "state.firstVisibleMonth.yearMonth", modifier = "modifier") {
                    when (view) {
                        PenpotCalendarView.Month -> monthPager("        ")
                        PenpotCalendarView.Week -> weekPager()
                        else -> monthGrid()
                    }
                }
        }
        if (years != null) {
            function(
                doc =
                    "The months of every year of [state], each one as [$name], in a vertical " +
                        "scroll. " +
                        if (scaledWidth == null)
                            "A row has as many months as fit whole, never smaller ones."
                        else "How many a row has depends on its width: see [$MinMonthWidth].",
                name = years,
                before = before(),
                after = after(yearState, yearParameters),
            ) {
                yearScroll()
            }
        }
        cell()
        appendLine()
        card(body)
    }

    private fun describe(): String =
        when (view) {
            PenpotCalendarView.Month ->
                "a month, which is swiped to the next one. Its days are in 7 equal columns under " +
                    "the days of the week, and with less width they are smaller, never cut. It always " +
                    "has 6 weeks, so its height doesn't change."
            PenpotCalendarView.Week ->
                "a week, which is swiped to the next one, with its days in 7 equal columns."
            else ->
                "the 12 months of a year. With less width it has fewer columns, never smaller " +
                    "months."
        }

    private fun StringBuilder.function(
        doc: String,
        name: String,
        before: List<Parameter>,
        after: List<Parameter>,
        body: StringBuilder.() -> Unit,
    ) {
        appendLine("/**")
        appendLine(" * $doc")
        appendLine(" *")
        fun List<Parameter>.document() = forEach {
            appendLine(" * @param ${it.name.removeSurrounding("`")} ${it.doc}")
        }
        fun List<Parameter>.declare() = forEach {
            val default: String = it.default?.let { value -> " = $value" }.orEmpty()
            appendLine("    ${it.name}: ${it.type}$default,")
        }
        before.document()
        appendLine(" * @param modifier the modifier of the component's root layer.")
        after.document()
        appendLine(" */")
        appendLine("@Composable")
        appendLine("public fun $name(")
        before.declare()
        appendLine("    modifier: Modifier = Modifier,")
        after.declare()
        appendLine(") {")
        body()
        appendLine("}")
        appendLine()
    }

    /** The private card, as it is drawn in Penpot, by [body]. */
    private fun StringBuilder.card(body: String) {
        appendLine("/** The card of [$name], whose [$Content] draws its ${what}s. */")
        appendLine("@Composable")
        appendLine("private fun $card(")
        if (isMonth) {
            appendLine("    firstDayOfWeek: DayOfWeek,")
            appendLine("    weekday: (DayOfWeek) -> String,")
        }
        if (monthColorsType != null) appendLine("    $MonthColors: $monthColorsType,")
        required.forEach { appendLine("    ${it.name}: ${it.type},") }
        appendLine("    modifier: Modifier,")
        optional.forEach { appendLine("    ${it.name}: ${it.type},") }
        appendLine("    $Content: @Composable () -> Unit,")
        appendLine(") {")
        append(body)
        appendLine("}")
    }

    /** The call of the card of [month], with what [content] draws in it. */
    private fun StringBuilder.cardCall(
        pad: String,
        month: String,
        modifier: String,
        content: StringBuilder.() -> Unit,
    ) {
        appendLine("$pad$card(")
        if (isMonth) {
            appendLine("$pad    firstDayOfWeek = state.firstDayOfWeek,")
            appendLine("$pad    weekday = weekday,")
        }
        if (monthColorsType != null) appendLine("$pad    $MonthColors = $MonthColors($month),")
        fun argument(parameter: Parameter) {
            val value: String =
                when {
                    isMonth && parameter.isOfMonth -> "${parameter.name}($month)"
                    !isMonth || !parameter.isText -> parameter.name
                    parameter.default == null -> "${parameter.name}($month)"
                    else -> "${parameter.name}?.invoke($month)"
                }
            appendLine("$pad    ${parameter.name} = $value,")
        }
        required.forEach(::argument)
        appendLine("$pad    modifier = $modifier,")
        optional.forEach(::argument)
        appendLine("$pad) {")
        content()
        appendLine("$pad}")
    }

    /** One month, as large as in the design or smaller in less width: see [monthParameters]. */
    private fun StringBuilder.scaledMonth() {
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
            monthPager(" ".repeat(16))
        }
        appendLine("        }")
        appendLine("    }")
    }

    private fun StringBuilder.monthPager(pad: String) {
        appendLine("${pad}HorizontalCalendar(")
        appendLine("$pad    modifier = Modifier.fillMaxWidth(),")
        appendLine("$pad    state = state,")
        appendLine("$pad    userScrollEnabled = userScrollEnabled,")
        appendLine("$pad    dayContent = { day ->")
        cellCall("$pad        ", "day")
        appendLine("$pad    },")
        appendLine("$pad)")
    }

    private fun StringBuilder.weekPager() {
        appendLine("        WeekCalendar(")
        appendLine("            modifier = Modifier.fillMaxWidth(),")
        appendLine("            state = state,")
        appendLine("            userScrollEnabled = userScrollEnabled,")
        appendLine("            dayContent = { day ->")
        cellCall(" ".repeat(16), "day.date")
        appendLine("            },")
        appendLine("        )")
    }

    private fun StringBuilder.monthGrid() {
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
        appendLine(
            "                    Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {"
        )
        appendLine("                        months.forEach { month ->")
        appendLine("                            Box(modifier = Modifier.weight(1f)) {")
        cellCall(" ".repeat(32), "YearMonth(year, month)")
        appendLine("                            }")
        appendLine("                        }")
        appendLine("                    }")
        appendLine("                }")
        appendLine("            }")
        appendLine("        }")
    }

    private fun StringBuilder.columns(pad: String, minWidth: String, spacing: String, max: Int?) {
        appendLine("$pad${prefix.decapitalized()}CalendarColumns(")
        appendLine("$pad    width = maxWidth,")
        appendLine("$pad    minWidth = $minWidth,")
        appendLine("$pad    spacing = $spacing,")
        max?.let { appendLine("$pad    max = $it,") }
        appendLine("$pad)${if (max == null) "," else ""}")
    }

    private fun StringBuilder.sixWeeks() {
        appendLine("    // Every month has 6 weeks, the last ones without days, so all are as high")
        appendLine("    state.outDateStyle = OutDateStyle.EndOfGrid")
    }

    private fun StringBuilder.yearScroll() {
        sixWeeks()
        appendLine("    BoxWithConstraints(modifier = modifier) {")
        val shared: String = prefix.decapitalized()
        if (scaledWidth != null) {
            appendLine(
                "        val layoutDirection: LayoutDirection = LocalLayoutDirection.current"
            )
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
        cellCall(" ".repeat(16), "day")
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
        appendLine(
            "                            .padding(bottom = if (isLast) 0.dp else yearSpacing)"
        )
        appendLine("                ) {")
        appendLine("                    months()")
        appendLine("                }")
        appendLine("            },")
        appendLine("        )")
        appendLine("    }")
    }

    private fun cellParameters(): List<Parameter> =
        listOfNotNull(weekday.takeIf { itemHasWeekday }) + itemFunctions + onClick + isEnabled

    /** The call of the [cell] of [day]. */
    private fun StringBuilder.cellCall(pad: String, day: String) {
        appendLine("$pad$cell(")
        appendLine("$pad    ${if (isMonth) "day" else date} = $day,")
        if (isMonth) appendLine("$pad    firstDayOfWeek = state.firstDayOfWeek,")
        cellParameters().forEach { appendLine("$pad    ${it.name} = ${it.name},") }
        appendLine("$pad)")
    }

    /** The column of a day, or of a month, with the copy of its component in the center. */
    private fun StringBuilder.cell() {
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
    private fun pressShape(): String =
        item.parameters.firstOrNull { it.name == "shape" }?.default?.takeIf { "when" !in it }
            ?: "RectangleShape"

    companion object {

        /** The slot of the card where the calendar is. */
        const val Content: String = "calendar"

        /** The parameter of the years with the least width of a month. */
        const val MinMonthWidth: String = "minMonthWidth"

        /** The parameter with the colors of each month, and the function of its default. */
        const val MonthColors: String = "monthColors"
        const val MonthColorsFunction: String = "colorsOfMonth"

        /** The names of the calendar that a layer can't have. */
        val Reserved: Set<String> =
            setOf(
                Content,
                MonthColors,
                "state",
                "firstDayOfWeek",
                "userScrollEnabled",
                PenpotCalendarParameter.Weekday,
                "onDayClick",
                "onMonthClick",
                "isDayEnabled",
                "isMonthEnabled",
                "isMonthVisible",
                MinMonthWidth,
                "rowSpacing",
                "columnSpacing",
                "yearSpacing",
                "scrollPadding",
                "yearHeader",
                "yearFooter",
            )

        private const val Compose: String = "com.kizitonwose.calendar.compose"
        private const val Core: String = "com.kizitonwose.calendar.core"

        private fun String.decapitalized(): String = replaceFirstChar(Char::lowercaseChar)
    }
}
