package com.javiersc.penpot.gradle.plugin

/** The month of the deliveries, whose weekend has a background. */
internal object OrdersCalendar {

    val day: DesignLayer =
        board(
            "day",
            "day",
            "column",
            48 to 48,
            text("day-number", "number", "1", says = data("number")),
            sizing = Sizing.Fill to Sizing.Fix,
            more = """"appliedTokens": {"height": "size.control"}""",
        )

    val month: DesignLayer =
        board(
            "month",
            "month",
            "column",
            336 to 259,
            board(
                "weekdays",
                "weekdays",
                "row",
                336 to 19,
                *listOf("M", "T", "W", "T", "F").mapIndexed(::weekday).toTypedArray(),
                board(
                    "weekend",
                    "weekend",
                    "row",
                    96 to 19,
                    weekday(5, "S"),
                    weekday(6, "S"),
                    sizing = Sizing.Fill to Sizing.Hug,
                    more =
                        """"fills": [{"fillColor": "#c8d2da", "fillOpacity": 1}],
                        "appliedTokens": {"fill": "color.line"}""",
                ),
                sizing = Sizing.Fill to Sizing.Hug,
            ),
            board(
                "weeks",
                "weeks",
                "column",
                336 to 240,
                *(0 until 5).map(::week).toTypedArray(),
                sizing = Sizing.Fill to Sizing.Hug,
            ),
            sizing = Sizing.Fill to Sizing.Hug,
            says = mapOf("calendar" to """{"view": "month"}"""),
        )

    private fun weekday(index: Int, letter: String): DesignLayer =
        text("weekday-$index", "weekday", letter, says = data("weekday"))

    private fun week(index: Int): DesignLayer =
        board(
            "week-$index",
            "week",
            "row",
            336 to 48,
            *(1..7)
                .map { column ->
                    val number: Int = (index * 7 + column - 1) % 30 + 1
                    copy("day-$index-$column", "day", day, mapOf("number" to Change("$number")))
                }
                .toTypedArray(),
            sizing = Sizing.Fill to Sizing.Hug,
        )
}
