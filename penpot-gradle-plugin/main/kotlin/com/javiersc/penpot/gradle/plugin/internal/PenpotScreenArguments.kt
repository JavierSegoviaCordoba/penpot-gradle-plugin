package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

internal fun PenpotScreenWriter.argument(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    indent: Int,
): String? {
    val component: String = api.penpotName
    val layer: JsonObject? = parameter.layer?.let { findLayer(node, it) }
    val where: String = "`${path.joinToString(" › ")}`"
    if (
        layer?.string("text") != null &&
            parameter.content == PenpotComponentParameter.Content.Text &&
            isHiddenByCopy(node, copy, layer)
    ) {
        generator.notes.getOrPut(PenpotScreenNotes.HiddenTexts, ::linkedSetOf) +=
            "$label: `${(path + parameter.layer.orEmpty()).joinToString(" › ")}`"
    }
    if (layer != null && isInHiddenBoard(node, layer)) {
        undrawnArgument(parameter)?.let {
            return it.code
        }
    }
    return when (parameter.content) {
        PenpotComponentParameter.Content.Variant -> {
            val drawn: String? = copy.child("properties")?.string(parameter.layer!!)
            // A field with an error, or a smaller calendar, is only drawn so
            val value: String? = api.states?.of(parameter.layer!!, drawn) ?: drawn
            val sealed: PenpotComponentSealed? = api.sealed[parameter.layer]
            if (sealed != null) {
                return sealedArgument(node, copy, api, sealed, value, path, indent)
            }
            val entry: String? = value?.let {
                api.variants[parameter.layer]?.entries?.get(it)
            }
            if (entry == null)
                problem(
                    PenpotScreenRule.Copies,
                    "$where: the `${parameter.layer}` `$value` isn't a variant of `$component`",
                )
            val toggled: ScreenToggled? =
                toggled(copy, api, path)?.takeIf { it.toggle.property == parameter.layer }
            if (toggled != null) {
                val entries: Map<String, String> = api.variants[parameter.layer]?.entries.orEmpty()
                val on: String = "${parameter.type}.${entries[toggled.toggle.on]}"
                val off: String = "${parameter.type}.${entries[toggled.toggle.off]}"
                return "if (${toggled.isOn}) $on else $off"
            }
            chosenVariant(node, api, parameter, path, "${parameter.type}.$entry")
        }
        PenpotComponentParameter.Content.Placeholder -> {
            // A field with a value hides its example, which is drawn once it is empty.
            // Only spaces are no example: Penpot has no empty texts
            val example: String? = layer?.string("text")
            val main: String? = main(api, parameter.layer!!)?.string("text")
            when {
                parameter.isNullable && example.isNullOrBlank() ->
                    if (parameter.hasDefault) null else "null"
                example == null && main == null -> {
                    problem(
                        PenpotScreenRule.Copies,
                        "$where has no text `${parameter.layer}`",
                    )
                    null
                }
                else -> {
                    val text: String = (example ?: main).orEmpty()
                    textCode(
                        ScreenLeaf(
                            path,
                            parameter.name,
                            parameter.type.removeSuffix("?"),
                            generator.literal(text),
                            parameter.imports,
                        ),
                        text,
                        layer.takeIf { example != null } ?: main(api, parameter.layer),
                        component,
                        PenpotTextRole.Placeholder,
                    )
                }
            }
        }
        PenpotComponentParameter.Content.Text,
        PenpotComponentParameter.Content.FieldText -> {
            val text: String? =
                layer?.string("text") ?: main(api, parameter.layer!!)?.string("text")
            when {
                layer == null && parameter.hasDefault -> null
                // It is the example of the error, which goes in its own parameter
                parameter.hasDefault && isErrorText(api, copy, parameter) -> null
                text == null -> {
                    problem(
                        PenpotScreenRule.Copies,
                        "$where has no text `${parameter.layer}`",
                    )
                    null
                }
                // The copy hides it, so the screen doesn't draw it
                layer?.flag("hidden") == true && parameter.isNullable ->
                    if (parameter.hasDefault) null else "null"
                // A field that hides its value is empty, and draws its placeholder, as one
                // whose value is only spaces: Penpot has no empty texts
                parameter.content == PenpotComponentParameter.Content.FieldText &&
                    (layer?.flag("hidden") == true || text.isBlank()) ->
                    placeholder(
                        ScreenLeaf(
                            path,
                            parameter.name,
                            parameter.type,
                            generator.literal(""),
                            parameter.imports,
                        )
                    )
                // The variant of the copy hides it too, so nobody sees what it says
                layer?.flag("hidden") == true && !variantDraws(api, copy, parameter.layer!!) ->
                    generator.literal("")
                layer?.flag("hidden") == true ->
                    problem(
                            PenpotScreenRule.Copies,
                            "$where hides `${parameter.layer}`, which `$component` always draws: show it",
                        )
                        .let { null }
                else ->
                    textCode(
                        ScreenLeaf(
                            path,
                            parameter.name,
                            parameter.type,
                            generator.literal(text),
                            parameter.imports,
                        ),
                        text,
                        layer?.takeIf { "text" in it } ?: main(api, parameter.layer),
                        component,
                        if (parameter.content == PenpotComponentParameter.Content.FieldText)
                            PenpotTextRole.Field
                        else PenpotTextRole.Text,
                    )
            }
        }
        PenpotComponentParameter.Content.StyledTexts -> {
            // The words of the value in the style of the ones with that name
            val part: String? = PenpotStyledValues.PartDoc.find(parameter.doc)?.groupValues?.get(1)
            val words: List<String> =
                layer
                    ?.objects(PenpotStyledValues.Parts)
                    .orEmpty()
                    .filter { it.string("name")?.trim() == part }
                    .mapNotNull { it.string("text")?.trim() }
                    .filter(String::isNotEmpty)
                    .distinct()
            if (words.isEmpty()) null
            else
                placeholder(
                    ScreenLeaf(
                        path,
                        parameter.name,
                        parameter.type,
                        words.joinToString(prefix = "listOf(", postfix = ")") {
                            generator.literal(it)
                        },
                        parameter.imports,
                    )
                )
        }
        PenpotComponentParameter.Content.Slot -> {
            val slot: JsonObject? = layer?.takeIf { it.child("copy") != null }
            when {
                slot == null && parameter.hasDefault -> null
                // The variant of the copy doesn't draw it, so it draws nothing
                slot == null && !variantHas(api, copy, parameter.layer!!) -> parameter.emptyLambda
                slot == null -> {
                    problem(
                        PenpotScreenRule.Copies,
                        "$where has no copy `${parameter.layer}`",
                    )
                    null
                }
                slot.flag("hidden") == true && parameter.isNullable -> "null"
                else -> {
                    val lambda: List<String> = parameter.lambdaParameters
                    // The colors that only other variants give stay as the slot has them
                    val given: List<String> =
                        lambda -
                            unspecified(api, copy, parameter.name) -
                            ownClickOf(slot, node, api)
                    val head: String =
                        if (lambda.isEmpty()) "{"
                        else
                            lambda.joinToString(prefix = "{ ", postfix = " ->") {
                                if (it in given) it else "_"
                            }
                    val pad: String = "    ".repeat(indent)
                    val toggled: ScreenToggled? = toggled(copy, api, path)
                    val other: JsonObject? = toggled?.otherSlot(slot, copy, parameter.layer!!)
                    if (toggled == null || other == null) {
                        val inner: String =
                            call(slot, path + parameter.layer!!, null, given, indent + 1)
                        "$head\n$pad    $inner\n$pad}"
                    } else {
                        // Its content changes with it, as the box of a checkbox
                        fun drawn(content: JsonObject): String =
                            call(content, path + parameter.layer!!, null, given, indent + 2)
                        val drawn: String = drawn(slot)
                        val changed: String = drawn(other)
                        val on: String = if (toggled.isDrawnOn) drawn else changed
                        val off: String = if (toggled.isDrawnOn) changed else drawn
                        "$head\n$pad    if (${toggled.isOn}) {\n$pad        $on\n" +
                            "$pad    } else {\n$pad        $off\n$pad    }\n$pad}"
                    }
                }
            }
        }
        PenpotComponentParameter.Content.Icon -> {
            val icon: JsonObject? =
                layer?.takeIf { it.child("copy") != null } ?: mainLayer(api, parameter.layer!!)
            when {
                layer?.flag("hidden") == true && parameter.isNullable ->
                    if (parameter.hasDefault) null else "null"
                layer == null && parameter.hasDefault -> null
                icon == null -> {
                    problem(
                        PenpotScreenRule.Copies,
                        "$where has no icon `${parameter.layer}`",
                    )
                    null
                }
                else -> drawing(icon, where)
            }
        }
        PenpotComponentParameter.Content.Image -> {
            val image: JsonObject? =
                layer?.let(::firstCopy) ?: mainLayer(api, parameter.layer!!)?.let(::firstCopy)
            val photo: JsonObject? = layer?.let(::firstImage)
            when {
                layer?.flag("hidden") == true && parameter.isNullable ->
                    if (parameter.hasDefault) null else "null"
                layer == null && parameter.hasDefault -> null
                // A photo of the screen, as the logo of a company: data of the screen, with
                // the one of the design as sample
                photo != null && layer?.let(::firstCopy) == null ->
                    placeholder(
                        ScreenLeaf(
                            path,
                            parameter.name,
                            parameter.type,
                            sampleImage(photo),
                            parameter.imports,
                        )
                    )
                image == null -> {
                    // The design doesn't give it, so it is a parameter of the screen
                    // without sample
                    lacks += "$label: $where: the image `${parameter.layer}` of `$component`"
                    placeholder(
                        ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports)
                    )
                }
                else -> drawing(image, where)
            }
        }
        PenpotComponentParameter.Content.Cell -> {
            val cell: JsonObject? = cells(node, parameter.layer!!).firstOrNull()
            if (cell == null) {
                problem(
                    PenpotScreenRule.Copies,
                    "$where has no copy of `${parameter.layer}`",
                )
                null
            } else {
                val lambda: List<String> = parameter.lambdaParameters
                val pad: String = "    ".repeat(indent)
                val inner: String = call(cell, path + parameter.name, null, lambda, indent + 1)
                "{ ${lambda.joinToString()} ->\n$pad    $inner\n$pad}"
            }
        }
        PenpotComponentParameter.Content.Code -> {
            // The characters of the filled cells of the design, out of the cursor
            val cell: String? =
                api.parameters
                    .firstOrNull { it.content == PenpotComponentParameter.Content.Cell }
                    ?.layer
            val digits: String? =
                cell
                    ?.let { cells(node, it) }
                    // The filled cells come first: the active one, with the cursor,
                    // and the empty ones, blank in the design, aren't written
                    ?.map { text(it).orEmpty().trim() }
                    ?.takeWhile { it.isNotEmpty() && it != CursorText }
                    ?.joinToString("")
            if (digits == null) {
                lacks += "$label: $where: `${parameter.name}: ${parameter.type}` of `$component`"
                placeholder(
                    ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports)
                )
            } else
                placeholder(
                    ScreenLeaf(
                        path,
                        parameter.name,
                        parameter.type,
                        generator.literal(digits),
                        parameter.imports,
                    )
                )
        }
        PenpotComponentParameter.Content.PasswordShown -> {
            // The design hides a password with bullets
            val password: String? =
                texts(node).firstOrNull {
                    it.isNotEmpty() && it.all { c -> c in PasswordBullets }
                }
            val shown: String = if (password != null) "false" else "true"
            if (texts(node).none { it.isNotEmpty() }) {
                lacks += "$label: $where: `${parameter.name}: ${parameter.type}` of `$component`"
                placeholder(
                    ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports)
                )
            } else
                placeholder(
                    ScreenLeaf(path, parameter.name, parameter.type, shown, parameter.imports)
                )
        }
        PenpotComponentParameter.Content.ItemModifier ->
            itemModifier(
                list = findLayer(node, parameter.layer!!),
                parameter = parameter,
                main = mainOf(copy)?.let { findLayer(it, parameter.layer) },
            )
        PenpotComponentParameter.Content.LayerStyle -> layerStyle(layer, api, parameter)
        PenpotComponentParameter.Content.Fraction ->
            // The progress is data of the screen, with the one of the design as sample
            fraction(node, parameter)?.let {
                placeholder(ScreenLeaf(path, parameter.name, parameter.type, it, parameter.imports))
            }
        PenpotComponentParameter.Content.Shown -> {
            // Drawn unless the copy hides it, as a layer hidden in its main that it shows
            val shown: String = "${layer != null && layer.flag("hidden") != true}"
            if (layer == null || shown == parameter.default) null else shown
        }
        PenpotComponentParameter.Content.Scroll -> {
            // The component starts it as its main draws it, and the copy can show its end
            val isAtEnd: Boolean = PenpotScrolledRow.isAtEnd(node, parameter)
            val main: JsonObject? = mainOf(copy)
            if (main == null || isAtEnd == PenpotScrolledRow.isAtEnd(main, parameter)) null
            else scrollState(isAtEnd)
        }
        PenpotComponentParameter.Content.List -> {
            val list: String = parameter.layer!!
            val type: String = "T" + list.removeSuffix("[]").toPascalName()
            val isItems: Boolean = parameter.doc.startsWith("the items of")
            val isItem: Boolean = parameter.doc.startsWith("an item of")
            val container: JsonObject? = findLayer(node, list)
            when {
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
                                val isIcon: Boolean =
                                    item.child("copy")?.string("group") == IconsGroup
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
        PenpotComponentParameter.Content.Callback -> {
            // The variant of the copy has no `@clickable`: nothing is called, and it needs
            // no destination, and with a link it is a fault, as the click would do nothing
            if (parameter.name in RootClicks && isUnclicked(api, copy)) {
                if (hasLink(node)) {
                    problem(
                        PenpotScreenRule.Navigation,
                        "$where has a link, but its variant of `$component` isn't clicked, as it has no `${PenpotMarks.mark(PenpotMarks.Clickable)}`: remove the link, or add the mark to that variant of the component",
                    )
                }
                return undrawnArgument(parameter)?.code
            }
            val clickedLayers: Map<String, JsonObject> = clickedLayers(node, api)
            val isWhole: Boolean = parameter.name == ClickCallback
            // The screen says that this copy isn't clicked, although its component can be
            if (parameter.name in RootClicks && isNotClickable(node)) {
                return undrawnArgument(parameter)?.code
            }
            // The copy, or the layer of it with a click of its own, as its `back`
            val clicked: JsonObject? = if (isWhole) node else clickedLayers[parameter.name]
            if (clicked != null && !isWhole) {
                val isHidden: Boolean =
                    clicked.flag("hidden") == true || isInHiddenBoard(node, clicked)
                if (isHidden) {
                    undrawnArgument(parameter)?.let {
                        return it.code
                    }
                }
            }
            val others: Collection<JsonObject> = if (isWhole) clickedLayers.values else emptyList()
            val leaf =
                ScreenLeaf(
                    path,
                    parameter.name,
                    parameter.type,
                    "{}",
                    parameter.imports,
                    clicked = clicked?.takeIf { !isWhole }?.string("name"),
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
            val isChoice: Boolean = isWhole && api.marks.clickable?.isChoice == true
            val isTab: Boolean = isWhole && api.marks.clickable == PenpotClickable.Tab
            val item: ScreenLeaf =
                if (clicked == null || literal == 0) leaf
                else itemClick(clicked, leaf, others, isChoice, isTab)
            when {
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
        PenpotComponentParameter.Content.Error -> {
            // Every field of a screen can have an error, which the design gives to some
            val message: String? =
                if (!hasError(api, copy)) null
                else (layer ?: main(api, parameter.layer!!))?.string("text")
            val leaf =
                ScreenLeaf(
                    path,
                    parameter.name,
                    parameter.type,
                    message?.let(generator::literal) ?: "null",
                    parameter.imports,
                    doc =
                        "the message of the error of `${path.joinToString(" › ")}`, or " +
                            "null without one.",
                )
            if (message == null) placeholder(leaf)
            else
                textCode(
                    leaf,
                    message,
                    layer ?: main(api, parameter.layer!!),
                    component,
                    PenpotTextRole.Error,
                )
        }
        // Only a copy marked with `@lines` says others than its component
        PenpotComponentParameter.Content.MaxLines -> null
        PenpotComponentParameter.Content.AccessibleName ->
            accessibleName(node, copy, api, parameter, path)
        PenpotComponentParameter.Content.Other ->
            if (parameter.hasDefault) null
            else {
                // The design doesn't give it, so it is a parameter of the screen without
                // sample
                lacks += "$label: $where: `${parameter.name}: ${parameter.type}` of `$component`"
                placeholder(
                    ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports)
                )
            }
    }
}

/** A checkbox or a switch of the screen, whose [toggle] is a parameter, [isOn]. */
internal class ScreenToggled(
    private val writer: PenpotScreenWriter,
    val toggle: PenpotComponentToggle,
    val isOn: String,
    /** The design draws it on. */
    val isDrawnOn: Boolean,
    private val other: JsonObject,
) {
    /**
     * The [slot] of the [copy] in the other variant, null if both draw the same or if the copy has
     * something else there.
     */
    fun otherSlot(slot: JsonObject, copy: JsonObject, name: String): JsonObject? {
        fun drawing(node: JsonObject?): Pair<String?, JsonObject?>? =
            node?.child("copy")?.let { it.string("component") to it.child("properties") }
        val main: JsonObject? = writer.mainOf(copy)?.let { findLayer(it, name) }
        val changed: JsonObject = findLayer(other, name) ?: return null
        if (drawing(main) != drawing(slot) || drawing(changed) == drawing(slot)) return null
        return changed.takeIf { drawing(it) != null }
    }
}
