package com.javiersc.penpot.gradle.plugin.internal

/** The names of the days of the week of a calendar, each one in its column. */
internal fun PenpotVariantWriter.calendarWeekdays(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val weekday: String = PenpotCalendarParameter.Weekday
    fun label(text: PenpotShape): Call? {
        val textStyle: TextStyleCall = textStyle(text) ?: return null
        writing.sharedFiles += PenpotSharedFile.BaseText
        return Call(
            function = PenpotBaseText.function(generator.themePrefix),
            arguments =
                listOf(
                    Arg("text", "$weekday(dayOfWeek)"),
                    Arg("style", call = textStyle.call),
                ) + lineArguments(text, Parent.Row, shape).ofBaseText(),
            modifiers = listOf(baseline(text)),
        )
    }
    val marks: List<PenpotShape> = shape.children.filter { it.type != "text" }
    if (marks.isNotEmpty()) {
        return markedWeekdays(shape, marks, parent, parentShape, ::label)
    }
    val label: Call = label(shape.children.first()) ?: return null
    writing.imports +=
        listOf(
            PenpotComponentImports.Row,
            PenpotComponentImports.Box,
            PenpotComponentImports.Alignment,
        )
    return Call(
        function = "Row",
        modifiers = placement(shape, parent, parentShape),
        children =
            listOf(
                Call(
                    function = "daysOfWeek(firstDayOfWeek).forEach",
                    lambda = listOf("dayOfWeek"),
                    children =
                        listOf(
                            Call(
                                function = "Box",
                                arguments = listOf(Arg("contentAlignment", "Alignment.Center")),
                                modifiers = listOf(Call("weight", listOf(Arg(null, "1f")))),
                                children = listOf(label),
                            )
                        ),
                )
            ),
    )
}

/**
 * The names of the days of the week, with the ones of the weekend in [marks], a board with both or
 * one for each, whose background is behind both. The two halves of the design are only one here, so
 * their stroke, which hides their joint, isn't drawn: it has the color of their fill.
 */
internal fun PenpotVariantWriter.markedWeekdays(
    shape: PenpotShape,
    marks: List<PenpotShape>,
    parent: Parent,
    parentShape: PenpotShape?,
    label: (PenpotShape) -> Call?,
): Call? {
    val mark: PenpotShape = marks.first()
    val fills: List<String?> = marks.map { it.tokens["fill"] }.distinct()
    if (marks.sumOf { it.children.size } != DrawnWeekend || fills.size > 1) {
        problem(
            PenpotComponentRule.Layers,
            "${shape.what()} has ${marks.sumOf { it.children.size }} days of the week " +
                "in boards: only the 2 days of the weekend have one, or one each " +
                "with the same fill, and the other 5 are out of it",
        )
        return null
    }
    if (
        marks.any {
            it.strokes.isNotEmpty() && it.tokens["strokeColor"] != fills.single()
        }
    ) {
        problem(
            PenpotComponentRule.Unsupported,
            "${mark.what()} has a stroke of another color than its fill, which the " +
                "days of the week don't draw: remove it, or give it the color of the fill",
        )
        return null
    }
    if (marks.any { it.strokes.isNotEmpty() }) generator.weekendStrokes += writing.component.name
    val hasHeight: Boolean = mark.verticalSizing == "fix"
    val height: String =
        if (!hasHeight) "null"
        else {
            val token: String? = mark.tokens["height"]
            tokenReference(mark, token, PenpotTokenKind.Dp, "height") {
                "${mark.prefix()}height ${mark.height.designNumber()} is fixed: make it hug " +
                    "or apply a sizing token to its height"
            } ?: return null
        }
    val plain: PenpotShape = shape.children.first { it.type == "text" }
    marksWeekend = true
    val fill: Call =
        background(mark, shapeExpression = null)
            ?: run {
                problem(
                    PenpotComponentRule.Layers,
                    "${mark.what()} has no fill, which is what marks its days: add one, or " +
                        "take its texts out of it",
                )
                return null
            }
    writing.imports += "androidx.compose.foundation.layout.PaddingValues"
    // Of two halves, the corners of the start of the first one are the ones of both
    val corners: String =
        (if (marks.size == 1) designShape(mark)
        else if (!mark.isSet("r1", mark.radius["r1"] ?: 0.0)) null
        else
            tokenReference(mark, mark.tokens["r1"], PenpotTokenKind.Dp, "r1")?.let {
                writing.imports += PenpotComponentImports.RoundedCornerShape
                "RoundedCornerShape($it)"
            })
            ?: "RoundedCornerShape(0.dp)"
                .also {
                    writing.imports +=
                        listOf(PenpotComponentImports.RoundedCornerShape, PenpotComponentImports.Dp)
                }
    val markedLabel: Call = label(mark.children.first()) ?: return null
    val content: List<Call> =
        listOf(
            Call("if (dayOfWeek in weekend)", children = listOf(markedLabel)),
            Call("else", children = listOf(label(plain) ?: return null)),
        )
    return Call(
        function = "${generator.calendarPrefix}CalendarWeekdays",
        arguments =
            listOf(
                Arg("firstDayOfWeek", "firstDayOfWeek"),
                Arg(PenpotCalendarCode.Weekend, PenpotCalendarCode.Weekend),
                Arg("color", fill.arguments.first().value),
                Arg("shape", corners),
                Arg(
                    "contentPadding",
                    paddingValues(mark, mark.padding, PaddingKeys, what = "padding"),
                ),
                Arg("height", height),
            ),
        modifiers =
            placement(shape, parent, parentShape) +
                listOfNotNull(padding(shape, shape.padding, PaddingKeys, what = "padding")),
        lambda = listOf("weekend", "dayOfWeek"),
        children = content,
    )
}

