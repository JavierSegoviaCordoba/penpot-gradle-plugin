package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The click of an item in the sample of its list: [linkCall], once the routes are known. */
internal fun PenpotScreenWriter.itemClick(
    node: JsonObject,
    leaf: ScreenLeaf,
    others: Collection<JsonObject> = emptyList(),
    isChoice: Boolean = false,
    isTab: Boolean = false,
): ScreenLeaf {
    val link: PenpotClickLink? = link(node, leaf, others)
    val click: ScreenClickInfo = lastClick
    // A click of a screen under construction that its code doesn't have has no answer
    val isExempt: Boolean = kept?.let { node !in it } == true
    // A radio, a checkbox or a switch only changes the screen where it is
    val isAnswered: Boolean = isChoice && link == null && !click.marked
    if (!isExempt && !isAnswered) {
        variantItems +=
            PenpotItemClick(
                layers = leaf.layers,
                text = text(node),
                hasLink = link != null,
                marked = click.marked,
                marker = click.marker,
                isTab = isTab,
            )
    }
    link ?: return leaf
    itemLinks += link
    return leaf.withSample(itemMark(link.screen))
}

internal fun PenpotScreenWriter.itemMark(screen: String?): String =
    "\u0003${screen.orEmpty()}\u0003"

/** The links of the items of a list in the sample, which are the ones of its first board. */
internal fun PenpotScreenWriter.sampleItemLinks(key: String): List<PenpotClickLink> =
    itemLinksByWidth[key]?.values?.first().orEmpty()

/** Where the clicks of the items of a list go in the design, as "`Home` goes to `Start`". */
internal fun PenpotScreenWriter.describeItems(key: String): String? {
    val links: List<PenpotClickLink> = sampleItemLinks(itemsOf[key] ?: return null)
    if (links.isEmpty()) return null
    return "draws an item, which has its own click. In the design, " +
        links.distinct().joinToString(", ", postfix = ".") { link ->
            val item: String = link.text?.let { "`$it`" } ?: "the one without a text"
            "$item goes ${link.screen?.let { "to `$it`" } ?: "back"}"
        }
}

/**
 * The click interactions of a copy that are its `onClick`: the ones of the copy and of its layers,
 * out of the copies inside it that are not icons or images, which are other calls, and out of its
 * [others] clicked, as `back`, which have a callback of their own.
 */
internal fun PenpotScreenWriter.clicks(
    node: JsonObject,
    others: Collection<JsonObject> = emptyList(),
): List<Pair<JsonObject, JsonObject>> {
    val found: MutableList<Pair<JsonObject, JsonObject>> = mutableListOf()
    fun visit(layer: JsonObject, isRoot: Boolean) {
        if (others.any { it === layer }) return
        val copy: JsonObject? = layer.child("copy")
        if (!isRoot && copy != null && copy.string("group") !in setOf(IconsGroup, ImagesGroup))
            return
        layer
            .objects("interactions")
            .filter { it.string("event") == null }
            .forEach { found += layer to it }
        layer.objects("children").forEach { visit(it, isRoot = false) }
    }
    visit(node, isRoot = true)
    return found
}

/** The parameters of a component, with the ones that only some of its variants have. */
internal fun PenpotScreenWriter.allParameters(
    api: PenpotComponentApi
): List<PenpotComponentParameter> =
    api.parameters +
        api.sealed.values.flatMap { sealed ->
            sealed.values.values.flatMap(PenpotComponentSealedValue::parameters)
        }

/**
 * The layers of a copy that its component calls a callback of their own for, by callback, as `back`
 * for `onBackClick`, also the ones that only its variant has.
 */
internal fun PenpotScreenWriter.clickedLayers(
    node: JsonObject,
    api: PenpotComponentApi,
): Map<String, JsonObject> {
    return allParameters(api)
        .mapNotNull { parameter ->
            val layer: String? = (parameter.content as? PenpotParameterContent.LayerClick)?.clicked
            layer?.let { findLayer(node, it) }?.let { parameter.name to it }
        }
        .toMap()
}

/**
 * The click of the copy in a slot, [slot], that a component [node] doesn't call, as the one of a
 * button of a row that its component draws without a click: a link in the screen is a click of the
 * screen, which draws what is in the slot.
 */
