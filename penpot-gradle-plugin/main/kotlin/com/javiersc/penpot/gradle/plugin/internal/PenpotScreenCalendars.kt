package com.javiersc.penpot.gradle.plugin.internal

import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import kotlinx.serialization.json.JsonObject

/**
 * The arguments of the card of a calendar, whose copies are [nodes], one for each month: its texts,
 * which depend on the month, and what the screen gives it, as any component.
 */
internal fun PenpotScreenWriter.cardArguments(
    nodes: List<JsonObject>,
    api: PenpotComponentApi,
    path: List<String>,
    indent: Int,
    months: List<Month> = emptyList(),
): List<String> {
    val node: JsonObject = nodes.first()
    val calendar: PenpotCalendarApi = requireNotNull(api.calendar)
    checkMonthColors(nodes, path, months)
    /** A text of each month, as its title. */
    fun text(parameter: PenpotComponentParameter): String? {
        val texts: List<String?> = nodes.map { copy ->
            parameter.layer
                ?.let { findLayer(copy, it) }
                ?.takeIf { it.flag("hidden") != true }
                ?.string("text")
        }
        if (texts.all { it == null } && parameter.hasDefault) return null
        val function = "(YearMonth) -> ${parameter.type}"
        val drawn: List<String> = texts.map { text ->
            text?.let { exampleOrLiteral(it, path, parameter.name) } ?: "null"
        }
        return placeholder(
            ScreenLeaf(
                path = path,
                local = parameter.name,
                type = if (parameter.hasDefault) "($function)?" else function,
                sample =
                    withStringsOutside(
                        if (drawn.distinct().size == 1) "{ ${drawn.first()} }"
                        else "{ month -> listOf(${drawn.joinToString()})[month.month.ordinal] }"
                    ),
                imports = setOf("kotlinx.datetime.YearMonth"),
            )
        )
    }
    return api.parameters.mapNotNull { parameter ->
        val isStyle: Boolean =
            parameter.kind == PenpotComponentParameter.Kind.Style && parameter.hasDefault
        val value: String? =
            when {
                isStyle && parameter.name == ShapeParameter -> cornersOverride(node, api)
                isStyle && parameter.name == ContainerColorParameter ->
                    // The one of the month is the default
                    if (monthOf(node) != null) null
                    else
                        fillOverride(node, api)?.let {
                            if (hasMonthColors(api)) "{ $it }" else it
                        }
                calendar.view == PenpotCalendarView.Month && parameter.name in calendar.texts ->
                    text(parameter)
                else -> argument(node, node.child("copy")!!, api, parameter, path, indent + 1)
            }
        value?.let { "${parameter.argument} = $it" }
    }
}

/** The month whose color is the fill of [node], as `color.month.january.frame`. */
internal fun PenpotScreenWriter.monthOf(node: JsonObject): Month? =
    node.child("appliedTokens")?.string("fill")?.let(PenpotMonthTokens::month)

/** The months whose colors are the ones of [layer] and of the layers inside it. */
internal fun PenpotScreenWriter.monthsOf(layer: JsonObject): List<Month> =
    listOfNotNull(monthOf(layer)) + layer.objects("children").flatMap(::monthsOf)

internal fun PenpotScreenWriter.hasMonthColors(api: PenpotComponentApi): Boolean =
    generator.mains[api.penpotName].orEmpty().any { monthOf(it) != null }

/** The copies of a calendar, [nodes], have the colors of the [months] that they draw. */
internal fun PenpotScreenWriter.checkMonthColors(
    nodes: List<JsonObject>,
    path: List<String>,
    months: List<Month>,
) {
    nodes.zip(months).forEach { (node, month) ->
        val wrong: List<Month> = monthsOf(node).filter { it != month }.distinct()
        if (wrong.isNotEmpty()) {
            fun Month.lower(): String = name.lowercase()
            problem(
                PenpotScreenRule.Calendars,
                "`${path.joinToString(" › ")}` draws the days of ${month.lower()} with the colors of ${wrong.joinToString(" and ") { it.lower() }}: apply the tokens of ${month.lower()}",
            )
        }
    }
}

