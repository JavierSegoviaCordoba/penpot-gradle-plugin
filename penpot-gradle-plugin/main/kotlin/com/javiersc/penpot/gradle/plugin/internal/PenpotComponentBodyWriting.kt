package com.javiersc.penpot.gradle.plugin.internal

/** The interaction source of each click whose press is drawn by another layer. */
/**
 * `imageColor`, the most vivid color of the photo, read once for its drop shadows and its
 * gradients, only in the variants that draw them.
 */
internal fun PenpotComponentWriter.renderImageColor(builds: List<PenpotVariantWriter>): String {
    val using: List<PenpotVariantWriter> = builds.filter { it.usesImageColor }
    val photo: String = using.firstNotNullOfOrNull { it.imagePhoto }?.name ?: return ""
    imports +=
        listOf(
            PenpotComponentImports.Composable,
            PenpotComponentImports.Color,
            PenpotComponentImports.Painter,
        )
    imports += "com.materialkolor.palette.rememberPainterThemeColor"
    helpers += PenpotPictureGlow.RememberImageColor
    val read = "rememberImageColor($photo)"
    if (using.size == builds.size) return "    val $ImageColor: Color = $read\n"
    val condition: String =
        if (sealed != null) value(builds.map { it.usesImageColor.toString() })
        else {
            branchedVariants += propertyNames
            using.joinToString(" || ") { build ->
                val test: String =
                    build.variant.properties.entries.joinToString(" && ") { (property, value) ->
                        "${parameterName(property)} == ${enumName(property)}.${entryName(value)}"
                    }
                if (using.size > 1 && build.variant.properties.size > 1) "($test)" else test
            }
        }
    return "    val $ImageColor: Color = if ($condition) $read else Color.Transparent\n"
}

/** The `FocusManager` that the keys of its fields move the focus with. */
internal fun PenpotComponentWriter.renderFocusManager(builds: List<PenpotVariantWriter>): String {
    if (builds.none { it.usesFocusManager }) return ""
    imports += PenpotKeyboard.FocusManagerImports
    return PenpotKeyboard.FocusManagerLine
}

/** What gives the focus to a field from the click on its box: see [isFieldArea]. */
internal fun PenpotComponentWriter.renderFieldFocus(builds: List<PenpotVariantWriter>): String {
    if (builds.none { it.usesFieldFocus }) return ""
    imports += listOf(PenpotComponentImports.Remember, "androidx.compose.ui.focus.FocusRequester")
    return "    val $FieldFocus: FocusRequester = remember { FocusRequester() }\n"
}

/**
 * What a field changes with its focus and its error, as `labelStateColor`, over the value of its
 * variant.
 */
internal fun PenpotComponentWriter.renderStates(builds: List<PenpotVariantWriter>): String =
    buildString {
        if (builds.any { it.usesFieldMessage }) {
            imports += PenpotFieldMessage.HeightImports
            appendLine(
                "    val ${PenpotFieldMessage.Height}: MutableIntState = " +
                    "remember { mutableIntStateOf(0) }"
            )
        }
        if (builds.any { it.usesFocus }) {
            imports += PenpotFieldStates.FocusImports
            appendLine(
                "    val ${PenpotFieldStates.IsFocused}: Boolean by " +
                    "${PenpotFieldStates.Source}.collectIsFocusedAsState()"
            )
        }
        builds
            .flatMap { it.stateValues.keys }
            .distinct()
            .forEach { name ->
                val any: StateValue = builds.firstNotNullOf { it.stateValues[name] }
                val values: List<StateValue> = builds.map { it.stateValues[name] ?: any }
                fun of(read: (StateValue) -> String): String = value(values.map(read))
                val branches: List<String> =
                    listOfNotNull(
                        any.error?.let {
                            "${PenpotFieldStates.Error} != null -> " + of { it.error ?: it.base }
                        },
                        any.focused?.let {
                            "${PenpotFieldStates.IsFocused} -> ${of { it.focused ?: it.base }}"
                        },
                        "else -> ${of { it.base }}",
                    )
                val (type: String, function: String) =
                    when (any.kind) {
                        StateValue.Kind.Color -> "Color" to PenpotFieldStates.AnimatedColor
                        StateValue.Kind.Border ->
                            "BorderStroke?" to PenpotFieldStates.AnimatedBorder
                    }
                appendLine("    val $name: $type =")
                appendLine("        $function(")
                appendLine("            when {")
                branches.forEach { appendLine("                $it") }
                appendLine("            }")
                appendLine("        )")
            }
    }

