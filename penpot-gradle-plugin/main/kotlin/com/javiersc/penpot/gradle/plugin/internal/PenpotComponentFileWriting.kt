package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectedCalls

/** How the screens call the composable: its parameters, as [file] declares them. */
internal fun PenpotComponentWriter.api(
    params: List<Param>,
    members: Map<SealedValue, List<Param>>,
    builds: List<PenpotVariantWriter>,
): PenpotComponentApi {
    val lists: List<String> = params.mapNotNull { it.list }.distinct()
    val typeParameters: Map<String, String> =
        lists.withIndex().associate { (index, list) ->
            list to if (lists.size == 1) "T" else "T${index + 1}"
        }
    fun parameter(param: Param): PenpotComponentParameter =
        PenpotComponentParameter(
            name = param.name.removeSurrounding("`"),
            type =
                param.list?.let {
                    param.type.replace(TypeParameter, typeParameters.getValue(it))
                } ?: param.type,
            kind = PenpotComponentParameter.Kind.valueOf(param.kind.name),
            content = param.content,
            doc = param.doc,
            hasDefault = param.default != null,
            default = param.default,
            sharedDefault = param.sharedDefault,
            // The ones of the drawings too, which the components import apart
            imports =
                typeImports(param.type).toSet() +
                    DrawingTypeImports.filterKeys { name ->
                            Regex("\\b$name\\b").containsMatchIn(param.type)
                        }
                        .values,
        )
    fun variant(property: String, enum: String, variants: List<PenpotVariant>) =
        PenpotComponentVariant(
            enum = enum,
            entries =
                variants
                    .mapNotNull { it.properties[property] }
                    .distinct()
                    .associateWith(::entryName),
        )
    val plan: SealedProperty? = sealed
    val nested: Set<String> = plan?.values?.flatMap { it.nested }?.toSet().orEmpty()
    return PenpotComponentApi(
        penpotName = component.name,
        function = functionName,
        marks = component.marks,
        lines =
            component.variants.associate { variant ->
                variant.properties to
                    texts(variant.root)
                        .mapNotNull { text -> text.linesOfCode?.let { text.name.trim() to it } }
                        .groupBy({ it.first }, { it.second })
                        .mapValues { (_, lines) -> lines.max() }
            },
        accessibleNames = PenpotAccessibleNames.of(component.variants.map { it.root }),
        typeParameters = typeParameters.values.toList(),
        parameters = params.map(::parameter),
        iconFunction = generator.iconFunction,
        isClicked = generator.isClicked(component),
        clickLooks =
            component.variants.associate { it.properties to generator.clickLook(component, it) },
        unclicked =
            if (generator.isClicked(component))
                component.variants
                    .filter { it.marks.clickable == null }
                    .map { it.properties }
                    .toSet()
            else emptySet(),
        toggle = toggle(),
        states = drawnStates.api(),
        hasClicks = generator.hasClicks(component),
        fillsWidth = generator.fillsWidth(component),
        itemIcons =
            builds
                .flatMap { it.itemCopies.entries }
                .groupBy({ it.key.removeSurrounding("`") }, { it.value })
                .mapValues { (_, copies) ->
                    copies
                        .flatten()
                        .filter { it.isIcon }
                        // An item that is an icon itself is the layer ""
                        .groupBy { it.layer.orEmpty() }
                        .mapValues { (_, same) -> same.first().values }
                },
        itemCopies =
            builds
                .flatMap { it.itemCopies.entries }
                .groupBy({ it.key.removeSurrounding("`") }, { it.value })
                .mapValues { (_, copies) ->
                    copies
                        .flatten()
                        .filter { !it.isIcon && it.layer == null }
                        .groupBy { it.component }
                        .mapValues { (_, same) -> sameItemValues(same) }
                        .filterValues { it.isNotEmpty() }
                }
                .filterValues { it.isNotEmpty() },
        unspecified =
            builds
                .filter { it.unspecified.isNotEmpty() }
                .associate { it.variant.properties to it.unspecified },
        variants =
            propertyNames
                .filter { it != plan?.property && it !in nested }
                .associateWith { variant(it, enumName(it), component.variants) },
        sealed =
            plan
                ?.let {
                    mapOf(
                        it.property to
                            PenpotComponentSealed(
                                type = it.type,
                                values =
                                    it.values.associate { sealedValue ->
                                        sealedValue.value to
                                            PenpotComponentSealedValue(
                                                type = sealedValue.type,
                                                parameters =
                                                    members.getValue(sealedValue).map(::parameter),
                                                variants =
                                                    sealedValue.nested.associateWith { property ->
                                                        variant(
                                                            property,
                                                            sealedValue.enums.getValue(property),
                                                            sealedValue.variants,
                                                        )
                                                    },
                                            )
                                    },
                            )
                    )
                }
                .orEmpty(),
    )
}

