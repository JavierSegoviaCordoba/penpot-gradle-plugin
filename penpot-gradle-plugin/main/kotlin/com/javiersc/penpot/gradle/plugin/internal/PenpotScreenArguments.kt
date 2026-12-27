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
        PenpotComponentParameter.Content.Variant ->
            variantArgument(node, copy, api, parameter, path, indent, where)
        PenpotComponentParameter.Content.Placeholder ->
            placeholderArgument(api, parameter, path, layer, where)
        PenpotComponentParameter.Content.Text,
        PenpotComponentParameter.Content.FieldText ->
            textArgument(copy, api, parameter, path, layer, where)
        PenpotComponentParameter.Content.StyledTexts -> styledTextsArgument(parameter, path, layer)
        PenpotComponentParameter.Content.Slot ->
            slotArgument(node, copy, api, parameter, path, indent, layer, where)
        PenpotComponentParameter.Content.Icon -> iconArgument(api, parameter, layer, where)
        PenpotComponentParameter.Content.Image -> imageArgument(api, parameter, path, layer, where)
        PenpotComponentParameter.Content.Cell -> cellArgument(node, parameter, path, indent, where)
        PenpotComponentParameter.Content.Code -> codeArgument(node, api, parameter, path, where)
        PenpotComponentParameter.Content.PasswordShown ->
            passwordShownArgument(node, api, parameter, path, where)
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
        PenpotComponentParameter.Content.List ->
            listArgument(node, copy, api, parameter, path, indent, where)
        PenpotComponentParameter.Content.Callback ->
            callbackArgument(node, copy, api, parameter, path, where)
        PenpotComponentParameter.Content.Error -> errorArgument(copy, api, parameter, path, layer)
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
