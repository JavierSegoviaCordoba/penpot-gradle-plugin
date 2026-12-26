package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

internal fun PenpotScreenWriter.copyCode(
    node: JsonObject,
    copy: JsonObject,
    parent: ScreenParent,
    indent: Int,
): String {
    val pad: String = "    ".repeat(indent)
    val component: String = copy.string("component").orEmpty()
    val marks: Set<String> = marks(node)
    when {
        StatusBarMark in marks -> {
            imports += "androidx.compose.foundation.layout.Spacer"
            imports += "androidx.compose.foundation.layout.WindowInsets"
            imports += "androidx.compose.foundation.layout.statusBars"
            imports += "androidx.compose.foundation.layout.windowInsetsTopHeight"
            return "${pad}Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.statusBars))\n"
        }
        BarInsetMark in marks -> {
            val top: Boolean =
                insets[node]
                    ?: run {
                        // The content has the space of the bar as its padding instead
                        boardProblem(
                            PenpotScreenRule.Marks,
                            "`${node.string("name")}` is a bar inset away from the start and the end of the content of a screen with bars pinned over it: put it first or last in the content, under or over its bars",
                        )
                        return ""
                    }
            imports += "androidx.compose.foundation.layout.Spacer"
            imports += "androidx.compose.foundation.layout.height"
            val padding: String = if (top) "Top" else "Bottom"
            return "${pad}Spacer(modifier = Modifier.height(bars.calculate${padding}Padding()))\n"
        }
        NavigationBarMark in marks -> {
            imports += "androidx.compose.foundation.layout.Spacer"
            imports += "androidx.compose.foundation.layout.WindowInsets"
            imports += "androidx.compose.foundation.layout.navigationBars"
            imports += "androidx.compose.foundation.layout.windowInsetsBottomHeight"
            return "${pad}Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))\n"
        }
    }
    val icons: ScreenItemIcons? = itemIcons
    if (icons != null && copy.string("group") == IconsGroup) {
        return itemIcon(node, icons, parent, indent)
    }
    when (copy.string("group")) {
        IconsGroup -> return icon(node, copy, parent, indent)
        ImagesGroup ->
            if (PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks).custom == null) {
                return image(node, parent, indent)
            }
    }
    val modifiers: List<String> =
        margins(node) + size(node, parent) + listOfNotNull(clickSpaces[node])
    val modifier: String? =
        if (modifiers.isEmpty()) null else "Modifier${chain(modifiers, indent + 1)}"
    if (copy.string("group") == ImagesGroup) {
        PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks).errors.forEach {
            problem(PenpotScreenRule.Marks, "`${node.string("name")}`: $it")
        }
        return handWritten(node, component, modifier, indent)
    }
    if (component in generator.handWritten) return handWritten(node, component, modifier, indent)
    if (isBoardUnfinished && PenpotMarks.UnderConstruction in marks) {
        return pad + noticeCall(node, modifier, indent) + "\n"
    }
    return pad + call(node, listOf(placedName(node)), modifier, emptyList(), indent) + "\n"
}

/**
 * The call of the notice of a board under construction, whose texts are the ones of its main, and
 * not parameters of the screen, as it leaves with the mark.
 */
internal fun PenpotScreenWriter.noticeCall(
    node: JsonObject,
    modifier: String?,
    indent: Int,
): String {
    drawsNotice = true
    literal++
    val code: String = call(node, listOf(placedName(node)), modifier, emptyList(), indent)
    literal--
    drawsNotice = false
    if (NoSample in code) {
        val component: String? = node.child("copy")?.string("component")
        problem(
            PenpotScreenRule.Marks,
            "`$component`, the notice of the screens under construction, has a layer whose content the design doesn't give, as a component written by hand: remove it",
        )
    }
    return code
}

/**
 * The click of a button of the notice, a callback of the screen named after the screen that it goes
 * to, as `onProfileClick`, or `onBackClick`, or null if [node] goes nowhere.
 */
internal fun PenpotScreenWriter.destinationClick(
    node: JsonObject,
    parameter: PenpotComponentParameter,
): String? {
    val link: JsonObject = node.objects("interactions").firstOrNull() ?: return null
    val destination: String? = link.string("screen")
    val name: String = destination?.let { PenpotOverlayKind.of(it)?.first ?: it } ?: "Back"
    val goes: String = if (destination == null) "goes back" else "goes to `$name`"
    val leaf =
        ScreenLeaf(
            path = listOf("under construction", name),
            local = parameter.name,
            type = parameter.type,
            sample = "{}",
            imports = parameter.imports,
            doc = "`${parameter.name}` of the button of the notice that $goes.",
        )
    variantClicks += leaf.key
    link(node, leaf)?.let { variantLinks[leaf.key] = it }
    // It is a callback of the screen, unlike the rest of the notice
    val outer: Int = literal
    literal = 0
    return placeholder(leaf).also { literal = outer }
}

