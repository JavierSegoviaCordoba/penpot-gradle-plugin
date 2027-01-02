package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.JsonObject

/** The screens of the shop: a list that opens an order, and a dialog that opens over it. */
internal object OrdersScreens {

    /** All of them in one file. */
    fun file(): JsonObject = designFile(name = "Screens", boards = orderBoards() + routeBoards())

    /** The ones of the orders, without the one of [routeFile]. */
    fun orderFile(): JsonObject = designFile(name = "Orders", boards = orderBoards())

    fun routeFile(): JsonObject = designFile(name = "Routes", boards = routeBoards())

    private fun routeBoards(): List<DesignLayer> = listOf(route("narrow", 390), route("wide", 1440))

    private fun orderBoards(): List<DesignLayer> =
        listOf(
            orders("narrow", 390),
            orders("wide", 1440),
            order("narrow", 390),
            order("wide", 1440),
            cancel("narrow", 390, opens = "sheet"),
            cancel("wide", 480, opens = "dialog"),
        )

    private fun orders(size: String, width: Int): DesignLayer {
        val id = "orders-$size"
        return screen(
            id,
            """{"name": "Orders", "size": "$size", "opens": "page", "outside": true}""",
            width,
            text("$id-title", "title", "Your orders", "type.title", says = fixed("orders.title")),
            text(
                "$id-count",
                "count",
                "3 orders",
                says =
                    fixed(
                        "orders.count",
                        """{"name": "count", "words": "3", "data": true, "number": true}""",
                    ) + Wraps,
            ),
            copy("$id-field", "email", OrdersLibrary.field),
            copy("$id-paid", "paid", OrdersLibrary.checkbox),
            board(
                "$id-list",
                "orders",
                "column",
                width - 32 to 500,
                card("$id-first", "Blue notebook", size),
                card("$id-second", "Red pencil", size),
                sizing = Sizing.Fill to Sizing.Hug,
                says = mapOf("list" to """{"name": "orders"}"""),
                more = gap("space.md", 16),
            ),
        )
    }

    private fun card(id: String, name: String, size: String): DesignLayer =
        copy(
            id,
            "order",
            OrdersLibrary.orderCard,
            changes = mapOf("name" to Change(name)),
            says = mapOf("click" to goesTo("order-$size", "Order")),
        )

    private fun order(size: String, width: Int): DesignLayer {
        val id = "order-$size"
        return screen(
            id,
            """{"name": "Order", "size": "$size", "opens": "page"}""",
            width,
            copy(
                "$id-header",
                "header",
                OrdersLibrary.header,
                changes =
                    mapOf(
                        "back" to Change(says = mapOf("click" to goesTo("orders-$size", "Orders"))),
                        "label" to Change("Back", fixed("orders.back")),
                    ),
            ),
            text("$id-name", "name", "Blue notebook", "type.title", says = data("name")),
            text(
                "$id-status",
                "status",
                "On its way",
                says =
                    mapOf("text" to """{"kind": "fixed", "key": "order.sent", "chosen": true}"""),
            ),
            copy("$id-progress", "progress", OrdersLibrary.progress),
            board(
                "$id-links",
                "links",
                "row",
                width - 32 to 48,
                link("$id-help", "help", """{"kind": "outside", "name": "Help center"}"""),
                link("$id-terms", "terms", """{"kind": "link", "url": "https://example.com"}"""),
                sizing = Sizing.Fill to Sizing.Hug,
                says = mapOf("scroll" to "\"horizontal\""),
                more = gap("space.sm", 12),
            ),
            copy(
                "$id-cancel",
                "cancel",
                OrdersLibrary.button,
                changes = mapOf("label" to Change("Cancel", fixed("order.cancel"))),
                says = mapOf("click" to goesTo("cancel-$size", "Cancel order")),
            ),
        )
    }

    private fun link(id: String, name: String, click: String): DesignLayer =
        copy(
            id,
            name,
            OrdersLibrary.button,
            changes = mapOf("label" to Change(name, fixed("order.$name"))),
            says = mapOf("click" to click),
        )

    private fun cancel(size: String, width: Int, opens: String): DesignLayer {
        val id = "cancel-$size"
        return screen(
            id,
            """{"name": "Cancel order", "size": "$size", "opens": "$opens"}""",
            width,
            text("$id-question", "question", "Cancel it?", says = fixed("cancel.question")),
            copy(
                "$id-yes",
                "yes",
                OrdersLibrary.button,
                changes = mapOf("label" to Change("Yes", fixed("cancel.yes"))),
                says = mapOf("click" to """{"kind": "action", "description": "cancels it"}"""),
            ),
            horizontal = if (opens == "dialog") Sizing.Hug else Sizing.Fix,
        )
    }

    /** What is drawn by hand has no sample, so it is in a screen of its own. */
    private fun route(size: String, width: Int): DesignLayer {
        val id = "route-$size"
        return screen(
            id,
            """{"name": "Route", "size": "$size", "opens": "page", "outside": "A notification"}""",
            width,
            copy("$id-map", "map", OrdersLibrary.routeMap),
        )
    }

    private fun screen(
        id: String,
        says: String,
        width: Int,
        vararg layers: DesignLayer,
        horizontal: Sizing = Sizing.Fix,
    ): DesignLayer =
        board(
            id,
            "Board $id",
            "column",
            width to 844,
            *layers,
            sizing = horizontal to Sizing.Hug,
            says = mapOf("screen" to says),
            more =
                """"layoutGap": {"rowGap": 16, "columnGap": 16},
                "layoutPadding": {"p1": 16, "p2": 16, "p3": 16, "p4": 16}, "appliedTokens": {
                "rowGap": "space.md", "columnGap": "space.md", "p1": "space.md", "p2": "space.md",
                "p3": "space.md", "p4": "space.md"}""",
        )

    /** A string of the app, by its [key], with the [pieces] that the app puts. */
    private fun fixed(key: String, vararg pieces: String): Map<String, String> =
        mapOf(
            "text" to """{"kind": "fixed", "key": "$key", "pieces": [${pieces.joinToString()}]}"""
        )

    private fun goesTo(board: String, name: String): String =
        """{"kind": "screen", "id": "$board", "name": "$name"}"""
}
