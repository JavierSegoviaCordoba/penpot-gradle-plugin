package com.javiersc.penpot.gradle.plugin.internal

/** How the text of each variant grows, as `maxLines = 1`. */
internal fun PenpotComponentWriter.lineArguments(texts: List<DrawnText>): List<String> {
    val defaults: Map<String, String> =
        mapOf(
            "maxLines" to "Int.MAX_VALUE",
            "overflow" to "TextOverflow.Clip",
        )
    return texts
        .flatMap { text -> text.lineArguments.mapNotNull { it.name } }
        .distinct()
        .map { name ->
            if (name == "overflow") imports += PenpotComponentImports.TextOverflow
            val values: List<String> = texts.map { text ->
                text.lineArguments.firstOrNull { it.name == name }?.text()
                    ?: defaults.getValue(name)
            }
            "$name = ${value(values)}"
        }
}

/** The tokens of the design that the official [material] component doesn't take. */
internal fun PenpotComponentWriter.officialComponent(
    material: PenpotMaterial3Component,
    builds: List<PenpotVariantWriter>,
): PenpotOfficialComponent {
    val used: Set<String?> =
        builds
            .flatMap { build ->
                val root: PenpotShape = build.variant.root
                val icon: DrawnIcon? = build.drawnIcons[material.icon]
                val text: PenpotShape? = build.drawnTexts[material.text]?.shape
                listOf(
                    root.tokens["fill"].takeIf { material.needsContainer },
                    text?.tokens?.get("typography"),
                    text?.tokens?.get("fill"),
                    icon?.shape?.tokens?.get("width"),
                    icon?.shape?.tokens?.get("height"),
                    material.indicator
                        ?.takeIf { isSelected(build.variant) }
                        ?.let { build.layerOf(it)?.tokens?.get("fill") },
                ) + icon?.shape?.colors.orEmpty()
            }
            .toSet()
    return PenpotOfficialComponent(
        component = component.name,
        official = material.officialName,
        unusedTokens =
            builds
                .flatMap { build -> build.allLayers() }
                // The tokens of a copy are the ones of its component
                .filter { layer ->
                    layer.component == null || layer.componentKind == PenpotComponentKind.Icon
                }
                .flatMap { it.tokens.values + it.colors.filterNot { it.startsWith("#") } }
                .distinct()
                .filterNot { it in used }
                .sorted(),
    )
}

/**
 * What the [copies] of the items of a list change, as `, a copy of `Inputs / link` with
 * `contentColor = color.ink``, or empty: the items of the design are examples, so it says what only
 * some of them have.
 */
internal fun PenpotComponentWriter.itemsDoc(copies: List<ItemCopy>): String =
    copies
        .groupBy { it.layer to it.component }
        .map { (key, same) ->
            val (layer: String?, component: String) = key
            fun inSome(has: (ItemCopy) -> Boolean): String =
                if (same.all(has)) "" else " in some of them"
            val values: List<String> =
                same
                    .flatMap { it.values.keys }
                    .distinct()
                    .map { name ->
                        val options: List<String?> =
                            same
                                .filter { name in it.values }
                                .map { it.values[name]?.code }
                                .distinct()
                        val value: String = options.joinToString("` or `")
                        // A shadow without a token is too long for a line of documentation
                        val isLong: Boolean =
                            null in options ||
                                options.size > MaxItemValues ||
                                value.length > MaxItemValueLength
                        (if (isLong) "its own `$name`" else "`$name = $value`") +
                            inSome { name in it.values }
                    }
            val hidden: String =
                same
                    .map { it.hidden }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .joinToString()
                    .let { names ->
                        if (names.isEmpty()) ""
                        else ", without $names" + inSome { it.hidden.isNotEmpty() }
                    }
            val drawn: String =
                if (same.first().isIcon) "drawn by [${generator.iconFunction}]"
                else "a copy of `$component`"
            val with: String = if (values.isEmpty()) "" else " with ${values.joinToString(" and ")}"
            when {
                values.isEmpty() && hidden.isEmpty() -> ""
                layer != null -> ", its `$layer` $drawn$with$hidden"
                values.isEmpty() -> hidden
                else -> ", $drawn$with$hidden"
            }
        }
        .distinct()
        .joinToString("")

