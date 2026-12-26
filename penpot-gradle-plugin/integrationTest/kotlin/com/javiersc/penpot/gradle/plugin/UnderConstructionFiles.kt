package com.javiersc.penpot.gradle.plugin

/**
 * The Penpot files, as `get-file` answers them, of an app whose screens are under construction: a
 * design system with a sidebar, a header and the notice, and the screens that use them.
 */
internal object UnderConstructionFiles {

    /** A layer of a file, by its [id], with its [properties] in JSON and its [layers]. */
    private class Layer(
        val id: String,
        val name: String,
        val type: String,
        val properties: String,
        val layers: List<Layer> = emptyList(),
    ) {
        /** This layer and the ones inside it, as the objects of a page. */
        fun objects(): List<String> {
            val shapes: String = layers.reversed().joinToString { "\"${it.id}\"" }
            val own =
                """"$id": {"id": "$id", "name": "$name", "type": "$type", "shapes": [$shapes]""" +
                    "${if (properties.isBlank()) "" else ", $properties"}}"
            return listOf(own) + layers.flatMap(Layer::objects)
        }
    }

    // region layers

    private fun board(
        id: String,
        name: String,
        direction: String?,
        width: Int,
        height: Int,
        vararg layers: Layer,
        sizing: String = "fill auto",
        more: String = "",
    ): Layer {
        val (horizontal: String, vertical: String) = sizing.split(" ")
        val layout: String =
            if (direction == null) "" else """"layout": "flex", "layoutFlexDir": "$direction", """
        return Layer(
            id = id,
            name = name,
            type = "frame",
            properties =
                """$layout"layoutItemHSizing": "$horizontal", "layoutItemVSizing": "$vertical",
                "x": 0, "y": 0, "width": $width, "height": $height${more.ifBlank { null }?.let { ", $it" }.orEmpty()}""",
            layers = layers.toList(),
        )
    }

    private fun text(
        id: String,
        text: String,
        name: String = id.substringAfterLast("-"),
        grow: String = "auto-width",
        token: String = "type.body",
    ): Layer {
        val sizing: String = if (grow == "auto-width") "auto" else "fill"
        return Layer(
            id = id,
            name = name,
            type = "text",
            properties =
                """"growType": "$grow", "layoutItemHSizing": "$sizing", "layoutItemVSizing": "auto",
                "width": 80, "height": 19, "appliedTokens": {"fill": "color.ink", "typography": "$token"},
                "content": {"type": "root", "children": [{"type": "paragraph", "textAlign": "center",
                "children": [{"text": "$text", "fontSize": "16", "lineHeight": "1.2"}]}]}""",
        )
    }

    /** A copy of a [main], with the [texts] of its layers by the name of each one. */
    private fun copy(
        id: String,
        name: String,
        main: Layer,
        texts: Map<String, String> = emptyMap(),
        links: Map<String, String> = emptyMap(),
        properties: String = "",
    ): Layer {
        fun of(layer: Layer, path: String, isRoot: Boolean): Layer {
            var own: String = layer.properties
            texts[layer.name]?.let { text ->
                own = own.replace(Regex("\"text\": \"[^\"]*\""), "\"text\": \"$text\"")
            }
            links[layer.name]?.let { own += ", ${link(it)}" }
            if (isRoot) own += ", \"componentId\": \"c-${main.id}\""
            if (isRoot && properties.isNotEmpty()) own += ", $properties"
            return Layer(
                id = path,
                name = if (isRoot) name else layer.name,
                type = layer.type,
                properties = "$own, \"shapeRef\": \"${layer.id}\"",
                layers = layer.layers.map { of(it, "$path-${it.id}", isRoot = false) },
            )
        }
        return of(main, id, isRoot = true)
    }

    /** The click of a layer that goes to the board [destination], or back if it is empty. */
    private fun link(destination: String): String {
        val action: String =
            when {
                destination.isEmpty() -> """"actionType": "prev-screen""""
                "(" in destination ->
                    """"actionType": "open-overlay", "destination": "${boardId(destination)}""""
                else -> """"actionType": "navigate", "destination": "${boardId(destination)}""""
            }
        return """"interactions": [{"eventType": "click", $action}]"""
    }

    private fun boardId(name: String): String =
        name.substringBefore(" @").lowercase().replace(Regex("[^a-z]+"), "-").trim('-')

