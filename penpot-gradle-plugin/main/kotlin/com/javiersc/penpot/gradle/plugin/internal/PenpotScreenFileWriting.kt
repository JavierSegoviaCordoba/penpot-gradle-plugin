package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectedCalls

internal fun PenpotScreenWriter.file(variants: List<Pair<String, String>>): String {
    // The keys of the `@key` marks run with the helper `onKey`
    val usesKeys: Boolean = variants.any { (_, code) -> "onKey(" in code }
    if (usesKeys) imports += PenpotKeyboard.OnKeyImports
    val parameters: String =
        leaves.values.joinToString("") { "    ${names.getValue(it.key)}: ${typeOf(it)},\n" }
    val publicParameters: String =
        leaves.values.joinToString("") {
            val default: String = if (it.isOptional) " = null" else ""
            "    ${names.getValue(it.key)}: ${typeOf(it)}$default,\n"
        }
    fun call(width: String, indent: Int, modifier: String): String {
        val pad: String = "    ".repeat(indent)
        val root: String =
            if (generator.isInspected) PenpotInspectedCalls.screen(modifier, function, width)
            else modifier
        return buildString {
            append("$pad$function${width.toPascalName()}(\n")
            leaves.values.forEach {
                append("$pad    ${names.getValue(it.key)} = ${names.getValue(it.key)},\n")
            }
            append("$pad    modifier = $root,\n")
            append("$pad)\n")
        }
    }
    val body: String =
        if (variants.size == 1) call(variants.single().first, indent = 1, modifier = "modifier")
        else {
            imports += "androidx.compose.foundation.layout.BoxWithConstraints"
            buildString {
                if (isOverlay) {
                    append(
                        "    // The overlay opens over the window, so its width is the one of the window\n"
                    )
                    append("    BoxWithConstraints(modifier = modifier) {\n")
                } else {
                    imports += "androidx.compose.foundation.layout.fillMaxSize"
                    append(
                        "    // The screen fills the window, so its width is the one of the window\n"
                    )
                    append("    BoxWithConstraints(modifier = modifier.fillMaxSize()) {\n")
                }
                append("        if (maxWidth < ${generator.theme}.breakpoint.wide) {\n")
                append(call("narrow", indent = 3, modifier = "Modifier"))
                append("        } else {\n")
                append(call("wide", indent = 3, modifier = "Modifier"))
                append("        }\n")
                append("    }\n")
            }
        }
    val docs: String =
        leaves.values.joinToString("") {
            " * @param ${names.getValue(it.key)} ${describe(it)}\n"
        }
    val privates: String =
        variants.joinToString("\n") { (width, code) ->
            "/** The board `${boardNames[width]} [$width]`. */\n@Composable\nprivate fun ${generics()}$function${width.toPascalName()}(\n" +
                "$parameters    modifier: Modifier,\n) {\n${code.named()}}\n"
        }
    return buildString {
        append(
            "// Generated from the Penpot ${if (isOverlay) "overlay" else "screen"} `${boardNames.values.distinct().joinToString("` and `")}`. Do not edit it.\n\n"
        )
        append("package ${generator.packageName}\n\n")
        imports.forEach { append("import $it\n") }
        val boards: String =
            variants.joinToString(" and ") { "`${boardNames[it.first]} [${it.first}]`" }
        if (isOverlay) {
            val opens: String =
                variants.joinToString(" and ") { (width, _) ->
                    val kind: PenpotOverlayKind = kinds.getValue(width)
                    val opened: String =
                        when {
                            kind == PenpotOverlayKind.Menu -> "a menu next to what opens it"
                            kind == PenpotOverlayKind.Panel && !kind.isAtSide(width) ->
                                "a page as big as the window"
                            else -> "a ${kind.suffix}"
                        }
                    "$opened where the screens are $width"
                }
            append("\n/**\n * The Penpot overlay $boards: it opens as $opens.\n *\n")
        } else {
            append("\n/**\n * The Penpot screen $boards.\n *\n")
        }
        val unfinishedBoards: List<String> =
            variants.map { it.first }.filter { it in unfinished }.map { "`[$it]`" }
        if (unfinishedBoards.isNotEmpty()) {
            append(
                " * Under construction in ${unfinishedBoards.joinToString(" and ")}: only its navigation is drawn, with a notice.\n *\n"
            )
        }
        append(docs)
        append(
            if (isOverlay) " * @param modifier the modifier of the overlay.\n */\n"
            else " * @param modifier the modifier of the screen, which fills the window.\n */\n"
        )
        append(
            "@Composable\npublic fun ${generics()}$function(\n$publicParameters    modifier: Modifier = Modifier,\n) {\n"
        )
        append(body)
        append("}\n\n")
        append(privates)
        if (usesKeys) append("\n${PenpotKeyboard.OnKey}\n")
        if (usesSpin) append("\n${PenpotSpin.helper(function)}")
    }
}

