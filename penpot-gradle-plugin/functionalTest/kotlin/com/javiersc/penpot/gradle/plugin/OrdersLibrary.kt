package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.JsonObject

/** The design system of an invented shop, with a component of each kind that is generated. */
internal object OrdersLibrary {

    fun file(tokens: JsonObject): JsonObject =
        designFile(
            name = "Library",
            components =
                listOf(
                    DesignComponent(chevron, "Icons"),
                    DesignComponent(cover, "Images"),
                    DesignComponent(button, "Actions", "state" to "default"),
                    DesignComponent(hoveredButton, "Actions", "state" to "hover"),
                    DesignComponent(disabledButton, "Actions", "state" to "disabled"),
                    DesignComponent(badge, "Feedback", "tone" to "info"),
                    DesignComponent(dangerBadge, "Feedback", "tone" to "danger"),
                    DesignComponent(progress, "Feedback"),
                    DesignComponent(field, "Forms", "state" to "default"),
                    DesignComponent(focusedField, "Forms", "state" to "focused"),
                    DesignComponent(wrongField, "Forms", "state" to "wrong"),
                    DesignComponent(checkbox, "Forms", "checked" to "no"),
                    DesignComponent(checkedBox, "Forms", "checked" to "yes"),
                    DesignComponent(orderCard, "Cards"),
                    DesignComponent(OrdersCalendar.day, "Calendar"),
                    DesignComponent(OrdersCalendar.month, "Calendar"),
                    DesignComponent(header, "Navigation"),
                    DesignComponent(routeMap, "Maps"),
                ),
            tokens = tokens,
            data =
                mapOf(
                    "languages" to """["en", "es"]""",
                    "string:orders.title" to """{"en": "Your orders", "es": "Tus pedidos"}""",
                    "string:orders.count" to
                        """{"en": {"one": "{count} order", "other": "{count} orders"},
                            "es": {"one": "{count} pedido", "other": "{count} pedidos"}}""",
                    "string:orders.back" to """{"en": "Back", "es": "Volver"}""",
                ),
        )

    // region assets

    private val chevron: DesignLayer =
        board(
            "chevron",
            "chevron",
            null,
            24 to 24,
            DesignLayer(
                id = "chevron-path",
                name = "path",
                type = "path",
                properties =
                    properties(
                        """"x": 9, "y": 6, "width": 6, "height": 12, "content": "M9,6L15,12L9,18",
                        "strokes": [{"strokeColor": "#1c2b33", "strokeOpacity": 1,
                        "strokeWidth": 2}], "appliedTokens": {"strokeColor": "color.ink"}"""
                    ),
            ),
            sizing = Sizing.Fix to Sizing.Fix,
        )

    private val cover: DesignLayer =
        board(
            "cover",
            "cover",
            null,
            320 to 160,
            DesignLayer(
                id = "cover-sky",
                name = "sky",
                type = "rect",
                properties =
                    properties(
                        """"x": 0, "y": 0, "width": 320, "height": 160,
                        "fills": [{"fillColor": "#79c6d8", "fillOpacity": 1}]"""
                    ),
            ),
            sizing = Sizing.Fix to Sizing.Fix,
        )

    // endregion

    // region actions and feedback

    val button: DesignLayer = button("button", fill = "color.primary")

    private val hoveredButton: DesignLayer = button("button-hover", fill = "color.ink")

    private val disabledButton: DesignLayer =
        button("button-disabled", fill = "color.primary", opacity = true)

    private fun button(id: String, fill: String, opacity: Boolean = false): DesignLayer =
        board(
            id,
            "button",
            "row",
            160 to 48,
            text("$id-label", "label", "Label", fill = "color.surface", says = data("label")),
            copy("$id-chevron", "chevron", chevron),
            says =
                mapOf("click" to Undecided, "variants" to """{"disabled": "state = disabled"}"""),
            more =
                """"layoutAlignItems": "center", ${if (opacity) "\"opacity\": 0.5," else ""}
                "fills": [{"fillColor": "#0f6e84", "fillOpacity": 1}], $Padding, $Corners,
                "appliedTokens": {"fill": "$fill", $PaddingTokens, $CornerTokens
                ${if (opacity) ", \"opacity\": \"opacity.disabled\"" else ""}}""",
        )

    private val badge: DesignLayer = badge("badge", fill = "color.primary")

    private val dangerBadge: DesignLayer = badge("badge-danger", fill = "color.danger")

    private fun badge(id: String, fill: String): DesignLayer =
        board(
            id,
            "badge",
            "row",
            120 to 62,
            text(
                "$id-label",
                "label",
                "New",
                "type.title",
                "color.surface",
                says = data("label") + Shrinks,
            ),
            more =
                """"fills": [{"fillColor": "#0f6e84", "fillOpacity": 1}], $Padding, $Corners,
                "appliedTokens": {"fill": "$fill", $PaddingTokens, $CornerTokens}""",
        )

    val progress: DesignLayer =
        board(
            "progress",
            "progress",
            "row",
            200 to 8,
            DesignLayer(
                id = "progress-fill",
                name = "fill",
                type = "rect",
                says = mapOf("progress" to "\"width\""),
                properties =
                    properties(
                        """"x": 0, "y": 0, "width": 50, "height": 8, "layoutItemHSizing": "fix",
                        "layoutItemVSizing": "fill", "fills": [{"fillColor": "#0f6e84",
                        "fillOpacity": 1}], "appliedTokens": {"fill": "color.primary"}"""
                    ),
            ),
            sizing = Sizing.Fill to Sizing.Fix,
            more =
                """"fills": [{"fillColor": "#c8d2da", "fillOpacity": 1}],
                "appliedTokens": {"fill": "color.line", "height": "size.bar"}""",
        )