    private fun gap(token: String): String =
        """"layoutGap": {"rowGap": 16, "columnGap": 16},
        "appliedTokens": {"rowGap": "$token", "columnGap": "$token"}"""

    // endregion

    // region design system

    private val picture: Layer =
        board(
            "picture",
            "picture",
            null,
            640,
            400,
            Layer(
                "tower",
                "tower",
                "rect",
                """"x": 280, "y": 80, "width": 80, "height": 280, "fills": [{"fillColor": "#c8323c", "fillOpacity": 1}]""",
            ),
            Layer(
                "sky",
                "sky",
                "rect",
                """"x": 0, "y": 0, "width": 640, "height": 400, "fills": [{"fillColor": "#79c6d8", "fillOpacity": 1}]""",
            ),
            sizing = "fix fix",
        )

    private val chevron: Layer =
        board(
            "chevron",
            "chevron",
            null,
            24,
            24,
            Layer(
                "chevron-path",
                "path",
                "path",
                """"x": 9, "y": 6, "width": 6, "height": 12, "content": "M9,6L15,12L9,18",
                "strokes": [{"strokeColor": "#1c2b33", "strokeOpacity": 1, "strokeWidth": 2}],
                "appliedTokens": {"strokeColor": "color.ink"}""",
            ),
            sizing = "fix fix",
        )

    private val link: Layer =
        board("link", "link", "row", 120, 40, text("link-label", "Label"), sizing = "auto auto")

    private val sidebar: Layer =
        board(
            "sidebar",
            "sidebar",
            "column",
            240,
            800,
            text("sidebar-logo", "Sample"),
            board(
                "sidebar-pages",
                "pages[]",
                "column",
                240,
                80,
                copy("sidebar-link", "link", link),
            ),
            sizing = "fix auto",
            more = """"appliedTokens": {"width": "size.sidebar"}""",
        )

    private val header: Layer =
        board("header", "header", "row", 390, 48, copy("header-back", "back", link))

    private fun notice(variant: String, isRow: Boolean, limit: String?): Layer {
        val id = "notice-$variant"
        val art: String =
            """"proportionLock": true""" +
                limit
                    ?.let {
                        """, "layoutItemMaxW": 560, "appliedTokens": {"layoutItemMaxW": "$it"}"""
                    }
                    .orEmpty()
        val filled = """"constraintsH": "leftright", "constraintsV": "topbottom""""
        val fills = """"layoutItemHSizing": "fill", "layoutItemVSizing": "fill""""
        return board(
            id,
            "notice",
            "column",
            640,
            600,
            board(
                "$id-art",
                "art",
                null,
                560,
                350,
                board(
                    "$id-image",
                    "image",
                    null,
                    560,
                    350,
                    copy(
                        "$id-cover",
                        "cover",
                        picture,
                        properties =
                            """"proportionLock": true, "width": 560, "height": 350, $filled""",
                    ),
                    more =
                        """$filled, "r1": 24, "r2": 24, "r3": 24, "r4": 24, "appliedTokens":
                        {"r1": "radius.lg", "r2": "radius.lg", "r3": "radius.lg", "r4": "radius.lg"}""",
                ),
                board(
                    "$id-glow",
                    "glow",
                    "column",
                    560,
                    350,
                    copy("$id-shine", "shine", picture, properties = fills),
                    more =
                        """$filled, "blur": {"type": "layer-blur", "value": 28}, "opacity": 0.5,
                        "layoutPadding": {"p1": 16, "p2": 12, "p3": 0, "p4": 12}, "appliedTokens":
                        {"opacity": "opacity.glow", "p1": "space.md", "p2": "space.sm", "p4": "space.sm"}""",
                ),
                sizing = "fill fix",
                more = art,
            ),
            text("$id-title", "Under construction", grow = "auto-height", token = "type.title"),
            text("$id-message", "This screen will be ready soon.", grow = "auto-height"),
            board(
                "$id-destinations",
                "destinations",
                "column",
                640,
                100,
                text("$id-caption", "Meanwhile, you can go to", grow = "auto-height"),
                board(
                    "$id-list",
                    "destinations[]",
                    if (isRow) "row" else "column",
                    640,
                    40,
                    copy(
                        "$id-button",
                        "destination",
                        button,
                        properties = """"layoutItemHSizing": "${if (isRow) "auto" else "fill"}"""",
                    ),
                    more =
                        """"layoutWrapType": "${if (isRow) "wrap" else "nowrap"}",
                        "layoutJustifyContent": "center", ${gap("space.sm")}""",
                ),
                more = gap("space.sm"),
            ),
            sizing = "fix auto",
            more = """"layoutAlignItems": "center", ${gap("space.md")}""",
        )
    }

