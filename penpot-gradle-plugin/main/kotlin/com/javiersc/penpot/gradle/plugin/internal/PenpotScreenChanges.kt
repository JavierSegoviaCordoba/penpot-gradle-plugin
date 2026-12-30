package com.javiersc.penpot.gradle.plugin.internal

import java.time.Month
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun PenpotScreenWriter.problem(
    rule: PenpotScreenRule,
    message: String,
    cause: String? = null,
) {
    problems += PenpotScreenViolation(label, rule, message, layerNames.toList(), cause)
}

/**
 * A problem of what the layers of a board do together, as the button that Enter clicks: they are
 * drawn, as none of them is wrong by itself.
 */
internal fun PenpotScreenWriter.boardProblem(rule: PenpotScreenRule, message: String) {
    boxed += problems.size
    problem(rule, message)
}

/** What [draw] draws of the layer [name]. */
internal inline fun <T> PenpotScreenWriter.inLayer(name: String, draw: () -> T): T {
    layerNames += name
    return draw().also { layerNames.removeAt(layerNames.lastIndex) }
}

/**
 * Finds the problems of [layer], which has no place in its board: its size there isn't one of them,
 * as it is of the place that it lacks.
 */
internal fun PenpotScreenWriter.checkUnplaced(layer: JsonObject) {
    if (layer.child("copy") != null && BarInsetMark in marks(layer)) return
    val fill = JsonPrimitive("fill")
    val placed: Map<String, JsonElement> =
        layer.filterKeys { it !in generator.PlaceKeys } +
            mapOf("layoutItemHSizing" to fill, "layoutItemVSizing" to fill)
    child(JsonObject(placed), ScreenParent.Box, indent = 0)
}

/** What a [layer] of a copy changes, the [groups] of its style, of the one of its component. */
internal fun PenpotScreenWriter.changes(layer: JsonObject, groups: List<String>): String {
    fun size(shape: JsonObject): String =
        listOf("width", "height").joinToString(" × ") {
            (shape.double(it) ?: 0.0).format()
        }
    val main: JsonObject? = layer.child(PenpotScreensExtractor.MainSizeKey)
    val styles: List<String> = groups.filter {
        it != PenpotComponents.SizeGroup || main == null
    }
    return listOfNotNull(
            main?.let { "is ${size(layer)}, and not ${size(it)}," },
            styles
                .joinToString { PenpotLayerStyles.GroupNames[it] ?: "`$it`" }
                .takeIf(String::isNotEmpty)
                ?.let { "changes the $it" },
        )
        .joinToString(" and ") + if (styles.isEmpty()) " as in" else " of"
}

/**
 * Reports once in the [board] each component whose copies don't have its last changes, which the
 * code has.
 */
internal fun PenpotScreenWriter.outdated(board: JsonObject) {
    fun isOutdated(layer: JsonObject): Boolean =
        layer.flag(PenpotScreensExtractor.OutdatedKey) == true ||
            layer.objects("children").any(::isOutdated)
    fun components(layer: JsonObject): List<String> {
        val component: String? = layer.child("copy")?.string("component")
        return if (component == null) layer.objects("children").flatMap(::components)
        else listOfNotNull(component.takeIf { isOutdated(layer) })
    }
    components(board).distinct().sorted().forEach { component ->
        generator.mismatches +=
            PenpotScreenViolation(
                label,
                PenpotScreenRule.Copies,
                "the copies of `$component` don't have its last changes: update the library in the Penpot file of the screen",
            )
    }
}

/**
 * If the screen passes the style [group] of a [copy] of [own] to its composable, as its padding: a
 * copy in a board, and an item of a list or a slot of the [component] of [node], which the screen
 * draws, unless that slot gives it.
 */
