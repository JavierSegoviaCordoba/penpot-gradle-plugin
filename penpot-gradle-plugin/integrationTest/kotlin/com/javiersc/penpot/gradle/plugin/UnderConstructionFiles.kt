package com.javiersc.penpot.gradle.plugin

/**
 * The Penpot files, as `get-file` answers them, of an app whose screens are under construction: a
 * design system with a sidebar, a header and the notice, and the screens that use them.
 */
internal object UnderConstructionFiles {

    // region layers

    private fun board(
        id: String,
        name: String,
        direction: String?,
        width: Int,
        height: Int,
        vararg layers: SampleLayer,
        sizing: String = "fill auto",
        more: String = "",
        says: Map<String, String> = emptyMap(),
    ): SampleLayer {
        val (horizontal: String, vertical: String) = sizing.split(" ")
        val layout: String =
            if (direction == null) "" else """"layout": "flex", "layoutFlexDir": "$direction", """
        return SampleLayer(
            id = id,
            name = name,
            type = "frame",
            properties =
                """$layout"layoutItemHSizing": "$horizontal", "layoutItemVSizing": "$vertical",
                "x": 0, "y": 0, "width": $width, "height": $height${more.ifBlank { null }?.let { ", $it" }.orEmpty()}""",
            layers = layers.toList(),
            says = says,
        )
    }

