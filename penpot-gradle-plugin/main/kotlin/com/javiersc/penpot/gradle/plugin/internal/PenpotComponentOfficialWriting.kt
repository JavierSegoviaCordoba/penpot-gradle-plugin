package com.javiersc.penpot.gradle.plugin.internal

/**
 * The call to the official [material] component with the parameters of this one, or null with the
 * violations of what it needs and this one lacks, or has and it can't show.
 */
internal fun PenpotComponentWriter.official(
    material: PenpotMaterial3Component,
    builds: List<PenpotVariantWriter>,
    params: List<Param>,
): PenpotMaterial3Call? {
    val written: String = PenpotFact.Official(material).said
    val before: Int = violations.size
    fun problem(message: String) {
        violation(PenpotComponentRule.Material, "it is `$written`, $message")
    }

    if (material.needsContainer && style.container != "Color") {
        problem(
            if (style.container == null) {
                "whose background is a color: apply a color token to the fill of the root"
            } else {
                "whose background is a color, and the root has a gradient: use a color token"
            }
        )
    }
    val lists: List<String> = params.mapNotNull { it.list }.distinct()
    if (material.needsList && lists.size != 1) {
        problem(
            "whose content is the items of one list, and it has ${lists.size}: name the " +
                "board of its items as a list, as `items$ListMark`"
        )
    }
    if (material.clickable != null && facts.clickable != material.clickable) {
        problem(
            "which is clicked as a `${material.clickable.value}`: say " +
                "`${PenpotFact.Click(material.clickable).said}`"
        )
    }
    fun checkLayer(name: String?, what: String, drawn: (PenpotVariantWriter) -> Set<String>) {
        val without: List<PenpotVariantWriter> = builds.filter {
            name != null && name !in drawn(it)
        }
        if (without.isNotEmpty()) {
            problem("which has $what: name its layer `$name`${without.where(builds)}")
        }
    }
    checkLayer(material.icon, "an icon") { it.drawnIcons.keys }
    checkLayer(material.text, "a text") { it.drawnTexts.keys }
    val indicators: Map<PenpotVariantWriter, String?> =
        if (material.indicator == null) emptyMap()
        else
            builds.filter { isSelected(it.variant) }.associateWith { it.fillOf(material.indicator) }
    val withoutIndicator: List<PenpotVariantWriter> =
        indicators.filterValues { it == null }.keys.toList()
    if (withoutIndicator.isNotEmpty()) {
        problem(
            "which has a color behind the icon when it is selected: name its board " +
                "`${material.indicator}`, with a color token as its fill" +
                withoutIndicator.where(builds)
        )
    }
    // What it would not show is not dropped in silence
    params
        .filter { it.isContent && it.list == null }
        .filterNot { it.name == material.icon || it.name == material.text }
        .forEach { param ->
            problem(
                "which has no place for the layer of `${param.name}`: remove the layer, or " +
                    "its `native`"
            )
        }
    if (violations.size > before) return null

    return when (material) {
        PenpotMaterial3Component.NavigationBar ->
            PenpotNavigationBarCall(
                containerColor = style.containerName,
                items = params.first { it.list != null && it.kind == ParamKind.Value }.name,
                item = params.first { it.list != null && it.kind == ParamKind.Slot }.name,
            )
        PenpotMaterial3Component.NavigationBarItem -> {
            val icons: List<DrawnIcon> = builds.map {
                it.drawnIcons.getValue(material.icon.orEmpty())
            }
            val texts: List<DrawnText> = builds.map {
                it.drawnTexts.getValue(material.text.orEmpty())
            }
            val indicator: String = indicators.values.filterNotNull().first()
            readVariants.clear()
            selectedValues?.let { (property, _) -> readVariants += property }
            PenpotNavigationBarItemCall(
                selected = selected.orEmpty(),
                iconFunction = generator.iconFunction,
                icon = material.icon.orEmpty(),
                iconStroke =
                    if (icons.all { it.stroke == null }) null
                    else {
                        if (icons.any { it.stroke == null })
                            imports += PenpotComponentImports.DpType
                        value(icons.map { it.stroke ?: "Dp.Unspecified" })
                    },
                iconColor = value(icons.map { it.color }),
                iconModifier =
                    if (icons.all { it.size.isEmpty() }) null
                    else
                        value(
                            icons.map { icon ->
                                (listOf("Modifier") + icon.size.map { it.inline() }).joinToString(
                                    "."
                                )
                            }
                        ),
                label = material.text.orEmpty(),
                labelColor = value(texts.map { it.style.color }),
                labelStyle = value(texts.map { it.style.withoutColor() }),
                labelArguments = lineArguments(texts),
                indicatorColor = value(builds.map { indicators[it] ?: indicator }),
                styles = setOf("contentColor").filter { style.contentColor }.toSet(),
                layerStyles = (icons.flatMap { it.styles } + texts.flatMap { it.styles }).toSet(),
                // The ones that the values written above tell apart
                variants = readVariants.map(::parameterName).toSet(),
            )
        }
    }
}
