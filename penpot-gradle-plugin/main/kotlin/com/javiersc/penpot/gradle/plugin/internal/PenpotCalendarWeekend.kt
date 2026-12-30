package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarCode.Companion.decapitalized

/** The weekend of the calendars, which is the one of the region of the user. */
internal object PenpotCalendarWeekend {

    fun parameter(prefix: String): PenpotCalendarCode.Parameter =
        PenpotCalendarCode.Parameter(
            name = PenpotCalendarCode.Weekend,
            type = "Set<DayOfWeek>",
            doc = "the days of the weekend, the ones of the region of the user by default.",
            default = "${prefix.decapitalized()}CalendarWeekend()",
        )

    val Imports: List<String> =
        listOf(
            "androidx.compose.runtime.ReadOnlyComposable",
            "androidx.compose.ui.text.intl.Locale",
        )

    /** The regions whose weekend is another one are the ones of the CLDR 49, in its week data. */
    val Code: String =
        """
        |/** The days of the weekend in the region of the user. */
        |@Composable
        |@ReadOnlyComposable
        |internal fun designCalendarWeekend(): Set<DayOfWeek> =
        |    when (Locale.current.region.uppercase()) {
        |        "AF" -> setOf(DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        |        "IR" -> setOf(DayOfWeek.FRIDAY)
        |        "IN", "UG" -> setOf(DayOfWeek.SUNDAY)
        |        "BH", "DZ", "EG", "IL", "IQ", "JO", "KW", "LY", "OM", "QA", "SA", "SD", "SY", "YE" ->
        |            setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        |        else -> setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        |    }
        |"""
            .trimMargin()
}