/**
 * The variant property whose values have different parameters, generated as a sealed interface: the
 * layers that only some of its values have, or another property that only changes in some of them,
 * as `state` only in `purpose=status`. The one with fewer values goes first, and one whose values
 * have every combination of what changes in them before the others; null if every property has the
 * same parameters in all its values.
 */
internal fun PenpotComponentWriter.sealedProperty(
    builds: List<PenpotVariantWriter>,
    photo: String?,
): SealedProperty? {
    // An official component takes the enums, and a code draws its cells with them
    if (facts.material != null || component.name in generator.codeCellComponents) return null
    val variants: List<PenpotVariant> = component.variants
    fun valuesOf(property: String, indices: Iterable<Int>): List<String> =
        indices.mapNotNull { variants[it].properties[property] }.distinct()
    // The lists, how it behaves, the photo of the shadows and the slots whose default is
    // the design's content, which reads the parameters of the composable, stay in it
    val slots: Set<String> = builds.flatMap { it.slotDefaults.keys }.toSet()
    fun movable(param: Param): Boolean =
        param.kind != ParamKind.Variant &&
            param.kind != ParamKind.Behavior &&
            param.kind != ParamKind.Style &&
            param.list == null &&
            param.name != photo &&
            param.name !in slots
    fun candidate(property: String): Pair<SealedProperty, Boolean>? {
        val values: List<String> = valuesOf(property, variants.indices)
        if (values.size < 2) return null
        val groups: Map<String, List<Int>> = values.associateWith { value ->
            variants.indices.filter { variants[it].properties[property] == value }
        }
        val others: List<String> = propertyNames - property
        val inside: Map<String, Map<String, List<String>>> = groups.mapValues { (_, indices) ->
            others.associateWith { valuesOf(it, indices) }
        }
        fun inside(value: String, other: String): List<String> =
            inside.getValue(value).getValue(other)
        val nested: Set<String> =
            others
                .filter { other ->
                    values.map { inside(it, other).toSet() }.distinct().size > 1
                }
                .toSet()
        val params: Map<String, Set<String>> = groups.mapValues { (_, indices) ->
            indices.flatMap { builds[it].params }.filter(::movable).map { it.name }.toSet()
        }
        val common: Set<String> = params.values.reduce(Set<String>::intersect)
        if (nested.isEmpty() && params.values.all { it == common }) return null
        val type: String = enumName(property)
        // One enum for the values where a nested property changes the same way
        val enums: Map<Pair<String, String>, String> =
            nested
                .flatMap { other ->
                    val holders: List<String> = values.filter { inside(it, other).size > 1 }
                    val shared: Boolean =
                        holders.map { inside(it, other).toSet() }.distinct().size == 1
                    holders.map { value ->
                        val name: String =
                            if (shared) enumName(other)
                            else "$functionName${value.toPascalName()}${other.toPascalName()}"
                        (value to other) to name
                    }
                }
                .toMap()
        val sealedValues: List<SealedValue> = values.map { value ->
            val indices: List<Int> = groups.getValue(value)
            val changing: List<String> = others.filter { inside(value, it).size > 1 }
            SealedValue(
                value = value,
                type = "$type.${entryName(value)}",
                indices = indices,
                variants = indices.map(variants::get),
                properties = changing,
                nested = changing.filter { it in nested },
                enums = changing.associateWith { enums[value to it] ?: enumName(it) },
                params = params.getValue(value) - common,
            )
        }
        val isComplete: Boolean = sealedValues.all { sealedValue ->
            sealedValue.indices.size ==
                sealedValue.properties.fold(1) { product, other ->
                    product * inside(sealedValue.value, other).size
                }
        }
        return SealedProperty(property, type, sealedValues) to isComplete
    }
    val candidates: List<Pair<SealedProperty, Boolean>> =
        propertyNames.sortedBy { valuesOf(it, variants.indices).size }.mapNotNull(::candidate)
    return (candidates.firstOrNull { it.second } ?: candidates.firstOrNull())?.first
}