internal fun PenpotScreenWriter.ownClickOf(
    slot: JsonObject,
    node: JsonObject,
    api: PenpotComponentApi,
): Set<String> {
    val isOfComponent: Boolean = clickedLayers(node, api).values.any { it === slot }
    return if (isOfComponent || clicks(slot).isEmpty()) emptySet() else setOf(ClickCallback)
}

/**
 * The link of a click, the `onClick` of the copy [node] or the one of a layer of it: the one of the
 * prototype of the design, or else the one of a `@navigate` in the name of a layer, or else the one
 * of the annotation of its main.
 */
internal fun PenpotScreenWriter.link(
    node: JsonObject,
    leaf: ScreenLeaf,
    others: Collection<JsonObject> = emptyList(),
): PenpotClickLink? {
    val clicks: List<Pair<JsonObject, JsonObject>> = clicks(node, others)
    clicks.forEach { consumed += it.first }
    record(node, leaf, clicks)
    val links: Map<ScreenLinkOrigin, List<PenpotClickLink>> =
        clicks
            .filter { (_, interaction) ->
                PenpotScreenLinks.ProblemKey !in interaction &&
                    interaction.string("action") !in PenpotScreenLinks.Markers
            }
            .groupBy({ ScreenLinkOrigin.of(it.second) }) { (_, interaction) ->
                when (interaction.string("action")) {
                    // An overlay opens over the screen, as a dialog, a sheet or a drawer
                    "navigate",
                    "open-overlay",
                    "toggle-overlay" ->
                        PenpotClickLink(
                            PenpotOverlayKind.screen(interaction.string("screen").orEmpty()),
                            text(node),
                        )
                    // An overlay closes as the screens go back, to the one under it
                    "back",
                    "close-overlay" -> PenpotClickLink(null, text(node))
                    else -> {
                        problem(
                            PenpotScreenRule.Links,
                            "`${leaf.layers.joinToString(" › ")}` has a `${interaction.string("action")}` interaction: only `navigate to`, `previous screen`, `open overlay` and `close overlay` are links of the screens",
                        )
                        return null
                    }
                }
            }
            .mapValues { (_, links) -> links.distinctBy { it.screen } }
    val used: List<PenpotClickLink> =
        ScreenLinkOrigin.entries.firstNotNullOfOrNull(links::get).orEmpty()
    if (used.size > 1) {
        problem(
            PenpotScreenRule.Links,
            "`${leaf.layers.joinToString(" › ")}` links to ${used.joinToString(" and ")}: leave one",
        )
        return null
    }
    val link: PenpotClickLink = used.firstOrNull() ?: return null
    val other: PenpotClickLink? =
        links[ScreenLinkOrigin.Name].orEmpty().firstOrNull {
            ScreenLinkOrigin.Prototype in links && it.screen != link.screen
        }
    if (other != null) {
        generator.mismatches +=
            PenpotScreenViolation(
                label,
                PenpotScreenRule.Links,
                "`${leaf.layers.joinToString(" › ")}` links to $link in the prototype and to $other with `${PenpotMarks.said(PenpotMarks.Navigate)}`, and the code goes to the first one: leave one",
                layer = leaf.layers,
            )
    }
    return link
}

/**
 * What a click on [node] is, from its marks, to report it: [marked] if it has any mark or link,
 * even a wrong one, and the one [marker] that says what it is instead of a link. The clicks of a
 * screen under construction that its code doesn't have are marked.
 */
internal fun PenpotScreenWriter.record(
    node: JsonObject,
    leaf: ScreenLeaf,
    clicks: List<Pair<JsonObject, JsonObject>>,
) {
    val markers: List<PenpotClickMark> =
        clicks
            .map { it.second }
            .filter {
                PenpotScreenLinks.ProblemKey !in it &&
                    it.string("action") in PenpotScreenLinks.Markers
            }
            .mapNotNull(PenpotClickMark::of)
            .distinct()
    if (markers.size > 1) {
        problem(
            PenpotScreenRule.Navigation,
            "`${leaf.layers.joinToString(" › ")}` has ${markers.joinToString(" and ")}: leave one",
        )
    }
    val isExempt: Boolean = kept?.let { node !in it } == true
    val info =
        ScreenClickInfo(
            isExempt || clicks.isNotEmpty(),
            markers.firstOrNull().takeIf { !isExempt },
        )
    lastClick = info
    if (
        literal == 0 && info.marked && (leaf.key !in variantMarks || variantMarks[leaf.key] == null)
    ) {
        variantMarks[leaf.key] = info.marker
    }
}