internal fun PenpotComponentWriter.renderClickSources(builds: List<PenpotVariantWriter>): String =
    buildString {
        val sources: Map<String, String> =
            builds.flatMap { it.clickSources.entries }.associate { it.key to it.value }
        if (sources.isEmpty()) return@buildString
        imports += listOf(PenpotComponentImports.InteractionSource, PenpotComponentImports.Remember)
        sources.forEach { (name, source) ->
            appendLine("    val $name: MutableInteractionSource =")
            appendLine("        ${source}remember { MutableInteractionSource() }")
        }
    }

/** The body of the composable of [builds]: see [renderBody] and [splits]. */
internal fun PenpotComponentWriter.body(builds: List<PenpotVariantWriter>): String {
    val body: String = renderBody(builds)
    if (body.lines().size <= MaxBodyLines) return body
    splits = true
    return renderBody(builds)
}

/**
 * The code of the [builds] of the variants whose code is written, at [indent]: one call if they can
 * share it, else a `when` of the variant, with one call for the ones that share it; with a [sealed]
 * property, a `when` of its value first, as `is CalendarDayPurpose.Status -> with(purpose) { … }`.
 */
internal fun PenpotComponentWriter.renderBody(
    builds: List<PenpotVariantWriter>,
    indent: String = "    ",
): String {
    val plan: SealedProperty? = sealed
    if (plan != null && scope == null) {
        return sealedWhen(plan, indent) { sealedValue, inner ->
            renderBody(sealedValue.indices.map(builds::get), inner)
        }
    }
    val groups: MutableList<MutableList<Pair<PenpotVariant, Call>>> = mutableListOf()
    builds.forEach { build ->
        val root: Call = requireNotNull(build.root)
        val group: MutableList<Pair<PenpotVariant, Call>> =
            groups.firstOrNull { (first) -> first.second.sameShape(root) }
                ?: mutableListOf<Pair<PenpotVariant, Call>>().also(groups::add)
        group += build.variant to root
    }
    return buildString {
        val shared: List<Call>? = groups.singleOrNull()?.map { it.second }
        if (shared != null) {
            if (splits) renderSplit(merge(shared), indent)
            else renderCall(merge(shared), indent = indent, isRoot = true)
        } else {
            appendLine("$indent${whenHeader()} {")
            groups.forEachIndexed { index, group ->
                val variants: List<PenpotVariant> = group.map { it.first }
                val calls: List<Call> = group.map { it.second }
                append("$indent    ${branch(variants, index == groups.lastIndex)} -> ")
                renderBranch(
                    calls.singleOrNull() ?: inGroup(variants) { merge(calls) },
                    indent = "$indent    ",
                )
            }
            appendLine("$indent}")
        }
    }
}

/**
 * A `when` of the value of the sealed property [plan], at [indent], with the code that [write]
 * writes for the variants of each value inside it, where its class is the receiver and the code
 * only tells its variants apart.
 */
internal fun PenpotComponentWriter.sealedWhen(
    plan: SealedProperty,
    indent: String,
    write: (SealedValue, String) -> String,
): String = buildString {
    val property: String = parameterName(plan.property)
    appendLine("${indent}when ($property) {")
    plan.values.forEach { sealedValue ->
        val head: String =
            if (sealedValue.isObject) "${sealedValue.type} -> {"
            else "is ${sealedValue.type} -> with($property) {"
        appendLine("$indent    $head")
        append(inScope(sealedValue) { write(sealedValue, "$indent        ") })
        appendLine("$indent    }")
    }
    appendLine("$indent}")
}