/** The names of the parameters that the classes of the [sealed] property hold. */
internal val PenpotComponentWriter.sealedMembers: Set<String>
    get() =
        sealed
            ?.values
            ?.flatMap { value -> value.params + value.nested.map(::parameterName) }
            ?.toSet()
            .orEmpty()

/** The parameters of the composable: the [merged] ones that no class of [sealed] holds. */
internal fun PenpotComponentWriter.topLevel(merged: List<Param>): List<Param> {
    val plan: SealedProperty = sealed ?: return merged
    val property: String = parameterName(plan.property)
    val members: Set<String> = sealedMembers
    return merged.mapNotNull { param ->
        when {
            param.kind == ParamKind.Variant && param.name == property ->
                param.copy(
                    type = plan.type,
                    doc = "the `${plan.property}` variant, with what only its variants have.",
                )
            param.name in members -> null
            else -> param
        }
    }
}

/** The fields of the class of each value of [sealed]: its nested properties and layers. */
internal fun PenpotComponentWriter.members(
    merged: List<Param>,
    builds: List<PenpotVariantWriter>,
): Map<SealedValue, List<Param>> {
    val plan: SealedProperty = sealed ?: return emptyMap()
    return plan.values.associateWith { sealedValue ->
        val scoped: List<PenpotVariantWriter> = sealedValue.indices.map(builds::get)
        sealedValue.nested.map { property ->
            Param(
                name = parameterName(property),
                type = sealedValue.enums.getValue(property),
                kind = ParamKind.Variant,
                content = PenpotParameterContent.Variant(property),
                doc = "the `$property` variant.",
            )
        } +
            merged
                .filter { it.name in sealedValue.params }
                .map { it.copy(default = memberDefault(sealedValue, it, scoped)) }
    }
}

/**
 * The design's value of a field of the class of [sealedValue], as the default of its parameter has
 * it; none if it changes among the variants of the value, which its class can't tell apart.
 */
internal fun PenpotComponentWriter.memberDefault(
    sealedValue: SealedValue,
    param: Param,
    scoped: List<PenpotVariantWriter>,
): String? {
    val design: ParamDefault =
        scoped.firstNotNullOfOrNull { it.paramDefaults[param.name] } ?: return param.default
    scopeVaries = false
    val default: String =
        inScope(sealedValue) {
            defaultOf(scoped.map { it.paramDefaults[param.name] ?: design })
        }
    return default.takeUnless { scopeVaries }
}

private fun PenpotComponentWriter.defaultOf(defaults: List<ParamDefault>): String =
    value(defaults.map { it.code }, hasLambdas = defaults.any { it.isLambda })