internal fun PenpotScreenWriter.isParameter(
    copy: JsonObject,
    own: String?,
    node: JsonObject,
    component: String?,
    group: String,
): Boolean {
    val (style: PenpotLayerStyle, parameter: String) =
        generator.RootParameters.entries.firstOrNull { it.key.group == group } ?: return false
    val main: JsonObject? = generator.mains[own].orEmpty().firstOrNull()
    if (PenpotLayerStyles.changes(copy, main)[style] != true) return false
    val takes: Boolean =
        generator.apis[own]?.parameters.orEmpty().any {
            it.name == parameter && it.hasDefault
        }
    if (!takes) return false
    if (component == null) return true
    return generator.apis[component]?.let(::allParameters).orEmpty().any {
        when (val content: PenpotParameterContent = it.content) {
            is PenpotParameterContent.ListItems,
            is PenpotParameterContent.ListItem -> it.layer == node.string("name")
            is PenpotParameterContent.Slot ->
                it.layer == copy.string("name") && parameter !in content.takes
            else -> false
        }
    }
}

/**
 * Reports the styles of the layers of the copies inside [node], one of [component], that aren't the
 * ones of the component: the code of the screen doesn't have them.
 */
internal fun PenpotScreenWriter.overridden(node: JsonObject, component: String? = null) {
    // The component takes the widths of these items, as the cells of a row of a table
    val hasSizedItems: Boolean =
        generator.apis[component]?.parameters.orEmpty().any {
            it.content is PenpotParameterContent.ItemModifier && it.layer == node.string("name")
        } && PenpotItemSizes.Fixed !in PenpotItemSizes.widths(node)
    // The colors of a month are the ones of its date
    fun isMonth(component: String?): Boolean =
        generator.apis[component]?.calendar?.view == PenpotCalendarView.Month
    val isMonth: Boolean = isMonth(component)
    fun isColorOfMonth(layer: JsonObject, group: String): Boolean {
        val style: PenpotLayerStyle =
            PenpotLayerStyle.entries.firstOrNull { it.group == group } ?: return false
        // The card of a month inside another component, as the one of a date picker
        val card: String? = layer.child("copy")?.string("component")?.takeIf(::isMonth)
        val main: JsonObject? =
            if (card != null) generator.mains[card].orEmpty().firstOrNull()
            else
                generator.apis[component]?.let {
                    mainLayer(it, layer.string("name").orEmpty().trim())
                }
        return (isMonth || card != null) && PenpotLayerStyles.followsMonth(layer, main, style)
    }
    // The component takes the styles that a copy changes with a token
    fun isStyleParameter(layer: JsonObject, group: String): Boolean {
        val api: PenpotComponentApi = generator.apis[component] ?: return false
        val name: String = layer.string("name").orEmpty().trim()
        val changes: Map<PenpotLayerStyle, Boolean> =
            PenpotLayerStyles.changes(layer, mainLayer(api, name), isMonth).filterKeys {
                it.group == group
            }
        return changes.isNotEmpty() &&
            changes.all { (style, hasToken) ->
                hasToken && api.parameters.any { it.layer == name && it.layerStyle == style }
            }
    }
    for (child: JsonObject in node.objects("children")) {
        if (child.flag("hidden") == true) continue
        val own: String? = child.child("copy")?.string("component")
        // A copy inside another one has the styles that its component gives it
        val owner: String? = component ?: own
        inLayer(child.string("name").orEmpty()) {
            val changed: List<String> =
                child.strings(PenpotScreensExtractor.ChangedKey).filterNot { group ->
                    isParameter(child, own, node, component, group) ||
                        isColorOfMonth(child, group) ||
                        isStyleParameter(child, group) ||
                        (hasSizedItems &&
                            group == PenpotComponents.SizeGroup &&
                            child.string("layoutItemVSizing") != "fix")
                }
            // A value without a token is one that no code can have
            val main: JsonObject? =
                generator.mains[owner].orEmpty().firstNotNullOfOrNull {
                    if (own != null) it
                    else PenpotLayerStyles.find(it, child.string("name").orEmpty().trim())
                }
            val raw: Map<String, List<String>> =
                PenpotLayerStyles.changes(child, main)
                    .filter { (style, hasToken) -> !hasToken && style.group in changed }
                    .keys
                    .mapNotNull { style ->
                        PenpotLayerStyles.withoutToken(child, style, generator.hints)?.let {
                            style.group to it
                        }
                    }
                    .groupBy({ it.first }, { it.second })
            raw.values.flatten().forEach { value ->
                generator.mismatches +=
                    PenpotScreenViolation(
                        label,
                        PenpotScreenRule.Tokens,
                        "`${layerNames.joinToString(" › ")}` changes `$owner`, and $value, or reset it",
                        layerNames.toList(),
                    )
            }
            val others: List<String> = changed - raw.keys
            val giver: String? =
                child
                    .strings(PenpotItemStyles.GivenByKey)
                    .takeIf(List<String>::isNotEmpty)
                    ?.joinToString("` or of `")
            if (others.isNotEmpty() && giver != null) {
                val message: String =
                    "the main of `$giver` gives an item of its list another style: `${layerNames.drop(1).joinToString(" › ")}` ${changes(child, others)} `$owner`. Reset it in that main, or use there a component, or a variant, with that style"
                if (generator.itemMismatches.add(message)) {
                    generator.mismatches +=
                        PenpotScreenViolation(
                            label,
                            PenpotScreenRule.Overrides,
                            message,
                            layerNames.toList(),
                            cause = owner.takeIf { it in generator.failed },
                        )
                }
            } else if (others.isNotEmpty()) {
                generator.mismatches +=
                    PenpotScreenViolation(
                        label,
                        PenpotScreenRule.Overrides,
                        "`${layerNames.joinToString(" › ")}` ${changes(child, others)} `$owner`: reset it, or add a variant to the component",
                        layerNames.toList(),
                        // One that isn't generated takes nothing of its copies
                        cause = owner.takeIf { it in generator.failed },
                    )
            }
            if (own != null) {
                shown(child, own)
                cut(child, own)
                sameNames(child, own)
            }
            // The screen paints its icons, and the ones of its lists, with their colors
            val isPaintedIcon: Boolean =
                child.child("copy")?.string("group") == PenpotComponents.DefaultIconsGroup &&
                    (component == null || node.string("name").orEmpty().endsWith("[]")) &&
                    PenpotScreenDrawings.colors(child).singleOrNull() != null
            if (!isPaintedIcon) overridden(child, own ?: component)
        }
    }
}