internal fun PenpotScreenWriter.weekdayArgument(
    path: List<String>,
    weekdays: List<String>,
    sunday: Boolean,
): String {
    // `DayOfWeek` starts on a Monday
    val names: List<String> = if (sunday) weekdays.drop(1) + weekdays.take(1) else weekdays
    val drawn: String = names.joinToString { exampleOrLiteral(it, path, "weekday") }
    val leaf =
        ScreenLeaf(
            path = path,
            local = PenpotCalendarParameter.Weekday,
            type = "(DayOfWeek) -> String",
            sample = withStringsOutside("{ day -> listOf($drawn)[day.ordinal] }"),
            imports = setOf("kotlinx.datetime.DayOfWeek"),
        )
    return "${PenpotCalendarParameter.Weekday} = ${placeholder(leaf)}"
}

/** The state of a calendar, of a [type] of the [library], which the app scrolls. */
internal fun PenpotScreenWriter.stateArgument(
    path: List<String>,
    library: String,
    type: String,
    sample: String,
): String {
    generator.sampleImports += "$library.remember$type"
    val leaf =
        ScreenLeaf(
            path = path,
            local = "state",
            type = type,
            sample = "remember$type($sample)",
            imports = setOf("$library.$type"),
            saysLayer = true,
        )
    return "state = ${placeholder(leaf)}"
}

/** The call of a copy of a component marked with `@calendar`. */
internal fun PenpotScreenWriter.calendarCall(
    node: JsonObject,
    api: PenpotComponentApi,
    path: List<String>,
    modifier: String?,
    indent: Int,
): String {
    val calendar: PenpotCalendarApi = requireNotNull(api.calendar)
    val where: String = "`${path.joinToString(" › ")}`"
    val days: List<DrawnDay> = drawnDays(node, calendar)
    val numbered: List<Pair<Int, JsonObject>> = days.mapNotNull { day ->
        day.number?.let { it to day.node }
    }
    val weekdays: List<String> = drawnWeekdays(node, calendar)
    val sunday: Boolean = PenpotCalendarSamples.startsOnSunday(weekdays)
    val arguments: MutableList<String> = mutableListOf()
    var drawn: YearMonth? = null
    when (calendar.view) {
        PenpotCalendarView.Months -> {
            val year = "${PenpotCalendarSamples.Years.first}"
            arguments += "year = ${placeholder(ScreenLeaf(path, "year", "Int", year))}"
            val months: List<Pair<Int, JsonObject>> = days.mapIndexed { index, day ->
                index + 1 to day.node
            }
            arguments += dayArguments(calendar, path, listOf(months))
        }
        PenpotCalendarView.Week -> {
            val numbers: List<Int?> = days.map { it.number }
            val first: LocalDate =
                PenpotCalendarSamples.week(numbers, sunday)
                    ?: run {
                        problem(
                            PenpotScreenRule.Calendars,
                            "$where draws the days ${numbers.joinToString { "${it ?: "_"}" }}, which aren't the ones of a week: write 7 days, one after the other",
                        )
                        return "Unit"
                    }
            fun code(date: LocalDate): String =
                "LocalDate(${date.year}, ${date.monthValue}, ${date.dayOfMonth})"
            generator.sampleImports += "kotlinx.datetime.LocalDate"
            arguments +=
                stateArgument(
                    path = path,
                    library = "$CalendarLibrary.compose.weekcalendar",
                    type = "WeekCalendarState",
                    sample =
                        "startDate = ${code(first)}, " +
                            "endDate = ${code(first.plusDays(6))}, " +
                            "firstVisibleWeekDate = ${code(first)}, " +
                            firstDayOfWeek(sunday),
                )
            if (weekdays.isNotEmpty()) arguments += weekdayArgument(path, weekdays, sunday)
            arguments += dayArguments(calendar, path, listOf(numbered))
        }
        else -> {
            val month: YearMonth =
                PenpotCalendarSamples.month(days, sunday, monthsOf(node).firstOrNull())
                    ?: run {
                        problem(
                            PenpotScreenRule.Calendars,
                            "$where draws days that aren't the ones of a month: write them from 1 to its last day, one after the other, from the column of the first one",
                        )
                        return "Unit"
                    }
            drawn = month
            generator.sampleImports += "kotlinx.datetime.YearMonth"
            arguments +=
                stateArgument(
                    path = path,
                    library = "$CalendarLibrary.compose",
                    type = "CalendarState",
                    sample =
                        "startMonth = YearMonth(${month.year}, ${month.monthValue}), " +
                            firstDayOfWeek(sunday),
                )
            arguments += weekdayArgument(path, weekdays, sunday)
            arguments += dayArguments(calendar, path, listOf(numbered))
        }
    }
    arguments += dayClicks(calendar, path, days.map { it.node })
    val properties: JsonObject? = node.child("copy")?.child("properties")
    calendar.scaledWidth
        ?.takeIf { api.states?.isScaled { properties?.string(it) } == true }
        ?.let { arguments += "${PenpotCalendarCode.MinMonthWidth} = $it" }
    arguments += cardArguments(listOf(node), api, path, indent, listOfNotNull(drawn?.month))
    modifier?.let { arguments += "modifier = $it" }
    val pad: String = "    ".repeat(indent)
    return "${api.function}(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)"
}

