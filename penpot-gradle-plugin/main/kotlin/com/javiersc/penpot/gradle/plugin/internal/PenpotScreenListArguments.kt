package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The items of a list, or how each one is drawn. */
internal fun PenpotScreenWriter.listArgument(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    indent: Int,
    where: String,
): String? {
    val list: String = parameter.layer!!
    val type: String = "T" + list.removeSuffix("[]").toPascalName()
    val isItems: Boolean = parameter.doc.startsWith("the items of")
    val isItem: Boolean = parameter.doc.startsWith("an item of")
    val container: JsonObject? = findLayer(node, list)
    return when {
        parameter.hasDefault -> null
        // The variant of the copy doesn't draw the list, so it has no items
        container == null && !variantHas(api, copy, list) ->
            if (isItems) "emptyList<Unit>()" else "{}"
        container == null -> {
            problem(PenpotScreenRule.Copies, "$where has no list `$list`")
            null
        }
        isItems -> {
            // A list inside the items of another one is a sample of those items,
            // not a parameter of the screen, so it has no type parameter
            if (literal == 0) typeParameters += type
            val pad: String = "    ".repeat(indent)
            val outerLinks: MutableList<PenpotClickLink> = itemLinks
            if (literal == 0) itemLinks = mutableListOf()
            literal++
            // The caller draws the items that aren't copies, with the icons as the
            // component says
            val itemParameter: String? =
                api.parameters
                    .firstOrNull {
                        it.content == PenpotComponentParameter.Content.List &&
                            it.layer == list &&
                            it.doc.startsWith("an item of")
                    }
                    ?.name
            // The items that the copy hides aren't drawn, as in the design
            val items: List<String> =
                container
                    .objects("children")
                    .filter { it.flag("hidden") != true }
                    .map { item ->
                        // An icon is drawn as the component says, as the layers
                        val isIcon: Boolean = item.child("copy")?.string("group") == IconsGroup
                        if (item.child("copy") == null || isIcon) {
                            val previous: ScreenItemIcons? = itemIcons
                            itemIcons =
                                ScreenItemIcons(
                                    api,
                                    api.itemIcons[itemParameter].orEmpty(),
                                    item,
                                )
                            val code: String = child(item, ScreenParent.Column, indent + 2)
                            itemIcons = previous
                            "{\n$code$pad    }"
                        } else {
                            val component: String? = item.child("copy")?.string("component")
                            val values: Map<String, PenpotItemArgument> =
                                api.itemCopies[itemParameter]?.get(component).orEmpty()
                            "{\n$pad        " +
                                call(
                                    item,
                                    path + list,
                                    null,
                                    emptyList(),
                                    indent + 2,
                                    values,
                                ) +
                                "\n$pad    }"
                        }
                    }
            literal--
            val sample: String =
                "listOf<@Composable () -> Unit>(\n" +
                    items.joinToString("") { "$pad    $it,\n" } +
                    "$pad)"
            val leaf = ScreenLeaf(path, parameter.name, "List<$type>", sample)
            if (literal == 0) {
                variantItemLinks[leaf.key] = itemLinks
                itemLinks = outerLinks
                if (itemParameter != null) {
                    itemsOf[(path + itemParameter).joinToString("/")] = leaf.key
                }
            }
            placeholder(leaf)
        }
        isItem -> {
            if (literal == 0) typeParameters += type
            placeholder(
                ScreenLeaf(
                    path,
                    parameter.name,
                    "@Composable ($type) -> Unit",
                    "{ item -> item() }",
                )
            )
        }
        else -> null
    }
}