internal fun PenpotComponentWriter.mergeParams(builds: List<PenpotVariantWriter>): List<Param>? {
    val variantParams: List<Param> = propertyNames.map { property ->
        Param(
            name = parameterName(property),
            type = enumName(property),
            kind = ParamKind.Variant,
            content = PenpotParameterContent.Variant(property),
            doc = "the `$property` variant.",
        )
    }
    val merged: MutableMap<String, Param> = linkedMapOf()
    variantParams.forEach { merged[it.name] = it }
    var valid = true
    builds.forEach { build ->
        build.params.forEach { param ->
            val previous: Param? = merged[param.name]
            if (previous == null) {
                merged[param.name] = param
            } else if (previous.type != param.type || previous.kind != param.kind) {
                val what: String =
                    if (previous.kind == ParamKind.Variant) "the variant property"
                    else "`${previous.type}` in another variant"
                violation(
                    PenpotComponentRule.Names,
                    "the layer `${param.name}` of ${build.label} is a `${param.type}` " +
                        "parameter, and $what has the same name: rename one",
                )
                valid = false
            }
        }
    }
    // The design's value of a parameter that has one, as the weights of the columns; the
    // fields of a sealed class have the one of their variants
    builds
        .flatMap { it.paramDefaults.keys }
        .distinct()
        .filterNot { it in sealedMembers }
        .forEach { name ->
            val param: Param = merged[name] ?: return@forEach
            val design: ParamDefault = builds.firstNotNullOf { it.paramDefaults[name] }
            merged[name] =
                param.copy(default = defaultOf(builds.map { it.paramDefaults[name] ?: design }))
        }
    // The caller draws the items of a list, so it gives them what the design does
    builds
        .flatMap { it.itemCopies.keys }
        .distinct()
        .forEach { name ->
            val param: Param = merged[name] ?: return@forEach
            val copies: List<ItemCopy> = builds.flatMap { it.itemCopies[name].orEmpty() }
            val doc: String = param.doc.removeSuffix(".") + itemsDoc(copies) + "."
            merged[name] = param.copy(doc = doc)
        }
    // The design's content of each slot marked with `()`, in every variant
    builds
        .flatMap { it.slotDefaults.keys }
        .distinct()
        .forEach { name ->
            val param: Param = merged[name] ?: return@forEach
            merged[name] = param.copy(default = slotDefault(builds.map { it.slotDefaults[name] }))
        }
    if ("modifier" in merged) {
        violation(PenpotComponentRule.Names, "a layer is named `modifier`: rename it")
        valid = false
    }
    style.params.forEach { param ->
        if (param.name in merged) {
            violation(
                PenpotComponentRule.Names,
                "a layer is named `${param.name}`, as the style parameter of the root: " +
                    "rename it",
            )
            valid = false
        }
    }
    if (!valid) return null
    style.params.forEach { param ->
        when (param.type) {
            "Dp" -> imports += PenpotComponentImports.DpType
            "List<Shadow>" -> imports += PenpotComponentImports.Shadow
        }
        val defaults: List<PenpotCode> = builds.map { build ->
            build.styleDefaults[param.name]
                // A variant without the layer doesn't draw its color
                ?: builds
                    .takeIf { param.layer != null }
                    ?.firstNotNullOfOrNull { it.styleDefaults[param.name] }
                ?: written { styleFallback(param.name) }
        }
        merged[param.name] =
            Param(
                name = param.name,
                type = param.type,
                kind = ParamKind.Style,
                content = param.content,
                doc =
                    param.layer?.let { layer ->
                        val what: String = if (param.type == "Color") "color" else "padding"
                        "the $what of `$layer`, the design's by default."
                    } ?: styleDoc(param.name),
                default = value(defaults.map { it.code }),
                sharedDefault = defaults.distinctBy { it.code }.singleOrNull(),
            )
    }
    val order: List<ParamKind> = ParamKind.entries
    return merged.values.sortedBy { order.indexOf(it.kind) }
}

internal fun PenpotComponentWriter.styleDoc(name: String): String =
    when (name) {
        "containerColor" -> "the color of the background, the design's by default."
        "containerBrush" -> "the brush of the background, the design's by default."
        "contentColor" -> "the color of the texts and icons, the design's by default."
        "border" -> "the stroke, the design's by default, or null without one."
        "shape" -> "the shape of the corners, the design's by default."
        "shadows" ->
            if (facts.hasShadowOfPicture) {
                "the drop shadows, the top one first, the design's by default, in the most " +
                    "vivid color of the photo once it is read, each one with its opacity."
            } else {
                "the drop shadows, the top one first, the design's by default."
            }
        "innerShadows" -> "the inner shadows, the top one first, the design's by default."
        "spacing" -> "the space between the layers, the design's by default."
        else -> "the padding inside the component, the design's by default."
    }

/** The default of a style that a variant doesn't have, as a background without fill. */
internal fun PenpotComponentWriter.styleFallback(name: String): String =
    when (name) {
        "containerColor" -> "Color.Transparent"
        "containerBrush" ->
            "SolidColor(Color.Transparent)"
                .also {
                    imports += PenpotComponentImports.SolidColor
                }
        "border" -> "null"
        "shape" -> "RectangleShape".also { imports += PenpotComponentImports.RectangleShape }
        "contentColor" -> "Color.Unspecified"
        "shadows",
        "innerShadows" -> "emptyList()"
        "spacing" -> "0.dp".also { imports += PenpotComponentImports.Dp }
        else -> "PaddingValues(0.dp)".also { imports += PenpotComponentImports.Dp }
    }