internal fun PenpotScreenWriter.typeOf(leaf: ScreenLeaf): String {
    val (type: String, own: String) = ownTypes[itemsOf[leaf.key] ?: leaf.key] ?: return leaf.type
    return leaf.type.replace(Regex("\\b$type\\b"), own)
}

internal fun PenpotScreenWriter.generics(): String {
    val shared: Set<String> = ownTypes.values.map { it.first }.toSet()
    val types: List<String> =
        typeParameters.filter { it !in shared } + ownTypes.values.map { it.second }
    return if (types.isEmpty()) "" else "<${types.distinct().joinToString()}> "
}

internal fun PenpotScreenWriter.describe(leaf: ScreenLeaf): String {
    val where: String = leaf.path.joinToString(" › ") { "`$it`" }
    (leaf.doc ?: describeItems(leaf.key))?.let {
        return it
    }
    return when {
        leaf.isCallback -> "`${leaf.local}` of $where."
        leaf.path.isEmpty() -> "the text of `${leaf.local}`."
        else -> "`${leaf.local}` of $where."
    }
}

/**
 * The call of the screen with the values of the design, for previews and screenshots, null if the
 * design lacks some of them.
 */
internal fun PenpotScreenWriter.hasSample(): Boolean =
    lacks.isEmpty() &&
        leaves.values.none { it.sample == null || NoSample in it.sample } &&
        wideItems.values.none { NoSample in it }

/**
 * The call of the screen with the values of the design, its links as calls of `navigate` and
 * `back`, for previews, screenshots and the navigation of the samples.
 */
internal fun PenpotScreenWriter.sample(): String {
    // A click that goes somewhere runs its action first, one at a time
    val links: String =
        linkCalls.entries.joinToString("") { (key, call) ->
            val name: String = names.getValue(key)
            "    val $name: () -> Unit = rememberPenpotLink(action = actions.$name) { $call }\n"
        }
    val arguments: String =
        leaves.values.filterNot(ScreenLeaf::isOptional).joinToString("") {
            val name: String = names.getValue(it.key)
            val value: String =
                if (it.key in linkCalls) {
                    val arity: Int = functionArity(it.type)
                    if (arity == 0) name else "{ ${List(arity) { "_" }.joinToString()} -> $name() }"
                } else {
                    val items: String = it.sample!!.withItemClicks()
                    wideItems[it.key]?.withItemClicks()?.let { wide ->
                        "if (isNarrow) $items else $wide"
                    } ?: items
                }
            "        $name = $value,\n"
        }
    if (wideItems.isEmpty()) {
        return "$links    $function(\n$arguments        modifier = modifier,\n    )\n"
    }
    // The rows of the design are other ones in each width, as with their button at the end
    val call: String =
        "    $function(\n$arguments        modifier = Modifier,\n    )\n".prependIndent("    ")
    return "$links    BoxWithConstraints(modifier = modifier) {\n" +
        "        val isNarrow: Boolean = maxWidth < ${generator.theme}.breakpoint.wide\n$call\n    }\n"
}