/**
 * Reports the layers with one name that a [copy] of [component] changes in other ways, as the width
 * of only one of two `line`: they are one parameter of the component.
 */
internal fun PenpotScreenWriter.sameNames(copy: JsonObject, component: String) {
    val api: PenpotComponentApi = generator.apis[component] ?: return
    fun layers(node: JsonObject): List<JsonObject> =
        node
            .objects("children")
            .filter { it.child("copy") == null }
            .flatMap {
                if (it.flag("hidden") == true) emptyList() else listOf(it) + layers(it)
            }
    val repeated: Map<String, List<JsonObject>> =
        layers(copy).groupBy { it.string("name").orEmpty().trim() }.filterValues { it.size > 1 }
    for (parameter: PenpotComponentParameter in api.parameters) {
        val style: PenpotLayerStyle = parameter.layerStyle ?: continue
        val name: String = parameter.layer?.trim() ?: continue
        val same: List<JsonObject> = repeated[name] ?: continue
        // The ones of the component can differ: only what the copy changes counts
        val values: List<String?> = same.map { layer ->
            layerStyle(layer, api, style).takeIf {
                style.group in layer.strings(PenpotScreensExtractor.ChangedKey)
            }
        }
        if (values.distinct().size == 1) continue
        generator.mismatches +=
            PenpotScreenViolation(
                label,
                PenpotScreenRule.Names,
                PenpotLayerStyles.differ(component, name, style),
                layerNames.toList(),
            )
    }
}

/**
 * Reports the layers that a [copy] of [component] shows, its variant hides and the composable
 * doesn't take, as the detail of a row whose variant is the one without it: the code doesn't draw
 * them.
 */