    private fun text(
        id: String,
        text: String,
        name: String = id.substringAfterLast("-"),
        grow: String = "auto-width",
        token: String = "type.body",
    ): SampleLayer {
        val sizing: String = if (grow == "auto-width") "auto" else "fill"
        return SampleLayer(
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
        main: SampleLayer,
        texts: Map<String, String> = emptyMap(),
        links: Map<String, String> = emptyMap(),
        properties: String = "",
        says: Map<String, String> = emptyMap(),
    ): SampleLayer {
        fun of(layer: SampleLayer, path: String, isRoot: Boolean): SampleLayer {
            var own: String = layer.properties
            texts[layer.name]?.let { text ->
                own = own.replace(Regex("\"text\": \"[^\"]*\""), "\"text\": \"$text\"")
            }
            links[layer.name]?.let { own += ", ${link(it)}" }
            if (isRoot) own += ", \"componentId\": \"c-${main.id}\""
            if (isRoot && properties.isNotEmpty()) own += ", $properties"
            return SampleLayer(
                id = path,
                name = if (isRoot) name else layer.name,
                type = layer.type,
                properties = "$own, \"shapeRef\": \"${layer.id}\"",
                layers = layer.layers.map { of(it, "$path-${it.id}", isRoot = false) },
                // Penpot copies the data of the main too
                says = layer.says + if (isRoot) says else emptyMap(),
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
        name.lowercase().replace(Regex("[^a-z]+"), "-").trim('-')

    private fun gap(token: String): String =
        """"layoutGap": {"rowGap": 16, "columnGap": 16},
        "appliedTokens": {"rowGap": "$token", "columnGap": "$token"}"""

    // endregion

    // region design system

    private val picture: SampleLayer =
        board(
            "picture",
            "picture",
            null,
            640,
            400,
            SampleLayer(
                "tower",
                "tower",
                "rect",
                """"x": 280, "y": 80, "width": 80, "height": 280, "fills": [{"fillColor": "#c8323c", "fillOpacity": 1}]""",
            ),
            SampleLayer(
                "sky",
                "sky",
                "rect",
                """"x": 0, "y": 0, "width": 640, "height": 400, "fills": [{"fillColor": "#79c6d8", "fillOpacity": 1}]""",
            ),
            sizing = "fix fix",
        )

    private val chevron: SampleLayer =
        board(
            "chevron",
            "chevron",
            null,
            24,
            24,
            SampleLayer(
                "chevron-path",
                "path",
                "path",
                """"x": 9, "y": 6, "width": 6, "height": 12, "content": "M9,6L15,12L9,18",
                "strokes": [{"strokeColor": "#1c2b33", "strokeOpacity": 1, "strokeWidth": 2}],
                "appliedTokens": {"strokeColor": "color.ink"}""",
            ),
            sizing = "fix fix",
        )

    private val link: SampleLayer =
        board("link", "link", "row", 120, 40, text("link-label", "Label"), sizing = "auto auto")

    private val sidebar: SampleLayer =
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

    private val header: SampleLayer =
        board("header", "header", "row", 390, 48, copy("header-back", "back", link))

    private fun notice(variant: String, isRow: Boolean, limit: String?): SampleLayer {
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

    private val button: SampleLayer =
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

    /** A component of the design system: its main, group and variant. */
    private fun component(main: SampleLayer, group: String, variant: String? = null): String {
        val properties: String =
            if (variant == null) ""
            else """, "variantProperties": [{"name": "board", "value": "$variant"}]"""
        return """"c-${main.id}": {"id": "c-${main.id}", "name": "${main.name}", "path": "$group",
            "mainInstanceId": "${main.id}", "mainInstancePage": "page",
            "annotation": ""$properties}"""
    }

    /** What the components of the design system say, by their names. */
    val librarySays: Map<String, Map<String, String>> =
        mapOf(
            "link" to mapOf("click" to """{"kind": "undecided"}"""),
            "sidebar" to mapOf("navigation" to "true"),
            "button" to mapOf("click" to """{"kind": "undecided"}"""),
            "notice" to mapOf("notice" to "\"underConstruction\""),
        )

    /** The design system, whose components say [says], by their names. */
    fun library(says: Map<String, Map<String, String>> = librarySays): String {
        val notices: Map<String, SampleLayer> =
            mapOf(
                "wide" to notice("wide", isRow = true, limit = "size.art.page"),
                "dialog" to notice("dialog", isRow = true, limit = "size.art.dialog"),
                "narrow" to notice("narrow", isRow = false, limit = null),
            )
        val mains: List<SampleLayer> =
            listOf(picture, chevron, link, sidebar, header, button) + notices.values
        val components: List<String> =
            listOf(
                component(picture, "Images"),
                component(chevron, "Icons"),
                component(link, "Navigation"),
                component(sidebar, "Navigation", null),
                component(header, "Navigation"),
                component(button, "Actions"),
            ) + notices.map { (variant, main) -> component(main, "Feedback", variant) }
        // A main is the first copy of its component
        val instances: List<SampleLayer> = mains.map { main ->
            val properties =
                """${main.properties}, "componentId": "c-${main.id}", "mainInstance": true"""
            SampleLayer(
                main.id,
                main.name,
                main.type,
                properties,
                main.layers,
                says[main.name].orEmpty(),
            )
        }
        return file("Library", instances, components)
    }

    // endregion

    // region screens

    /** What a [board] says of its screen: only the detail of a trip is finished. */
    fun screenOf(board: String): SampleScreen =
        if (board.startsWith("Trip - Detail")) SampleScreen()
        else SampleScreen(isUnderConstruction = true, isOpenedFromOutside = true)

    /**
     * The screens, whose boards say what [screen] has by their names. The one that opens over the
     * others is a panel if it [isPanel], and if not a dialog or a sheet. Its header [isNavigation].
     */
    fun screens(
        isPanel: Boolean = false,
        isNavigation: Boolean = true,
        screen: (board: String) -> SampleScreen = ::screenOf,
    ): String = file("Screens", boards(isPanel, isNavigation, screen), emptyList())

    /**
     * The file [name], with only the boards that it [isIn], whose links are in what the layers say,
     * and not in the prototype.
     */
    fun linked(
        name: String,
        screen: (board: String) -> SampleScreen = ::screenOf,
        isIn: (board: String) -> Boolean = { true },
    ): String {
        fun linked(layer: SampleLayer): SampleLayer {
            val destination: String? = Destination.find(layer.properties)?.groupValues?.get(1)
            val target: String? =
                boards()
                    .firstOrNull { it.id == destination }
                    ?.let { """{"kind": "screen", "id": "${it.id}", "name": "${it.name}"}""" }
            return SampleLayer(
                id = layer.id,
                name = layer.name,
                type = layer.type,
                properties =
                    if (target == null) layer.properties
                    else layer.properties.replace(Destination, "\"interactions\": []"),
                layers = layer.layers.map(::linked),
                says = if (target == null) layer.says else layer.says + ("click" to target),
            )
        }
        return file(
            name,
            boards(screen = screen).filter { isIn(it.name) }.map(::linked),
            emptyList(),
        )
    }

    private val Destination: Regex =
        Regex(""""interactions": \[\{"eventType": "click", [^}]*"destination": "([^"]+)"}]""")

    private fun boards(
        isPanel: Boolean = false,
        isNavigation: Boolean = true,
        screen: (board: String) -> SampleScreen = ::screenOf,
    ): List<SampleLayer> {
        fun says(board: String): Map<String, String> = mapOf("screen" to screen(board).json(board))
        val ofHeader: Map<String, String> =
            if (isNavigation) mapOf("navigation" to "true") else emptyMap()
        val dialog: String = if (isPanel) "panel" else "dialog"
        val sheet: String = if (isPanel) "panel" else "sheet"
        fun messy(id: String, destination: String): SampleLayer =
            SampleLayer(
                id = id,
                name = "card",
                type = "frame",
                properties =
                    """"componentId": "c-gone", "shapeRef": "gone", "width": 400, "height": 500,
                    ${link(destination)}""",
            )
        fun content(id: String, width: String, share: String): SampleLayer =
            board(
                "$id-content",
                "content",
                null,
                800,
                900,
                // Without tokens, a layout or its main: nothing of it is checked
                SampleLayer("$id-shape", "shape", "circle", """"width": 10, "height": 10"""),
                messy("$id-card", "Trip - Detail [$width]"),
                messy("$id-other", share),
                sizing = "fix fix",
                more = """"layoutPadding": {"p1": 7}, "fills": [{"fillColor": "#123456"}]""",
            )
        val pages: Map<String, String> = mapOf("link" to "Trips", "label" to "Trips")
        val wide: SampleLayer =
            board(
                "trips-wide",
                "Trips [wide]",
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
                    content("trips-wide", "wide", "Share ($dialog) [wide]"),
                ),
                sizing = "fix auto",
                says = says("Trips [wide]"),
            )
        fun narrowHeader(id: String): SampleLayer =
            copy(
                id,
                "header",
                header,
                texts = mapOf("label" to "Back"),
                links = mapOf("back" to ""),
                says = ofHeader,
            )
        val narrow: SampleLayer =
            board(
                "trips-narrow",
                "Trips [narrow]",
                "column",
                390,
                844,
                narrowHeader("trips-header"),
                content("trips-narrow", "narrow", "Share ($sheet) [narrow]"),
                sizing = "fix auto",
                says = says("Trips [narrow]"),
            )
        fun detail(width: String, size: Int): SampleLayer =
            board(
                "trip-detail-$width",
                "Trip - Detail [$width]",
                "column",
                size,
                844,
                narrowHeader("detail-$width-header"),
                sizing = "fix fix",
                says = says("Trip - Detail [$width]"),
            )
        fun share(kind: String, width: String, size: Int): SampleLayer =
            board(
                "share-$kind-$width",
                "Share ($kind) [$width]",
                "column",
                size,
                500,
                copy(
                    "share-$width-header",
                    "header",
                    header,
                    texts = mapOf("label" to "Close"),
                    links = mapOf("back" to ""),
                    says = ofHeader,
                ),
                SampleLayer(
                    "share-$width-form",
                    "form",
                    "path",
                    """"width": 300, "height": 300""",
                ),
                sizing = "fix auto",
                more =
                    """"appliedTokens": {"width": "size.${if (isPanel) "panel" else "art.page"}"}"""
                        .takeIf { width == "wide" }
                        .orEmpty(),
                says = says("Share ($kind) [$width]"),
            )
        return listOf(
            wide,
            narrow,
            detail("wide", 1440),
            detail("narrow", 390),
            share(dialog, "wide", 560),
            share(sheet, "narrow", 390),
        )
    }

    // endregion

    private fun file(name: String, layers: List<SampleLayer>, components: List<String>): String {
        val root = "00000000-0000-0000-0000-000000000000"
        val shapes: String = layers.joinToString { "\"${it.id}\"" }
        return """{"name": "$name", "data": {"components": {${components.joinToString()}},
            "pagesIndex": {"page": {"objects": {"$root": {"shapes": [$shapes]},
            ${layers.flatMap(SampleLayer::objects).joinToString()}}}}}}"""
    }
}