/**
 * Keeps what the clicks of a copy do, whose callbacks are parameters of the screen: the fixed texts
 * and the icons of what is clicked, by its parameter, and its link. The texts that are data say
 * what is clicked, and not what the click does.
 */
internal fun PenpotScreenWriter.clickActions(
    node: JsonObject,
    api: PenpotComponentApi,
    path: List<String>,
    isClickedWhole: Boolean,
) {
    val (ofScreen, ofDesign) = drawnParameters.partition { it.second.startsWith(LeafMark) }
    val layers: Map<String, JsonObject> = clickedLayers(node, api)
    val clicks: List<String> =
        ofScreen.map { it.first.name }.filter { it in RootClicks || it in layers } +
            listOf(ClickCallback).filter { isClickedWhole }
    if (clicks.isEmpty()) return
    val around: List<JsonObject> = layersDownTo(node).takeWhile { it.child("copy") == null }
    for (click: String in clicks) {
        // A click on a layer does what that layer says, and one on the copy what the rest
        val clicked: List<Pair<PenpotComponentParameter, String>> =
            ofDesign.filter { (parameter, code) ->
                val name: String = parameter.layer.orEmpty()
                fun JsonObject.has(): Boolean =
                    string("name") == name || findLayer(this, name) != null
                code != "null" && (layers[click]?.has() ?: layers.values.none { it.has() })
            }
        val texts: List<PenpotComponentParameter> =
            clicked.map { it.first }.filter { it.content == PenpotComponentParameter.Content.Text }
        variantActions.getOrPut((path + click).joinToString("/"), ::mutableListOf) +=
            ScreenClickAction(
                layers = around.map { it.string("name").orEmpty() } + path.first(),
                texts =
                    texts.associate { parameter ->
                        val layer: String = parameter.layer.orEmpty()
                        val text: JsonObject? =
                            findLayer(node, layer)?.takeIf { "text" in it } ?: main(api, layer)
                        val form: PenpotStringForm? = generator.stringRules?.rule(text)?.form
                        parameter.name to (form?.other ?: text?.string("text").orEmpty())
                    },
                icons =
                    clicked
                        .filter {
                            it.first.content == PenpotComponentParameter.Content.Icon
                        }
                        .associate { (parameter, code) -> parameter.name to code },
                link =
                    (layers[click]?.let { clicks(it) } ?: clicks(node, layers.values))
                        .firstOrNull()
                        ?.let { (_, interaction) ->
                            val screen: String? = interaction.string("screen")
                            PenpotClickLink(
                                screen?.let(PenpotOverlayKind::screen),
                                text = null,
                            )
                        },
            )
    }
}

/**
 * Reports a board whose texts and data are more than a function can take: its code would compile,
 * and fail when the screen opens.
 */
internal fun PenpotScreenWriter.checkParameters() {
    // Besides the parameters, `modifier` and the ones that Compose adds: the composer, and
    // the bits that say which parameters changed or have a default
    val count: Int = leaves.size + 1
    val slots: Int = count + 1 + (count + 9) / 10 + (count + 30) / 31
    if (slots <= ScreenMaxSlots) return
    problem(
        PenpotScreenRule.Unsupported,
        "it has ${leaves.size} texts, data and clicks of its own, and a screen can have $MaxParameters: name the board around the ones that repeat with `[]`, as `rows[]`, so they are the items of one list, or make components of its parts",
    )
}

/**
 * Reports the copies of the board with the same name whose clicks do different things: they would
 * call one callback of the screen, which can't tell which one is clicked.
 */
internal fun PenpotScreenWriter.sharedClicks() {
    for ((key: String, actions: List<ScreenClickAction>) in variantActions) {
        val path: List<String> = key.split("/")
        val name: String = path.first()
        fun differ(values: (ScreenClickAction) -> Map<String, String>): Boolean =
            actions
                .flatMap { values(it).entries }
                .groupBy({ it.key }, { it.value })
                .any { (_, all) -> all.distinct().size > 1 }
        val isShared: Boolean =
            differ { it.texts } ||
                differ { it.icons } ||
                actions.mapNotNull { it.link }.distinctBy { it.screen }.size > 1
        if (!isShared) continue
        val names: List<String> = namesApart(name, actions)
        boardProblem(
            PenpotScreenRule.Names,
            "the clicks of the copies named `$name` do different things, and they are one callback of the screen, `${path.drop(1).joinToString(" › ")}`: ${actions.joinToString("; ")}. Name each copy apart" +
                if (names.isEmpty()) "" else ", as ${names.joinToString { "`$it`" }}",
        )
    }
}

