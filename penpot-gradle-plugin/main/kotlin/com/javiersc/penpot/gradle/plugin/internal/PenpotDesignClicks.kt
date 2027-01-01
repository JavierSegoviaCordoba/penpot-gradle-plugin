package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotClickBoxSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.check

/** [shape] shows a background or a border, not only the corners of one. */
internal fun PenpotComponentGenerator.isSeen(shape: PenpotShape): Boolean =
    shape.fills.isNotEmpty() || shape.strokes.isNotEmpty() || shape.type == "circle"

internal fun PenpotComponentGenerator.isPainted(shape: PenpotShape): Boolean =
    shape.fills.isNotEmpty() ||
        shape.strokes.isNotEmpty() ||
        shape.type == "circle" ||
        RadiusKeys.any { shape.isSet(it, shape.radius[it]) }

/**
 * What the effects of a click on a layer cover, the same in its [layers], the ones of the variants
 * that only differ in their state: an option has the shape of the selected one.
 */
internal fun PenpotComponentGenerator.clickLook(
    layers: List<PenpotShape>
): PenpotClickEffects.Look {
    fun hasTexts(shape: PenpotShape): Boolean =
        shape.type == "text" || shape.children.any(::hasTexts)
    val isIcon: Boolean = layers.all { layer ->
        !hasTexts(layer) && PenpotClickEffects.isIconSized(layer.width, layer.height)
    }
    if (layers.any(::isSeen)) return PenpotClickEffects.Look(PenpotClickEffects.Kind.Layer)
    if (isIcon) return PenpotClickEffects.Look(PenpotClickEffects.Kind.Circle)
    val sides: Double = layers.minOf { ownSpace(it, isVertical = false) }
    val tops: Double = layers.minOf { ownSpace(it, isVertical = true) }
    val isRow: Boolean = layers.none { it.horizontalSizing == "auto" }
    val hasLine: Boolean = layers.any { layer -> layer.children.any(::isLine) }
    return PenpotClickEffects.Look(
        kind = PenpotClickEffects.Kind.Around,
        hasSides = sides >= ClickPadding,
        hasTops = tops >= ClickPadding,
        isListed =
            isRow &&
                if (hasLine) tops >= ClickPadding
                else sides < ClickPadding && tops >= ListedPadding,
    )
}

/** [shape] is a line between the rows of a list, or a copy of one. */
internal fun PenpotComponentGenerator.isLine(shape: PenpotShape): Boolean =
    shape.height in 0.0..LineSize && shape.horizontalSizing == "fill"

/**
 * The least space that [shape] has around its content above and below it, if [isVertical], or at
 * its sides: its padding, and the ones of the boards without a background that are its edges.
 */
internal fun PenpotComponentGenerator.ownSpace(shape: PenpotShape, isVertical: Boolean): Double {
    val (before: String, after: String) = if (isVertical) "p1" to "p3" else "p4" to "p2"
    val isAlong: Boolean = shape.flexDirection.startsWith("column") == isVertical
    val layers: List<PenpotShape> =
        shape.children.filterNot { it.isHidden || it.isAbsolute || isLine(it) }
    if (shape.component != null || !shape.hasFlow || layers.isEmpty()) return 0.0
    fun size(layer: PenpotShape): Double = if (isVertical) layer.height else layer.width
    fun inside(layer: PenpotShape): Double = if (isSeen(layer)) 0.0 else ownSpace(layer, isVertical)
    val padding: Double = minOf(shape.padding[before] ?: 0.0, shape.padding[after] ?: 0.0)
    if (isAlong) return padding + minOf(inside(layers.first()), inside(layers.last()))
    val inner: Double = size(shape) - (shape.padding[before] ?: 0.0) - (shape.padding[after] ?: 0.0)
    return padding +
        layers.minOf { layer ->
            val isCentered: Boolean = shape.alignItems == "center"
            val rest: Double = if (isCentered) maxOf(0.0, inner - size(layer)) / 2 else 0.0
            rest + inside(layer)
        }
}

