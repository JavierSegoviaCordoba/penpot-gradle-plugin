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
            parameter.content is PenpotParameterContent.Text &&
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
    return when (val content: PenpotParameterContent = parameter.content) {
        is PenpotParameterContent.Variant ->
            variantArgument(node, copy, api, parameter, path, indent, where)
        is PenpotParameterContent.Placeholder ->
            placeholderArgument(api, parameter, path, layer, where)
        is PenpotParameterContent.Text,
        is PenpotParameterContent.FieldText ->
            textArgument(copy, api, parameter, path, layer, where)
        is PenpotParameterContent.StyledTexts ->
            styledTextsArgument(parameter, content, path, layer)
        is PenpotParameterContent.Slot ->
            slotArgument(node, copy, api, parameter, content, path, indent, layer, where)
        is PenpotParameterContent.Icon -> iconArgument(api, parameter, layer, where)
        is PenpotParameterContent.Image -> imageArgument(api, parameter, path, layer, where)
        is PenpotParameterContent.Cell ->
            cellArgument(node, parameter, content, path, indent, where)
        PenpotParameterContent.Code -> codeArgument(node, api, parameter, path, where)
        PenpotParameterContent.PasswordShown ->
            passwordShownArgument(node, api, parameter, path, where)
        is PenpotParameterContent.ItemModifier ->
            itemModifier(
                list = findLayer(node, content.layer),
                parameter = parameter,
                main = mainOf(copy)?.let { findLayer(it, content.layer) },
            )
        is PenpotParameterContent.LayerStyle -> layerStyle(layer, api, content.style)
        is PenpotParameterContent.Fraction ->
            // The progress is data of the screen, with the one of the design as sample
            fraction(node, content)?.let {
                placeholder(ScreenLeaf(path, parameter.name, parameter.type, it, parameter.imports))
            }
        is PenpotParameterContent.Shown -> {
            // Drawn unless the copy hides it, as a layer hidden in its main that it shows
            val isShown: Boolean = layer != null && layer.flag("hidden") != true
            // What the app says decides it, unless the copy never draws it
            val isDecidedByApp: Boolean =
                isShown && parameter.default?.let { it.toBooleanStrictOrNull() == null } == true
            if (layer == null || isDecidedByApp || "$isShown" == parameter.default) null
            else "$isShown"
        }
        is PenpotParameterContent.Scroll -> {
            // The component starts it as its main draws it, and the copy can show its end
            val isAtEnd: Boolean = PenpotScrolledRow.isAtEnd(node, parameter)
            val main: JsonObject? = mainOf(copy)
            if (main == null || isAtEnd == PenpotScrolledRow.isAtEnd(main, parameter)) null
            else scrollState(isAtEnd)
        }
        is PenpotParameterContent.ListItems,
        is PenpotParameterContent.ListItem ->
            listArgument(node, copy, api, parameter, path, indent, where)
        is PenpotParameterContent.LayerClick,
        PenpotParameterContent.Callback -> callbackArgument(node, copy, api, parameter, path, where)
        is PenpotParameterContent.Error -> errorArgument(copy, api, parameter, path, layer)
        // Only a copy with its `room` says others than its component
        is PenpotParameterContent.MaxLines -> null
        // The one of the design, which is its default
        is PenpotParameterContent.DesignedSlot -> null
        is PenpotParameterContent.AccessibleName -> accessibleName(node, copy, api, parameter, path)
        PenpotParameterContent.Other ->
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