/** The start of a `when` of the variants whose code is written, which tells them all apart. */
internal fun PenpotComponentWriter.whenHeader(): String {
    val properties: List<String> = scopeProperties
    branchedVariants += properties
    return if (properties.size == 1) "when (${parameterName(properties.single())})" else "when"
}

/** The branch of the [variants] that share a call. */
internal fun PenpotComponentWriter.branch(variants: List<PenpotVariant>, isLast: Boolean): String {
    val branches: List<String> = variants.map { branch(it, isLast = false) }
    return when {
        variants.size == 1 -> branch(variants.single(), isLast)
        scopeProperties.size == 1 -> branches.joinToString()
        isLast -> "else"
        else -> branches.joinToString(" || ") { "($it)" }
    }
}

internal fun PenpotComponentWriter.branch(variant: PenpotVariant, isLast: Boolean): String {
    val properties: List<String> = scopeProperties
    return if (properties.size == 1) {
        val property: String = properties.single()
        "${enumOf(property)}.${entryName(variant.properties.getValue(property))}"
    } else if (isLast) {
        "else"
    } else if (scope == null && group == null) {
        variant.properties.entries.joinToString(" && ") { (property, value) ->
            "${parameterName(property)} == ${enumName(property)}.${entryName(value)}"
        }
    } else {
        properties.joinToString(" && ") { property ->
            val value: String = variant.properties.getValue(property)
            "${parameterName(property)} == ${enumOf(property)}.${entryName(value)}"
        }
    }
}

/**
 * One value per variant whose code is written, as a `when` if they differ; with a [sealed]
 * property, a `when` of its value first. With [hasLambdas], some of them is a lambda without
 * parameters.
 */
internal fun PenpotComponentWriter.value(
    values: List<String>,
    hasLambdas: Boolean = false,
): String {
    if (values.distinct().size == 1) return values.first()
    // A lambda without parameters is the block of the branch without parentheses
    if (hasLambdas) {
        return value(values.map { "($it)" })
    }
    val plan: SealedProperty? = sealed
    if (plan != null && scope == null) {
        readVariants += plan.property
        val property: String = parameterName(plan.property)
        val branches: String =
            plan.values.joinToString("; ") { sealedValue ->
                val inner: String =
                    inScope(sealedValue) {
                        value(sealedValue.indices.map(values::get))
                    }
                if (sealedValue.isObject) "${sealedValue.type} -> $inner"
                else "is ${sealedValue.type} -> with($property) { $inner }"
            }
        return "when ($property) { $branches }"
    }
    if (scope != null) scopeVaries = true
    val variants: List<PenpotVariant> = scopeVariants
    return if (scopeProperties.size == 1) {
        readVariants += scopeProperties
        val entries: List<Pair<String, List<Int>>> =
            variants.indices.groupBy { values[it] }.toList()
        val branches: String =
            entries.withIndex().joinToString("; ") { (index, entry) ->
                val (value: String, indexes: List<Int>) = entry
                // The variants of a group aren't all the values of the property
                val isElse: Boolean = group != null && index == entries.lastIndex
                val names: String =
                    if (isElse) "else"
                    else indexes.joinToString { branch(variants[it], isLast = false) }
                "$names -> $value"
            }
        "${whenHeader()} { $branches }"
    } else if (
        variants.size > MostListedVariants ||
            PenpotDrawnCombinations(scopeProperties, variants).hasMissing
    ) {
        // It only reads what changes the value, so the rest can't be a missing combination
        nestedValue(variants.indices.toList(), variants, values)
    } else {
        readVariants += scopeProperties
        val branches: String =
            variants.indices.joinToString("; ") { index ->
                "${branch(variants[index], index == variants.lastIndex)} -> ${values[index]}"
            }
        "when { $branches }"
    }
}
