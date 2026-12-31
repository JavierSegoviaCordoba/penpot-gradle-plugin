package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** What a click on the copy, or on a layer of it, does. */
internal fun PenpotScreenWriter.callbackArgument(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    where: String,
): String? {
    // The variant of the copy has no `click`: nothing is called, and it needs
    // no destination, and with a link it is a fault, as the click would do nothing
    if (parameter.name in RootClicks && isUnclicked(api, copy)) {
        if (hasLink(node)) {
            problem(
                PenpotScreenRule.Navigation,
                "$where has a link, but its variant of `${api.penpotName}` isn't clicked, as it has no `click`: remove the link, or add it to that variant of the component",
            )
        }
        return undrawnArgument(parameter)?.code
    }
    val clickedLayers: Map<String, JsonObject> = clickedLayers(node, api)
    val isWhole: Boolean = parameter.name == ClickCallback
    // The screen says that this copy isn't clicked, although its component can be
    if (parameter.name in RootClicks && isNotClicked(node)) {
        return undrawnArgument(parameter)?.code
    }
    // The copy, or the layer of it with a click of its own, as its `back`
    val clicked: JsonObject? = if (isWhole) node else clickedLayers[parameter.name]
    if (clicked != null && !isWhole) {
        val isHidden: Boolean = clicked.flag("hidden") == true || isInHiddenBoard(node, clicked)
        if (isHidden) {
            undrawnArgument(parameter)?.let {
                return it.code
            }
        }
    }
    val others: Collection<JsonObject> = if (isWhole) clickedLayers.values else emptyList()
    val leaf: ScreenLeaf =
        if (isWhole) clickLeaf(node, copy, api, parameter, path)
        else
            ScreenLeaf(
                path,
                parameter.name,
                parameter.type,
                "{}",
                parameter.imports,
                clicked = clicked?.string("name"),
            )
    // A click links where the prototype of the design says. The one of an item of
    // a list is of its caller, so it only links in the sample
    if (isWhole && drawsNotice) {
        destinationClick(node, parameter)?.let {
            return it
        }
    }
    val link: PenpotClickLink? =
        if (clicked == null || literal > 0) null else link(clicked, leaf, others)
    val isChoice: Boolean = isWhole && api.facts.clickable?.isChoice == true
    val isTab: Boolean = isWhole && api.facts.clickable == PenpotClickable.Tab
    val item: ScreenLeaf =
        if (clicked == null || literal == 0) leaf
        else itemClick(clicked, leaf, others, isChoice, isTab)
    return when {
        item !== leaf -> placeholder(item)
        link == null && parameter.hasDefault -> null
        else -> {
            if (clicked != null && literal == 0) {
                variantClicks += leaf.key
                if (isChoice) choiceClicks += leaf.key
                link?.let { variantLinks[leaf.key] = it }
            }
            placeholder(leaf)
        }
    }
}
