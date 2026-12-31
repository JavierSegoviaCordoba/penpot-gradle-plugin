package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The variant of a copy that can be clicked, whose component has a disabled one, as Penpot
 * Blueprint says: it is the disabled one while the app gives no click, as an arrow to the next day
 * on the last one. Null if the copy is always as it is drawn.
 */
internal fun PenpotScreenWriter.usableVariant(
    node: JsonObject,
    copy: JsonObject,
    parameter: PenpotComponentParameter,
    entries: Map<String, String>,
    path: List<String>,
): String? {
    val api: PenpotComponentApi = generator.apis[copy.string("component")] ?: return null
    val disabled: PenpotStateVariant =
        api.facts.variants?.disabled?.takeIf { it.property == parameter.layer } ?: return null
    val click: PenpotComponentParameter =
        api.parameters.firstOrNull { it.name == ClickCallback && it.isNullable } ?: return null
    val isFixed: Boolean =
        literal > 0 ||
            drawsNotice ||
            path.isEmpty() ||
            isNotClicked(node) ||
            isUnclicked(api, copy) ||
            (click.hasDefault && !goesSomewhere(node)) ||
            (isDrawnDisabled(copy, api) && goesSomewhere(node))
    if (isFixed) return null
    val drawn: String? = copy.child("properties")?.string(disabled.property)
    val usable: String =
        if (drawn == disabled.drawn) usableValue(copy, api, disabled) ?: return null
        else drawn ?: return null
    val off: String = entries[disabled.drawn] ?: return null
    val on: String = entries[usable] ?: return null
    val onClick: String = placeholder(clickLeaf(node, copy, api, click, path))
    return "if ($onClick == null) ${parameter.type}.$off else ${parameter.type}.$on"
}

/** The parameter of the screen for the [click] on a copy whole. One drawn disabled has no click. */
internal fun PenpotScreenWriter.clickLeaf(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    click: PenpotComponentParameter,
    path: List<String>,
): ScreenLeaf {
    val hasNone: Boolean =
        literal == 0 && click.isNullable && isDrawnDisabled(copy, api) && !goesSomewhere(node)
    return ScreenLeaf(
        path,
        click.name,
        click.type,
        if (hasNone) "null" else "{}",
        click.imports,
    )
}

/** If the click on the [copy] opens a screen, and not only does something in it. */
private fun goesSomewhere(copy: JsonObject): Boolean =
    copy.objects("interactions").any {
        it.string("event") == null &&
            PenpotScreenLinks.ProblemKey !in it &&
            it.string("action") !in PenpotScreenLinks.Answers
    }

private fun isDrawnDisabled(copy: JsonObject, api: PenpotComponentApi): Boolean {
    val disabled: PenpotStateVariant = api.facts.variants?.disabled ?: return false
    return copy.child("properties")?.string(disabled.property) == disabled.drawn
}

/**
 * The first variant of the component that is as the disabled one of the [copy], but can be used.
 */
private fun PenpotScreenWriter.usableValue(
    copy: JsonObject,
    api: PenpotComponentApi,
    disabled: PenpotStateVariant,
): String? {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return generator.mains[api.penpotName]
        .orEmpty()
        .map { it.child("copy")?.child("properties").orEmptyObject() }
        .filter { it - disabled.property == properties - disabled.property }
        .mapNotNull { it.string(disabled.property) }
        .firstOrNull { it != disabled.drawn }
}
