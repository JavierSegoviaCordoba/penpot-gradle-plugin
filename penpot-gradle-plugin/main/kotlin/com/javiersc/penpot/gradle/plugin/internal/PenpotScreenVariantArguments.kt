package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The variant of a copy, or the value of a checkbox or a switch of the screen. */
internal fun PenpotScreenWriter.variantArgument(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    indent: Int,
    where: String,
): String? {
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
            "$where: the `${parameter.layer}` `$value` isn't a variant of `${api.penpotName}`",
        )
    val toggled: ScreenToggled? =
        toggled(copy, api, path)?.takeIf { it.toggle.property == parameter.layer }
    if (toggled != null) {
        val entries: Map<String, String> = api.variants[parameter.layer]?.entries.orEmpty()
        val on: String = "${parameter.type}.${entries[toggled.toggle.on]}"
        val off: String = "${parameter.type}.${entries[toggled.toggle.off]}"
        return "if (${toggled.isOn}) $on else $off"
    }
    val entries: Map<String, String> = api.variants[parameter.layer]?.entries.orEmpty()
    usableVariant(node, copy, parameter, entries, path)?.let {
        return it
    }
    return chosenVariant(api, parameter, path, "${parameter.type}.$entry")
}