internal fun PenpotScreenWriter.shown(copy: JsonObject, component: String) {
    fun JsonObject.layer(name: String): JsonObject? =
        objects("children").firstOrNull { it.string("name") == name }
    val api: PenpotComponentApi = generator.apis[component] ?: return
    val properties: JsonObject = copy.child("copy")?.child("properties").orEmptyObject()
    val variants: List<JsonObject> = generator.mains[component].orEmpty()
    val main: JsonObject =
        variants.firstOrNull {
            it.child("copy")?.child("properties").orEmpty() == properties
        } ?: return
    val layers: Set<String> =
        api.sealed
            .flatMap { (property, sealed) ->
                sealed.values[properties.string(property)]?.parameters.orEmpty()
            }
            .plus(api.parameters)
            .mapNotNull { it.layer?.substringAfterLast(LayerPathSeparator) }
            .toSet()
    fun visit(layer: JsonObject, designed: JsonObject, path: List<String>) {
        // The copies of a list have the items that they need
        if (layer.string("name").orEmpty().trim().endsWith("[]")) return
        for (child: JsonObject in layer.objects("children")) {
            if (child.flag("hidden") == true) continue
            val name: String = child.string("name").orEmpty()
            val own: JsonObject = designed.layer(name) ?: continue
            val names: List<String> = path + name
            if (own.flag("hidden") != true) {
                if (child.child("copy") == null) visit(child, own, names)
                continue
            }
            if (name.substringBefore(" @").trim() in layers) continue
            val variant: String? =
                variants
                    .firstOrNull { variant ->
                        names
                            .fold<String, JsonObject?>(variant) { at, it -> at?.layer(it) }
                            ?.let { it.flag("hidden") != true } == true
                    }
                    ?.child("copy")
                    ?.child("properties")
                    ?.let { other ->
                        other.keys
                            .filter { other[it] != properties[it] }
                            .joinToString { "$it=${other.string(it)}" }
                    }
            generator.mismatches +=
                PenpotScreenViolation(
                    label,
                    PenpotScreenRule.Overrides,
                    "`${(layerNames + names).joinToString(" › ")}` is hidden in its variant of `$component`, so the code doesn't draw it: " +
                        if (variant == null) "hide it, or add a variant with it"
                        else "use the variant `$variant`, which has it",
                    layerNames + names,
                )
        }
    }
    visit(copy, main, emptyList())
}

/**
 * Reports the texts that a [copy] of [component] draws on more lines than the most that the
 * component, or the copy, says with `@lines`: the code cuts them with an ellipsis.
 */
internal fun PenpotScreenWriter.cut(copy: JsonObject, component: String) {
    fun List<PenpotLines>.of(layer: String): Int? =
        (firstOrNull { it.layer == layer } ?: firstOrNull { it.layer == null })?.count
    val ofCopy: List<PenpotLines> = PenpotMarks.ofCopy(copy.strings("marks")).maxLines
    val api: PenpotComponentApi = generator.apis[component] ?: return
    val properties: JsonObject = copy.child("copy")?.child("properties").orEmptyObject()
    val ofVariant: Map<String, Int> =
        api.lines[properties.keys.associateWith { properties.string(it).orEmpty() }].orEmpty()
    fun visit(layer: JsonObject, path: List<String>) {
        for (child: JsonObject in layer.objects("children")) {
            if (child.flag("hidden") == true || child.child("copy") != null) continue
            val name: String = child.string("name").orEmpty().trim()
            val names: List<String> = path + name
            visit(child, names)
            val lines: Int = child.double(PenpotTextLines.Key)?.toInt() ?: continue
            val most: Int =
                ofCopy.of(name)
                    ?: PenpotMarks.ofText(child.strings("marks")).maxLines.of(name)
                    ?: ofVariant[name]
                    ?: api.marks.maxLines.of(name)
                    ?: continue
            if (lines <= most) continue
            generator.mismatches +=
                PenpotScreenViolation(
                    label,
                    PenpotScreenRule.Overrides,
                    "`${(layerNames + names).joinToString(" › ")}` is drawn on $lines lines, and it has $most at most in `$component`, so the code cuts it: write less, or give more lines to that text of the copy, as `${PenpotMarks.said(PenpotMarks.Lines, "$lines")}`",
                    layerNames + names,
                )
        }
    }
    visit(copy, emptyList())
}