    private val button: Layer =
        board(
            "button",
            "button",
            "row",
            120,
            40,
            text("button-label", "Label"),
            copy("button-chevron", "chevron", chevron),
            sizing = "auto auto",
            more =
                """"layoutJustifyContent": "center", "layoutAlignItems": "center", "fills": [{"fillColor": "#ffffff", "fillOpacity": 1}],
                "layoutPadding": {"p1": 12, "p2": 16, "p3": 12, "p4": 16}, "appliedTokens":
                {"fill": "color.surface", "p1": "space.sm", "p2": "space.md", "p3": "space.sm", "p4": "space.md"}""",
        )

    /** A component of the design system: its main, group, annotation and variant. */
    private fun component(
        main: Layer,
        group: String,
        annotation: String,
        variant: String?,
    ): String {
        val properties: String =
            if (variant == null) ""
            else """, "variantProperties": [{"name": "board", "value": "$variant"}]"""
        return """"c-${main.id}": {"id": "c-${main.id}", "name": "${main.name}", "path": "$group",
            "mainInstanceId": "${main.id}", "mainInstancePage": "page",
            "annotation": "$annotation"$properties}"""
    }

    /** The design system, whose notice has [noticeMark] in its annotation. */
    fun library(noticeMark: String = "@under-construction"): String {
        val notices: Map<String, Layer> =
            mapOf(
                "wide" to notice("wide", isRow = true, limit = "size.art.page"),
                "dialog" to notice("dialog", isRow = true, limit = "size.art.dialog"),
                "narrow" to notice("narrow", isRow = false, limit = null),
            )
        val mains: List<Layer> =
            listOf(picture, chevron, link, sidebar, header, button) + notices.values
        val components: List<String> =
            listOf(
                component(picture, "Images", "", null),
                component(chevron, "Icons", "", null),
                component(link, "Navigation", "@clickable: button", null),
                component(sidebar, "Navigation", "@navigation", null),
                component(header, "Navigation", "", null),
                component(button, "Actions", "@clickable: button", null),
            ) + notices.map { (variant, main) -> component(main, "Feedback", noticeMark, variant) }
        // A main is the first copy of its component
        val instances: List<Layer> = mains.map { main ->
            val properties =
                """${main.properties}, "componentId": "c-${main.id}", "mainInstance": true"""
            Layer(main.id, main.name, main.type, properties, main.layers)
        }
        return file("Library", instances, components)
    }

    // endregion

    // region screens

    /** The screens, whose boards have [mark] after their width. */
    fun screens(mark: String = " @under-construction @entry"): String =
        file("Screens", boards(mark), emptyList())

    /**
     * The file [name], with only the boards that it [isIn], whose links are in the names of the
     * layers, as `card @navigate: Trip - Detail`, and not in the prototype.
     */
    fun linked(name: String, isIn: (board: String) -> Boolean): String {
        fun linked(layer: Layer): Layer {
            val destination: String? = Destination.find(layer.properties)?.groupValues?.get(1)
            val target: String? =
                boards().firstOrNull { it.id == destination }?.name?.substringBefore(" [")
            return Layer(
                id = layer.id,
                name = if (target == null) layer.name else "${layer.name} @navigate: $target",
                type = layer.type,
                properties =
                    if (target == null) layer.properties
                    else layer.properties.replace(Destination, "\"interactions\": []"),
                layers = layer.layers.map(::linked),
            )
        }
        return file(name, boards().filter { isIn(it.name) }.map(::linked), emptyList())
    }

    private val Destination: Regex =
        Regex(""""interactions": \[\{"eventType": "click", [^}]*"destination": "([^"]+)"}]""")