/** The place of the days, or of the months, of a calendar, whose code its card takes. */
internal fun PenpotVariantWriter.calendarContent(
    layers: PenpotCalendarLayers,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val view: PenpotCalendarView = writing.marks.calendar ?: return null
    val isMonths: Boolean = view == PenpotCalendarView.Months
    val mark: String = PenpotMarks.said(PenpotMarks.Calendar, view.value)
    fun gap(shape: PenpotShape, key: String): String? {
        val value: Double = shape.gap[key] ?: 0.0
        if (!shape.isSet(key, value)) return null
        return tokenReference(shape, shape.tokens[key], PenpotTokenKind.Dp, key) {
            "${shape.prefix()}the gap ${value.designNumber()} has no token: " +
                generator.hints.apply(PenpotTokenHints.Kind.Spacing, value)
        }
    }
    val content: PenpotShape = layers.content
    val row: PenpotShape = layers.rows.first()
    if (!isMonths) {
        layers.rows
            .filter { it.isSet("columnGap", it.gap["columnGap"] ?: 0.0) }
            .forEach {
                problem(
                    PenpotComponentRule.Layout,
                    "${it.what()} is a week of `$mark`, whose 7 days have equal " +
                        "columns: remove its gap, and spread its days",
                )
            }
    }
    val item: PenpotShape = layers.items.first()
    val main: PenpotShape? =
        generator.componentsByName[layers.component]?.variants?.firstOrNull()?.root
    val width: String? = item.tokens["width"] ?: main?.tokens?.get("width")
    val height: String? = item.tokens["height"] ?: main?.tokens?.get("height")
    val isFixed: Boolean = item.horizontalSizing == "fix"
    val minWidth: String? = item.tokens["layoutItemMinW"] ?: main?.tokens?.get("layoutItemMinW")
    if (isMonths && minWidth == null) {
        problem(
            PenpotComponentRule.Sizes,
            "it is `$mark`, but a month has no minimum width, which says how many " +
                "fit in a row: apply a sizing token to the minimum width of the main " +
                "of `${layers.component}`",
        )
    }
    fun size(name: String?): String? = name?.let {
        tokenReference(item, it, PenpotTokenKind.Dp, "width")
    }
    val hasYears: Boolean = !isMonths && variant.root.tokens["layoutItemMinW"] != null
    val scaled: PenpotShape? = writing.drawnStates.scaled
    if (hasYears && scaled != null && scaled.tokens["layoutItemMinW"] == null) {
        problem(
            PenpotComponentRule.Sizes,
            "its smaller drawing has no minimum width, which says how narrow a month " +
                "of a year can be: apply a sizing token to it",
        )
    }
    calendarStyle =
        PenpotCalendarStyle(
            rowGap = gap(if (layers.rows.size > 1) content else row, "rowGap"),
            columnGap = if (isMonths) gap(row, "columnGap") else null,
            itemWidth = if (isFixed) size(width) else null,
            itemRatio =
                when {
                    // As high as wide, with any width
                    width != null && width == height -> "1f"
                    item.proportionLock && item.height > 0.0 && height == null ->
                        "${item.width.designNumber()}f / ${item.height.designNumber()}f"
                    else -> null
                },
            itemMinWidth = size(minWidth.takeIf { isMonths }),
            minWidth = size(variant.root.tokens["layoutItemMinW"]),
            scaledWidth = size(writing.drawnStates.scaled?.tokens?.get("layoutItemMinW")),
            columns =
                if (layers.rows.size > 1) row.children.size else PenpotCalendarLayers.MonthsOfYear,
        )
    val modifiers: List<Call> =
        placement(content, parent, parentShape) +
            decoration(content, shapeOf(content)) +
            listOfNotNull(padding(content, content.padding, PaddingKeys, what = "padding"))
    writing.imports += PenpotComponentImports.Box
    return Call(
        function = "Box",
        modifiers = modifiers,
        children = listOf(Call(PenpotCalendarCode.Content)),
    )
}

internal fun PenpotVariantWriter.styleDefault(name: String, value: () -> String) {
    if (name !in styleDefaults) styleDefaults[name] = writing.written(value)
}

/** Something is drawn while the field has the focus. */
internal val PenpotVariantWriter.usesFocus: Boolean
    get() = focusedState != null

/** The days of the weekend in a design. The app has the ones of the region of its user. */
private const val DrawnWeekend: Int = 2