/**
 * A board marked as `@calendar: year`: the months of every year, whose copies are in a board that
 * wraps them, or in the marked one. The layers before them are over the months of each year, as its
 * number, and the ones after them under them.
 */
internal fun PenpotScreenWriter.yearsCode(
    node: JsonObject,
    parent: ScreenParent,
    indent: Int,
): String {
    val name: String = node.string("name").orEmpty()
    val mark: String = written(PenpotMarks.Calendar, PenpotCalendarView.Year.value)
    val month: String = written(PenpotMarks.Calendar, PenpotCalendarView.Month.value)
    fun wrong(what: String): String {
        problem(PenpotScreenRule.Marks, "`$name` is `$mark`, but $what")
        return ""
    }
    fun JsonObject.isGrid(): Boolean =
        objects("children").any { copy ->
            generator.apis[copy.child("copy")?.string("component")]?.calendar?.view ==
                PenpotCalendarView.Month
        }
    val layers: List<JsonObject> = node.objects("children")
    val grid: JsonObject =
        if (node.isGrid()) node
        else
            layers.singleOrNull { it.child("copy") == null && it.isGrid() }
                ?: return wrong(
                    "it has no board with the 12 copies of a component with `$month`, or several ones: draw them in one that wraps them"
                )
    if (grid !== node && node.string("layoutFlexDir") != "column") {
        return wrong("it isn't a column: make it one, with the board of the months in it")
    }
    val copies: List<JsonObject> = grid.objects("children")
    val components: List<String?> = copies.map { it.child("copy")?.string("component") }.distinct()
    if (copies.size != PenpotCalendarLayers.MonthsOfYear || components.size != 1) {
        return wrong(
            "`${grid.string("name")}` has ${copies.size} layers: draw the 12 months of a year in it, copies of the same component, and nothing else"
        )
    }
    if (grid.string("layoutFlexDir") != "row" || grid.string("layoutWrapType") != "wrap") {
        return wrong(
            "`${grid.string("name")}` doesn't wrap its months: make it a row that wraps them, as the app draws fewer in a row with less width"
        )
    }
    val api: PenpotComponentApi = generator.apis.getValue(components.single()!!)
    val calendar: PenpotCalendarApi = requireNotNull(api.calendar)
    val function: String =
        calendar.years
            ?: return wrong(
                "`${api.penpotName}` has no minimum width, which says how many months fit in a row: apply a sizing token to it"
            )
    copies
        .firstOrNull { unresolved(it).isNotEmpty() }
        ?.let { copy ->
            return wrong(
                "`${copy.string("name")}` has layers that aren't in `${api.penpotName}` anymore: update the library in the Penpot file of the screen"
            )
        }
    val path: List<String> = listOf(name)
    val weekdays: List<String> = drawnWeekdays(copies.first(), calendar)
    val sunday: Boolean = PenpotCalendarSamples.startsOnSunday(weekdays)
    val months: List<List<DrawnDay>> = copies.map { drawnDays(it, calendar) }
    val year: Int =
        PenpotCalendarSamples.year(months, sunday)
            ?: return wrong(
                "its months aren't the 12 of a year, in order: write in each one the days from 1 to its last one, from the column of the first one"
            )
    generator.sampleImports += "$CalendarLibrary.core.Year"
    val visible =
        ScreenLeaf(
            path,
            "isMonthVisible",
            "(YearMonth) -> Boolean",
            "{ true }",
            setOf("kotlinx.datetime.YearMonth"),
        )
    val arguments: MutableList<String> = mutableListOf()
    arguments +=
        stateArgument(
            path = path,
            library = "$CalendarLibrary.compose.yearcalendar",
            type = "YearCalendarState",
            sample = "startYear = Year($year), ${firstDayOfWeek(sunday)}",
        )
    arguments += weekdayArgument(path, weekdays, sunday)
    arguments +=
        dayArguments(
            calendar,
            path,
            months.map { days ->
                days.mapNotNull { day -> day.number?.let { it to day.node } }
            },
        )
    arguments += dayClicks(calendar, path, months.flatten().map { it.node })
    arguments += "isMonthVisible = ${placeholder(visible)}"
    arguments += cardArguments(copies, api, path, indent, Month.entries)
    val rowGap: String? = gap(grid, vertical = true)
    val yearGap: String? = if (grid === node) rowGap else gap(node, vertical = true)
    calendar.scaledWidth
        ?.takeIf { hasScaledCopies(api) }
        ?.let { arguments += "${PenpotCalendarCode.MinMonthWidth} = $it" }
    rowGap?.let { arguments += "rowSpacing = $it" }
    gap(grid, vertical = false)?.let { arguments += "columnSpacing = $it" }
    yearGap?.let { arguments += "yearSpacing = $it" }
    yearPadding?.let { arguments += "scrollPadding = $it" }
    val pad: String = "    ".repeat(indent)
    fun slot(parameter: String, content: List<JsonObject>) {
        if (content.isEmpty()) return
        val code: String = content.joinToString("") { child(it, ScreenParent.Column, indent + 2) }
        val head: String = if (YearNumber in code) "{ year ->" else "{"
        arguments += "$parameter = $head\n$code$pad    }"
    }
    if (grid !== node) {
        val index: Int = layers.indexOf(grid)
        drawnYear = "$year"
        slot("yearHeader", layers.take(index))
        slot("yearFooter", layers.drop(index + 1))
        drawnYear = null
    }
    val modifiers: List<String> = margins(node) + size(node, parent) + style(node) + padding(node)
    if (modifiers.isNotEmpty()) {
        arguments += "modifier = Modifier${chain(modifiers, indent + 1)}"
    }
    return "$pad$function(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)\n"
}

/** A button of the board drawing, whose click is [reference], which Enter can click. */
internal class ScreenSubmitButton(
    val where: String,
    val reference: String,
    val isNullable: Boolean,
    /** It is marked as the button that Enter clicks, with `@enter: submit`. */
    val isMarked: Boolean,
    /** A box with a fault takes its place, so it isn't clicked. */
    val isInBox: Boolean = false,
) {
    val click: String =
        when {
            isInBox -> "Unit"
            isNullable -> "$reference?.invoke()"
            else -> "$reference()"
        }

    fun inBox(): ScreenSubmitButton =
        ScreenSubmitButton(where, reference, isNullable, isMarked, isInBox = true)
}