    private fun boards(mark: String = " @under-construction @entry"): List<Layer> {
        fun messy(id: String, destination: String): Layer =
            Layer(
                id = id,
                name = "card",
                type = "frame",
                properties =
                    """"componentId": "c-gone", "shapeRef": "gone", "width": 400, "height": 500,
                    ${link(destination)}""",
            )
        fun content(id: String, width: String, share: String): Layer =
            board(
                "$id-content",
                "content",
                null,
                800,
                900,
                // Without tokens, a layout or its main: nothing of it is checked
                Layer("$id-shape", "shape", "circle", """"width": 10, "height": 10"""),
                messy("$id-card", "Trip - Detail [$width]"),
                messy("$id-other", share),
                sizing = "fix fix",
                more = """"layoutPadding": {"p1": 7}, "fills": [{"fillColor": "#123456"}]""",
            )
        val pages: Map<String, String> = mapOf("link" to "Trips", "label" to "Trips")
        val wide: Layer =
            board(
                "trips-wide",
                "Trips [wide]$mark",
                "column",
                1440,
                1024,
                board(
                    "trips-row",
                    "row",
                    "row",
                    1440,
                    1024,
                    copy(
                        "trips-sidebar",
                        "sidebar",
                        sidebar,
                        texts = pages,
                        links = mapOf("link" to "Trips [wide]"),
                    ),
                    content("trips-wide", "wide", "Share (dialog) [wide]"),
                ),
                sizing = "fix auto",
            )
        fun narrowHeader(id: String): Layer =
            copy(
                id,
                "header @navigation",
                header,
                texts = mapOf("label" to "Back"),
                links = mapOf("back" to ""),
            )
        val narrow: Layer =
            board(
                "trips-narrow",
                "Trips [narrow]$mark",
                "column",
                390,
                844,
                narrowHeader("trips-header"),
                content("trips-narrow", "narrow", "Share (sheet) [narrow]"),
                sizing = "fix auto",
            )
        fun detail(width: String, size: Int): Layer =
            board(
                "trip-detail-$width",
                "Trip - Detail [$width]",
                "column",
                size,
                844,
                narrowHeader("detail-$width-header"),
                sizing = "fix fix",
            )
        fun share(kind: String, width: String, size: Int): Layer =
            board(
                "share-$kind-$width",
                "Share ($kind) [$width]$mark",
                "column",
                size,
                500,
                copy(
                    "share-$width-header",
                    "header @navigation",
                    header,
                    texts = mapOf("label" to "Close"),
                    links = mapOf("back" to ""),
                ),
                Layer(
                    "share-$width-form",
                    "form",
                    "path",
                    """"width": 300, "height": 300""",
                ),
                sizing = "fix auto",
            )
        return listOf(
            wide,
            narrow,
            detail("wide", 1440),
            detail("narrow", 390),
            share("dialog", "wide", 560),
            share("sheet", "narrow", 390),
        )
    }

    // endregion

    private fun file(name: String, layers: List<Layer>, components: List<String>): String {
        val root = "00000000-0000-0000-0000-000000000000"
        val shapes: String = layers.joinToString { "\"${it.id}\"" }
        return """{"name": "$name", "data": {"components": {${components.joinToString()}},
            "pagesIndex": {"page": {"objects": {"$root": {"shapes": [$shapes]},
            ${layers.flatMap(Layer::objects).joinToString()}}}}}}"""
    }

    /** The tokens of the design system. */
    val tokens: String = run {
        fun token(name: String, type: String, value: String): String =
            """"$name": {"${'$'}type": "$type", "${'$'}value": $value}"""
        fun typography(size: String): String =
            """{"fontFamilies": ["Roboto"], "fontSizes": "$size", "fontWeights": "500",
            "lineHeights": "1.2"}"""
        """{"base": {
            "color": {${token("ink", "color", "\"#1c2b33\"")}, ${token("surface", "color", "\"#ffffff\"")}},
            "radius": {${token("lg", "borderRadius", "\"24\"")}},
            "opacity": {${token("glow", "opacity", "\"0.5\"")}},
            "size": {${token("sidebar", "sizing", "\"240\"")}, ${token("panel", "sizing", "\"400\"")},
            "art": {${token("page", "sizing", "\"560\"")}, ${token("dialog", "sizing", "\"440\"")}}},
            "space": {${token("sm", "spacing", "\"12\"")}, ${token("md", "spacing", "\"16\"")}},
            "type": {${token("body", "typography", typography("16"))},
            ${token("title", "typography", typography("32"))}},
            "breakpoint": {${token("wide", "sizing", "\"840\"")}}
            }, "${'$'}themes": [{"name": "Light", "group": "Mode", "selectedTokenSets": {"base": "enabled"}}],
            "${'$'}metadata": {"tokenSetOrder": ["base"]}}"""
    }
}
