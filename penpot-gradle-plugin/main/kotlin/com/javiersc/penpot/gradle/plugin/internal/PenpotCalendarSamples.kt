package com.javiersc.penpot.gradle.plugin.internal

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import kotlinx.serialization.json.JsonObject

/**
 * The 12 color tokens of a layer whose color changes with the month, as `color.month.january.frame`
 * and the ones of the other months: the design uses the one of the month that it draws. The months
 * are folders with the same tokens, so they have one class: see [PenpotTokenFolder].
 */
internal class PenpotMonthTokens(private val path: List<String>) {

    /** The folder of the months, as `color.month`. */
    val folder: String = path.dropLast(2).joinToString(".")

    /** The name of the token in the folder of each month, as `frame`. */
    val name: String = path.last()

    /** The tokens, in the order of the year. */
    val names: List<String> = Names.map { "$folder.$it.$name" }

    /** `color.month.*.frame`. */
    val pattern: String = "$folder.*.$name"

    companion object {

        val Names: List<String> = Month.entries.map { it.name.lowercase() }

        /** The tokens of the months that [token] is one of, or null if it isn't of a month. */
        fun of(token: String): PenpotMonthTokens? {
            val path: List<String> = token.split(".")
            val isOfMonth: Boolean = path.size > 3 && path[path.size - 2] in Names
            return if (isOfMonth) PenpotMonthTokens(path) else null
        }

        /** The month of [token], as `color.month.january.frame`. */
        fun month(token: String): Month? = of(token)?.let { Month.of(it.names.indexOf(token) + 1) }
    }
}

/** A day that a copy of a calendar draws, in its [column], from 0, null [number] for a blank. */
internal class DrawnDay(val node: JsonObject, val column: Int, val number: Int?)

/** The dates of the calendars drawn in the screens, which only have the numbers of their days. */
internal object PenpotCalendarSamples {

    /** Where the dates drawn are looked for, from the first one: they repeat before 40 years. */
    val Years: IntRange = 2025..2064

    /** The first column is a Sunday, as `S` or `D`, and not a Monday, as `M` or `L`. */
    fun startsOnSunday(weekdays: List<String>): Boolean =
        weekdays.firstOrNull()?.trim()?.firstOrNull()?.uppercaseChar() in setOf('S', 'D')

    /**
     * The first month whose days are [days], each one in its column. More than one month has the
     * same days, as May 2026 and January 2027, so it is the one of [color], the month whose colors
     * the design has, when that one can have them.
     */
    fun month(days: List<DrawnDay>, sunday: Boolean, color: Month? = null): YearMonth? =
        months().firstOrNull { it.month == color && isMonth(it, days, sunday) }
            ?: months().firstOrNull { isMonth(it, days, sunday) }

    /** The first year whose months are [months], in order. */
    fun year(months: List<List<DrawnDay>>, sunday: Boolean): Int? = Years.firstOrNull { year ->
        months.withIndex().all { (index, days) ->
            isMonth(YearMonth.of(year, index + 1), days, sunday)
        }
    }

    /** The first date of the first week whose days are [numbers]. */
    fun week(numbers: List<Int?>, sunday: Boolean): LocalDate? {
        val first: Int = numbers.firstOrNull() ?: return null
        val start: DayOfWeek = if (sunday) DayOfWeek.SUNDAY else DayOfWeek.MONDAY
        return months()
            .filter { first in 1..it.lengthOfMonth() }
            .map { it.atDay(first) }
            .firstOrNull { date ->
                date.dayOfWeek == start &&
                    numbers == List(numbers.size) { date.plusDays(it.toLong()).dayOfMonth }
            }
    }

    private fun months(): Sequence<YearMonth> =
        Years.asSequence().flatMap { year ->
            (1..PenpotCalendarLayers.MonthsOfYear).asSequence().map { YearMonth.of(year, it) }
        }

    private fun isMonth(month: YearMonth, days: List<DrawnDay>, sunday: Boolean): Boolean {
        val numbered: List<DrawnDay> = days.filter { it.number != null }
        val fromMonday: Int = month.atDay(1).dayOfWeek.ordinal
        val column: Int =
            if (sunday) (fromMonday + 1) % PenpotCalendarLayers.DaysOfWeek else fromMonday
        return numbered.map { it.number } == (1..month.lengthOfMonth()).toList() &&
            numbered.first().column == column
    }

    /**
     * A function of [date] with the values of the design, the ones of [months] by the number of
     * their day, which [subject] is: the value that most days have is the one of the days that the
     * design doesn't draw.
     */
    fun function(date: String, subject: String, months: List<List<Pair<Int, String>>>): String {
        /** The code of a month, and if it depends on the day. */
        fun days(values: List<Pair<Int, String>>): Pair<String, Boolean> {
            val byValue: Map<String, List<Int>> = values.groupBy({ it.second }, { it.first })
            val common: String = byValue.maxBy { it.value.size }.key
            if (byValue.size == 1) return common to false
            val branches: List<String> =
                (byValue - common).map { (value, days) ->
                    "${days.sorted().joinToString()} -> $value"
                } + "else -> $common"
            return branches.block("when ($subject)") to true
        }
        val drawn: List<Pair<String, Boolean>> = months.map(::days)
        val codes: List<String> = drawn.map { it.first }
        val changesWithMonth: Boolean = codes.distinct().size > 1
        val code: String =
            if (!changesWithMonth) codes.first()
            else
                codes
                    .mapIndexed { index, days ->
                        "${if (index == codes.lastIndex) "else" else "${index + 1}"} -> $days"
                    }
                    .block("when ($date.month.ordinal + 1)")
        val head: String = if (changesWithMonth || drawn.first().second) "{ $date ->" else "{"
        return listOf(code).block(head, open = "").prependIndent("        ").trimStart()
    }

    private fun List<String>.block(head: String, open: String = " {"): String =
        joinToString("\n", prefix = "$head$open\n", postfix = "\n}") { it.prependIndent("    ") }
}