/**
 * A name for each of the copies named [name], whose clicks are [actions], with the names of the
 * layers around it, as `trips head` and `notes head`, or with its text, as `save primary`, or
 * nothing if they don't tell them apart.
 */
internal fun PenpotScreenWriter.namesApart(
    name: String,
    actions: List<ScreenClickAction>,
): List<String> {
    val paths: List<List<String>> = actions.map { it.layers }
    val depth: Int = paths.minOf { it.size } - 1
    for (level: Int in 1..depth) {
        val around: List<String> = paths.map { it[it.lastIndex - level] }
        if (around.distinct().size == paths.size) return around.map { "$it $name" }
    }
    val texts: List<String> = actions.mapNotNull { it.texts.values.firstOrNull() }
    return if (texts.distinct().size < actions.size) emptyList()
    else texts.map { "${it.lowercase()} $name" }
}

/**
 * The name of a copy for its parameters: its layer name, or the name of its component without the
 * group, as `list-row`, while the layer keeps the one of the component.
 */
internal fun PenpotScreenWriter.copyName(node: JsonObject): String {
    val component: String = node.child("copy")?.string("component").orEmpty()
    val name: String = node.string("name").orEmpty().trim()
    return if (name.isEmpty() || name == component.trim()) component.screenShortName() else name
}

/**
 * A copy of a component written by hand: a parameter of the screen that draws it, as
 * `routeMap: @Composable () -> Unit`, which the design can't give a sample of.
 */
internal fun PenpotScreenWriter.handWritten(
    node: JsonObject,
    component: String,
    modifier: String?,
    indent: Int,
): String {
    val pad: String = "    ".repeat(indent)
    return "$pad${handWrittenCall(node, component, modifier)}\n"
}

/** The call of a copy written by hand, as `routeMap()`: see [handWritten]. */
internal fun PenpotScreenWriter.handWrittenCall(
    node: JsonObject,
    component: String,
    modifier: String?,
    path: List<String> = emptyList(),
): String {
    if (node.child("copy")?.string("group") == ImagesGroup) {
        return customImageCall(node, component, modifier, path)
    }
    val name: String = node.string("name").orEmpty()
    lacks += "$label: `$name`, a copy of `$component`, ${PenpotGeneratedScreens.HandWritten}"
    val content: String =
        placeholder(
            ScreenLeaf(
                path = path,
                local = name,
                type = "@Composable () -> Unit",
                sample = null,
                doc = "the content of `$name`, a copy of `$component`, which is written by hand.",
            )
        )
    if (modifier == null) return "$content()"
    imports += "androidx.compose.foundation.layout.Box"
    return "Box(modifier = $modifier) { $content() }"
}

/**
 * The call of a copy of an image with a mark of the project in its name, as `qr @qr-code`: its
 * picture is data, so it is a parameter of the screen that draws it. Its sample is the picture of
 * the design, so the samples and the previews of the screen show it.
 */
internal fun PenpotScreenWriter.customImageCall(
    node: JsonObject,
    component: String,
    modifier: String?,
    path: List<String>,
): String {
    val name: String = node.string("name").orEmpty()
    val painter: String = drawing(node, "`$name`") ?: return ""
    generator.sampleImports += "androidx.compose.foundation.Image"
    val content: String =
        placeholder(
            ScreenLeaf(
                path = path,
                local = name,
                type = "@Composable () -> Unit",
                sample = "{ Image(painter = $painter, contentDescription = null) }",
                doc = "the picture of `$name`, instead of the one of `$component`.",
            )
        )
    if (modifier == null) return "$content()"
    imports += "androidx.compose.foundation.layout.Box"
    return "Box(modifier = $modifier, propagateMinConstraints = true) { $content() }"
}

/** The icons of the component whose item of a list is drawing, by layer. */
internal class ScreenItemIcons(
    val api: PenpotComponentApi,
    val values: Map<String, Map<String, String?>>,
    /** The item that is drawing, which is the layer `""` if it is an icon itself. */
    val item: JsonObject,
)