/** The variants of [component] that only differ from [variant] in their state, and itself. */
internal fun PenpotComponentGenerator.stateVariants(
    component: PenpotComponent,
    variant: PenpotVariant,
): List<PenpotVariant> {
    val said: PenpotFact.Variants? = component.facts.variants
    val stateful: Set<String> =
        setOfNotNull(
            said?.selected?.property,
            said?.disabled?.property,
            component.facts.focused?.variant?.property,
            component.facts.error?.variant?.property,
        )
    fun others(properties: Map<String, String>): Map<String, String> = properties - stateful
    val own: Map<String, String> = others(variant.properties)
    return component.variants.filter { others(it.properties) == own }
}

internal fun PenpotComponentGenerator.clickLook(
    component: PenpotComponent,
    variant: PenpotVariant,
): PenpotClickEffects.Look = clickLook(stateVariants(component, variant).map { it.root })

/** What [component], if it is clicked whole, says of the box of its hover. */
internal fun PenpotComponentGenerator.clickBoxWarnings(component: PenpotComponent): List<String> {
    if (!isClicked(component)) return emptyList()
    val looks: List<Pair<PenpotVariant, PenpotClickEffects.Look>> =
        component.variants
            .filter { it.facts.clickable != null || component.variants.size == 1 }
            .map { it to clickLook(component, it) }
    return PenpotRules.clickBoxes.check(PenpotClickBoxSubject(component, looks))
}

/** The variant of its [main] that the copy [shape] is, or the first one. */
internal fun PenpotComponentGenerator.variantOf(
    shape: PenpotShape,
    main: PenpotComponent,
): PenpotVariant =
    main.variants.firstOrNull { it.properties == shape.copiedVariant } ?: main.variants.first()

/** [component] is clicked whole, and not by its days. */
internal fun PenpotComponentGenerator.isClicked(component: PenpotComponent): Boolean =
    component.facts.clickable != null && component.facts.calendar == null

/** [shape], or a layer inside it, may be clicked, as what a slot or a list has. */
internal fun PenpotComponentGenerator.mayHaveClicks(shape: PenpotShape): Boolean =
    hasClicks(shape) ||
        shape.name.trim().let { it.endsWith(SlotMark) || it.endsWith(ListMark) } ||
        shape.children.any(::mayHaveClicks)

/** [shape] is clicked, or a layer inside it, in its copies too. */
internal fun PenpotComponentGenerator.hasClicks(shape: PenpotShape): Boolean =
    shape.clicked != null ||
        shape.children.any(::hasClicks) ||
        componentsByName[shape.component]?.let(::hasClicks) == true

internal fun PenpotComponentGenerator.hasClicks(component: PenpotComponent): Boolean =
    component.facts.clickable != null ||
        component.facts.calendar != null ||
        component.variants.any { variant -> hasClicks(variant.root) }

/**
 * A layer of [component] fills its width, which is its caller's. Not one that hugs its layers or
 * has a sizing token, whose own code has its width, nor one without a width before it is drawn: see
 * [isMeasuredLate].
 */
internal fun PenpotComponentGenerator.fillsWidth(component: PenpotComponent): Boolean =
    !isMeasuredLate(component) &&
        component.variants.any { variant ->
            val root: PenpotShape = variant.root
            root.hasFlow &&
                root.horizontalSizing != "auto" &&
                root.tokens["width"] == null &&
                root.children.any { !it.isAbsolute && it.horizontalSizing == "fill" }
        }

/**
 * [component] has something that Compose only measures when it draws it, without intrinsic sizes,
 * in its copies too: the pages of a calendar or a progress track.
 */
internal fun PenpotComponentGenerator.isMeasuredLate(component: PenpotComponent): Boolean {
    fun isLate(shape: PenpotShape): Boolean =
        shape.facts.progress != null ||
            shape.children.any(::isLate) ||
            componentsByName[shape.component]?.let(::isMeasuredLate) == true
    return component.facts.calendar != null || component.variants.any { isLate(it.root) }
}
