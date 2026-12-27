package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * What the copy [node] is for who can't see it, or its clicked layer of the [parameter]: a
 * string of the resources, from what the design says, from the name of the layer or from
 * where its link goes. Null if its words already say it, or if nobody clicks it.
 */
internal fun PenpotScreenWriter.accessibleName(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
): String? {
    val inner: String? = parameter.layer?.takeIf(String::isNotEmpty)
    val clicked: JsonObject =
        (if (inner == null) node else findLayer(node, inner)) ?: return null
    if (clicked.flag("hidden") == true) return null
    val isWhole: Boolean = inner == null
    if (isWhole && (isUnclicked(api, copy) || isNotClickable(node))) return null
    val own: String? =
        if (isWhole) PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks).accessibleName
        else null
    val saysIt: Boolean = PenpotAccessibleNames.sayIt(texts(clicked))
    if (own == null && saysIt) return null
    val name: String = inner ?: placedName(node)
    val words: String? =
        own
            ?: (if (isWhole) api.marks.accessibleName else api.accessibleNames[name])
            ?: PenpotAccessibleNames.ofLayer(name, api.penpotName)
            ?: clicks(clicked).firstNotNullOfOrNull { (_, link) ->
                PenpotAccessibleNames.ofLink(link.string("action"), link.string("screen"))
            }
    if (words == null) {
        generator.notes.getOrPut(PenpotScreenNotes.Nameless, ::linkedSetOf) +=
            "$label: `${(path + listOfNotNull(inner)).joinToString(" › ")}`"
        return null
    }
    if (generator.strings == null) return generator.literal(words)
    val use =
        PenpotStrings.Use(
            screen = this.name,
            path = path,
            layer = inner.orEmpty(),
            component = api.penpotName,
            text = words,
            form = null,
            key = null,
            naming =
                if (PenpotStringKeys.isShared(words)) PenpotStrings.Naming.Shared
                else PenpotStrings.Naming.Component,
        )
    return generator.strings.code(use, arguments = emptyList())
}