internal fun PenpotComponentWriter.file(
    params: List<Param>,
    members: Map<SealedValue, List<Param>>,
    body: String,
    official: PenpotMaterial3Call?,
): String {
    official?.let { imports += it.imports }
    imports += PenpotComponentImports.Composable
    imports += PenpotComponentImports.Modifier
    (params + members.values.flatten()).forEach { param ->
        imports += typeImports(param.type)
    }
    val lists: List<String> = params.mapNotNull { it.list }.distinct()
    val typeParameters: Map<String, String> =
        lists.withIndex().associate { (index, list) ->
            list to if (lists.size == 1) "T" else "T${index + 1}"
        }
    fun Param.kotlinType(): String =
        list?.let { type.replace(TypeParameter, typeParameters.getValue(it)) } ?: type
    return buildString {
        appendLine(
            "// Generated by the Penpot Gradle plugin from the Penpot component `${component.name}`. " +
                "Do not edit it."
        )
        appendLine()
        if (generator.config.packageName.isNotBlank()) {
            appendLine("package ${generator.config.packageName}")
            appendLine()
        }
        imports.forEach { appendLine("import $it") }
        appendLine()
        append(variantTypes(members))
        // Required, modifier, optional and the content slot, as Compose components
        val trailing: Param? =
            params
                .filter {
                    it.kind == ParamKind.Slot ||
                        it.kind == ParamKind.OptionalSlot ||
                        (it.kind == ParamKind.OptionalLayer && "@Composable" in it.type)
                }
                .singleOrNull()
                ?.takeIf { it.kind != ParamKind.OptionalLayer }
        val optionalKinds: Set<ParamKind> =
            setOf(
                ParamKind.OptionalLayer,
                ParamKind.Behavior,
                ParamKind.Style,
                ParamKind.OptionalSlot,
            )
        val (optional: List<Param>, required: List<Param>) =
            params.filter { it != trailing }.partition { it.kind in optionalKinds }
        val theme: PenpotThemeSelection? =
            generator.config.material3Theme.takeIf { official != null }
        fun doc(param: Param) {
            val unused: Boolean =
                official != null &&
                    if (param.isLayerStyle) !official.uses(param)
                    else
                        param.name in style.params.map { it.name } && param.name !in official.styles
            val note: String = if (unused) " Not used in `${theme?.theme}`." else ""
            appendLine(" * @param ${param.name.removeSurrounding("`")} ${param.doc}$note")
        }
        fun declaration(param: Param) {
            val default: String = param.default?.let { " = $it" }.orEmpty()
            appendLine("    ${param.name}: ${param.kotlinType()}$default,")
        }
        appendLine("/**")
        appendLine(" * The Penpot component `${component.name}`.")
        if (official != null && theme != null) {
            appendLine(" *")
            appendLine(
                " * In the `${theme.theme}` theme of `${theme.group}` it is the " +
                    "`${marks.material?.officialName}` of Material 3, and the design in the " +
                    "others."
            )
        }
        appendLine(" *")
        required.forEach(::doc)
        appendLine(" * @param modifier the modifier of the component's root layer.")
        optional.forEach(::doc)
        trailing?.let(::doc)
        appendLine(" */")
        if (generator.config.storybook) appendLine(storyAnnotation(component.name))
        appendLine("@Composable")
        val generics: String =
            if (typeParameters.isEmpty()) ""
            else typeParameters.values.joinToString(prefix = "<", postfix = "> ")
        appendLine("public fun $generics$functionName(")
        required.forEach(::declaration)
        appendLine("    modifier: Modifier = Modifier,")
        optional.forEach(::declaration)
        trailing?.let(::declaration)
        appendLine(") {")
        if (generator.config.inspector) append(PenpotInspectedCalls.component(functionName))
        if (official == null) {
            append(body)
            appendLine("}")
        } else {
            val all: List<Param> = required + optional + listOfNotNull(trailing)
            val styles: Set<String> = style.params.map { it.name }.toSet()
            val officialParams: List<Param> = all.filter { param ->
                when (param.kind) {
                    ParamKind.Variant ->
                        official.body.contains("${param.name} ==") ||
                            official.body.contains("when (${param.name})")
                    ParamKind.Style ->
                        if (param.isLayerStyle) official.uses(param)
                        else param.name !in styles || param.name in official.styles
                    else -> true
                }
            }
            append(implementations(all, officialParams))
            appendLine("}")
            fun implementation(
                doc: String,
                name: String,
                params: List<Param>,
                body: String,
            ) {
                appendLine()
                appendLine("/** $doc */")
                appendLine("@Composable")
                appendLine("private fun $generics$name(")
                appendLine("    modifier: Modifier,")
                params.forEach { appendLine("    ${it.name}: ${it.kotlinType()},") }
                appendLine(") {")
                append(body)
                appendLine("}")
            }
            implementation(
                doc = "[$functionName] as the official `${marks.material?.officialName}`.",
                name = officialName,
                params = officialParams,
                body = official.body,
            )
            implementation(
                doc = "[$functionName] as it is drawn in Penpot.",
                name = drawnName,
                params = all,
                body = body,
            )
        }
        helpers.forEach { helper ->
            appendLine()
            append(helper)
        }
    }
}

/**
 * The enum of each variant property, and the sealed interface of the [sealed] one, with the
 * [members] of the class of each value and the enums of its nested properties.
 */
internal fun PenpotComponentWriter.variantTypes(members: Map<SealedValue, List<Param>>): String =
    buildString {
        fun enum(name: String, doc: String, values: List<String>) {
            appendLine("/** $doc */")
            appendLine("public enum class $name {")
            values.forEach { appendLine("    ${entryName(it)},") }
            appendLine("}")
            appendLine()
        }
        val plan: SealedProperty? = sealed
        val written: MutableSet<String> = mutableSetOf()
        propertyNames.forEach { property ->
            val holders: List<SealedValue> =
                plan?.values?.filter { property in it.nested }.orEmpty()
            when {
                plan != null && property == plan.property -> append(sealedInterface(plan, members))
                holders.isNotEmpty() ->
                    holders
                        .groupBy { it.enums.getValue(property) }
                        .filterKeys { it !in written }
                        .forEach { (name, values) ->
                            written += name
                            val classes: String = values.joinToString(" and ") { "[${it.type}]" }
                            enum(
                                name = name,
                                doc = "The `$property` variants of $classes, as Penpot names them.",
                                values =
                                    values
                                        .flatMap { it.variants }
                                        .mapNotNull { it.properties[property] }
                                        .distinct(),
                            )
                        }
                else ->
                    enum(
                        name = enumName(property),
                        doc = "The `$property` variants of [$functionName], as Penpot names them.",
                        values =
                            component.variants.mapNotNull { it.properties[property] }.distinct(),
                    )
            }
        }
    }

/** The implementation of each theme, so another one has its own without a new API. */
internal fun PenpotComponentWriter.implementations(
    all: List<Param>,
    official: List<Param>,
): String {
    val group: PenpotThemeGroup = requireNotNull(generator.material3Group)
    val enum: String = group.enumName(generator.config.themeName.toPascalName())
    val (materials: List<PenpotTheme>, others: List<PenpotTheme>) =
        group.themes.partition { it.name == generator.config.material3Theme?.theme }
    return buildString {
        appendLine("    when (${generator.theme}.${group.parameter}) {")
        listOf(
                Triple(materials, officialName, official),
                Triple(others, drawnName, all),
            )
            .filter { (themes, _, _) -> themes.isNotEmpty() }
            .forEach { (themes, name, params) ->
                val entries: String = themes.joinToString(",\n        ") { "$enum.${it.entryName}" }
                appendLine("        $entries ->")
                appendLine("            $name(")
                appendLine("                modifier = modifier,")
                params.forEach { appendLine("                ${it.name} = ${it.name},") }
                appendLine("            )")
            }
        appendLine("    }")
    }
}