    // endregion

    // region forms

    val field: DesignLayer = field("field", line = "color.line")

    private val focusedField: DesignLayer = field("field-focused", line = "color.primary")

    private val wrongField: DesignLayer =
        field("field-wrong", line = "color.danger", isWrong = true)

    private fun field(id: String, line: String, isWrong: Boolean = false): DesignLayer {
        val help: DesignLayer =
            text("$id-help", "help", "Write an email", fill = "color.danger", says = data("help"))
        return board(
            id,
            "field",
            "column",
            320 to 98,
            text("$id-label", "label", "Email", says = data("label")),
            board(
                "$id-box",
                "box",
                "row",
                320 to 48,
                text("$id-value", "value", "john@example.com", says = data("value")),
                sizing = Sizing.Fill to Sizing.Fix,
                more =
                    """"layoutAlignItems": "center", "strokes": [{"strokeColor": "#c8d2da",
                    "strokeOpacity": 1, "strokeWidth": 1, "strokeAlignment": "inner",
                    "strokeStyle": "solid"}], "appliedTokens": {"height": "size.control",
                    "strokeColor": "$line", "strokeWidth": "border.thin"}""",
            ),
            if (isWrong) help
            else
                help.copy(
                    properties = JsonObject(help.properties + properties("\"hidden\": true"))
                ),
            sizing = Sizing.Fill to Sizing.Hug,
            says =
                mapOf(
                    "field" to
                        """{"type": "email", "error": "help", "focusedVariant": "state = focused",
                            "errorVariant": "state = wrong", "duration": "motion.fast",
                            "selectAll": true}""",
                    "keyboard" to
                        """{"startsHere": true, "enter": "next", "keys": {"escape": "dismiss"}}""",
                ),
            more = gap("space.sm", 12),
        )
    }

    val checkbox: DesignLayer = checkbox("checkbox", fill = "color.surface")

    private val checkedBox: DesignLayer = checkbox("checkbox-on", fill = "color.primary")

    private fun checkbox(id: String, fill: String): DesignLayer =
        board(
            id,
            "checkbox",
            "row",
            24 to 24,
            sizing = Sizing.Fix to Sizing.Fix,
            says =
                mapOf(
                    "click" to """{"kind": "undecided", "as": "checkbox"}""",
                    "accessibleName" to "\"Only the paid ones\"",
                    "variants" to """{"selected": "checked = yes"}""",
                ),
            more =
                """"fills": [{"fillColor": "#ffffff", "fillOpacity": 1}], $Corners,
                "appliedTokens": {"fill": "$fill", "width": "size.check", "height": "size.check",
                $CornerTokens}""",
        )

    // endregion

    // region composed

    val orderCard: DesignLayer =
        board(
            "order",
            "order card",
            "column",
            358 to 240,
            copy("order-cover", "cover", cover),
            text("order-name", "name", "Blue notebook", says = data("name")),
            text("order-price", "price", "12.50 €", says = data("price") + Wraps),
            copy("order-badge", "badge", badge, mapOf("label" to Change("Paid"))),
            sizing = Sizing.Fill to Sizing.Hug,
            says = mapOf("click" to Undecided),
            more =
                """"fills": [{"fillColor": "#ffffff", "fillOpacity": 1}],
                "layoutGap": {"rowGap": 12, "columnGap": 12}, $Padding, $Corners,
                "appliedTokens": {"fill": "color.surface", "rowGap": "space.sm",
                "columnGap": "space.sm", $PaddingTokens, $CornerTokens}""",
        )

    val header: DesignLayer =
        board(
            "header",
            "header",
            "row",
            390 to 48,
            copy("header-back", "back", button),
            sizing = Sizing.Fill to Sizing.Hug,
            says = mapOf("navigation" to "true"),
        )

    /** The app draws it by hand. */
    val routeMap: DesignLayer =
        board(
            "map",
            "map",
            null,
            320 to 160,
            sizing = Sizing.Fill to Sizing.Fix,
            says = mapOf("custom" to """{"name": "route map"}"""),
            more = """"appliedTokens": {"height": "size.map"}""",
        )

    // endregion
}

private const val Undecided: String = """{"kind": "undecided"}"""

private const val Padding: String = """"layoutPadding": {"p1": 12, "p2": 16, "p3": 12, "p4": 16}"""

private const val PaddingTokens: String =
    """"p1": "space.sm", "p2": "space.md", "p3": "space.sm", "p4": "space.md""""

private const val Corners: String = """"r1": 10, "r2": 10, "r3": 10, "r4": 10"""

private const val CornerTokens: String =
    """"r1": "radius.md", "r2": "radius.md", "r3": "radius.md", "r4": "radius.md""""

private val Shrinks: Pair<String, String> =
    "room" to """{"lines": 1, "tooLong": "shrink", "smallest": "type.body"}"""

internal val Wraps: Pair<String, String> = "room" to """{"tooLong": "wrap"}"""

internal fun gap(token: String, value: Int): String =
    """"layoutGap": {"rowGap": $value, "columnGap": $value},
    "appliedTokens": {"rowGap": "$token", "columnGap": "$token"}"""

/** A text that is data of the app, by its [name]. */
internal fun data(name: String): Map<String, String> =
    mapOf("text" to """{"kind": "data", "name": "$name"}""")
